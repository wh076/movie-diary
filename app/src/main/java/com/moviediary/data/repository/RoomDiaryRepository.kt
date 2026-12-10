package com.moviediary.data.repository

import androidx.room.withTransaction
import com.moviediary.data.local.CatalogCache
import com.moviediary.data.local.CollectionRecord
import com.moviediary.data.local.DiaryDatabase
import com.moviediary.data.local.DiaryRecord
import com.moviediary.data.local.HistoryRecord
import com.moviediary.data.local.ProgressRecord
import com.moviediary.data.local.SeasonCache
import com.moviediary.data.local.canCompleteSeries
import com.moviediary.data.local.details
import com.moviediary.data.local.identity
import com.moviediary.data.local.key
import com.moviediary.data.local.metadata
import com.moviediary.data.local.seasons
import com.moviediary.data.local.snapshot
import com.moviediary.data.local.summary
import com.moviediary.data.local.withCatalogMetadata
import com.moviediary.data.model.Episode
import com.moviediary.data.model.MediaRemote
import com.moviediary.data.remote.tmdbKey
import com.moviediary.ui.details.MediaDetails
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.diary.isValidDate
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadException
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

// Свежесть и срок хранения кэша
// Истечение TTL разрешает обновление из сети, а срок хранения определяет момент очистки.
internal const val CATALOG_TTL = 6 * 60 * 60 * 1000L
internal const val DETAILS_TTL = 24 * 60 * 60 * 1000L
private const val RETENTION = 150 * DETAILS_TTL

/** Объединяет TMDB и Room за одним контрактом для ViewModel. Личные записи меняются в Room. */
internal class RoomDiaryRepository(
    private val database: DiaryDatabase,
    private val remote: MediaRemote,
    private val fallbackTitle: String,
    private val now: () -> Long = System::currentTimeMillis
) : DiaryRepository {
    private val dao = database.diaryDao()
    private val catalogLocks = RequestLocks()
    private val detailsLocks = RequestLocks()
    private val seasonLocks = RequestLocks()
    private val cleanupLock = Mutex()
    private var lastCleanup: Long? = null

    // Однократное чтение через контракт
    // Эти методы возвращают последнее доступное значение конечного потока.
    override suspend fun loadCatalog(query: String): List<MediaSummary> =
        catalogUpdates(query, false).lastAvailable()

    override suspend fun loadDetails(key: MediaKey): MediaDetails =
        detailsUpdates(key, false).lastAvailable()

    // Выдача каталога и поиска
    // Нормализованный запрос находит старую выдачу в Room. Поток сразу отдаёт её, даже если истёк TTL.
    override fun catalogUpdates(query: String, forceRefresh: Boolean): Flow<List<MediaSummary>> = flow {
        pruneCache()
        val trimmed = query.trim()
        val cacheKey = trimmed.lowercase(Locale.ROOT)
        val cached = readCatalog(cacheKey)
        if (cached != null) emit(cached.items)
        if (!forceRefresh && cached?.updatedAt.isFresh(CATALOG_TTL)) return@flow

        // После ожидания блокировки проверяем кэш ещё раз. Другой запрос мог уже его обновить.
        val updated = catalogLocks.forKey(cacheKey).withLock {
            val latest = readCatalog(cacheKey)
            if (latest != null && latest.updatedAt.isFresh(CATALOG_TTL) &&
                (!forceRefresh || latest.updatedAt != cached?.updatedAt)
            ) return@withLock latest
            val results = remote.catalog(trimmed)
            transaction {
                val time = now()
                val ids = results.map { it.summary.key.id }
                val previous = dao.metadata(ids).associateBy { it.mediaId }
                dao.insertIdentities(results.map { it.identity() })
                dao.saveMetadata(results.map {
                    val catalog = it.metadata(time, fullDetails = false)
                    previous[catalog.mediaId]?.withCatalogMetadata(catalog) ?: catalog
                })
                dao.saveCatalog(CatalogCache(cacheKey, Json.encodeToString(ids), time))
                requireNotNull(catalogRows(cacheKey))
            }
        }
        if (updated.items != cached?.items) emit(updated.items)
    }.flowOn(Dispatchers.IO)

    // Загрузка карточки по ключу
    // Метаданных каталога или личных данных достаточно для первого показа. Полнота кэша проверяется отдельно.
    override fun detailsUpdates(key: MediaKey, forceRefresh: Boolean): Flow<MediaDetails> = flow {
        pruneCache()
        val cached = readDetails(key)
        val cachedDetails = storage {
            cached?.takeIf { it.metadata != null || it.collection != null || it.history.isNotEmpty() }
                ?.details(fallbackTitle)
        }
        if (cachedDetails != null) emit(cachedDetails)
        if (!forceRefresh && cached.freshDetails()) return@flow

        val updated = detailsLocks.forKey(key).withLock {
            val latest = readDetails(key)
            if (latest.freshDetails() &&
                (!forceRefresh || latest?.metadata?.detailsUpdatedAt != cached?.metadata?.detailsUpdatedAt)
            ) return@withLock storage { requireNotNull(latest).details(fallbackTitle) }
            val id = latest?.identity?.tmdbId ?: key.tmdbId()
            if (id == null) {
                return@withLock storage { latest?.details(fallbackTitle) }
                    ?: throw MediaLoadException(MediaFailure.NOT_FOUND)
            }
            // Сетевой запрос выполняется до транзакции. После записи читаем карточку вместе с личными данными.
            val media = remote.details(key, id)
            transaction {
                dao.insertIdentities(listOf(media.identity()))
                dao.saveMetadata(listOf(media.metadata(now(), fullDetails = true)))
                requireRecord(key).details(fallbackTitle)
            }
        }
        if (updated != cachedDetails) emit(updated)
    }.flowOn(Dispatchers.IO)

    // Эпизоды отдельного сезона
    // Поток проверяет кэш по паре из ключа сериала и номера сезона и при необходимости обновляет его.
    override fun episodeUpdates(key: MediaKey, season: Int, forceRefresh: Boolean): Flow<List<Episode>> = flow {
        require(key.type == MediaType.TV && season >= 0)
        pruneCache()
        val cached = storage { dao.season(key.id, season) }
        val cachedEpisodes = storage { cached?.let { decodeEpisodes(it) } }
        if (cachedEpisodes != null) emit(cachedEpisodes)
        if (!forceRefresh && cached?.updatedAt.isFresh(DETAILS_TTL)) return@flow
        val updated = seasonLocks.forKey(key to season).withLock {
            val latest = storage { dao.season(key.id, season) }
            if (latest != null && latest.updatedAt.isFresh(DETAILS_TTL) &&
                (!forceRefresh || latest.updatedAt != cached?.updatedAt)
            ) return@withLock storage { decodeEpisodes(latest) }
            val record = storage { requireRecord(key) }
            val id = record.identity.tmdbId ?: throw MediaLoadException(MediaFailure.NOT_FOUND)
            remote.episodes(id, season).also {
                storage { dao.saveSeason(SeasonCache(key.id, season, Json.encodeToString(it), now())) }
            }
        }
        if (updated != cachedEpisodes) emit(updated)
    }.flowOn(Dispatchers.IO)

    // Наблюдение за дневником
    // Room повторяет запрос после изменений таблиц, а репозиторий преобразует строки в снимок для экранов.
    override fun observeDiary(): Flow<DiarySnapshot> = flow {
        pruneCache()
        emitAll(dao.observeDiary().map { rows -> storage { rows.snapshot(fallbackTitle) } })
    }.flowOn(Dispatchers.IO)

    override suspend fun refreshDiary() {
        pruneCache()
    }

    // Оценка, статус и прогресс
    // Первая оценка создаёт личную запись со статусом «Не начато». Null снимает оценку.
    override suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails = edit(key) { record ->
        checkOperation(rating == null || rating in 1..10)
        val entry = record.collection
        if (entry != null || rating != null) {
            writeCollection(key, entry, entry?.status ?: WatchStatus.NOT_STARTED.value, rating)
        }
    }

    override suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails = edit(key) { record ->
        writeCollection(key, record.collection, status.value, record.collection?.rating)
    }

    // Сохраняем число просмотренных серий в пределах размера сезона. Первый ненулевой прогресс добавляет сериал.
    override suspend fun setSeasonProgress(key: MediaKey, season: Int, watched: Int): MediaDetails =
        edit(key) { record ->
            val available = record.seasons().firstOrNull { it.number == season }?.episodeCount
            checkOperation(key.type == MediaType.TV && available != null && watched in 0..available)
            if (record.collection == null && watched > 0) {
                writeCollection(key, null, WatchStatus.WATCHING.value, null)
            }
            if (record.collection != null || watched > 0) {
                dao.saveProgress(ProgressRecord(key.id, season, watched, now()))
            }
        }

    // Подтверждение просмотра
    // Проверяем дату и ID операции, чтобы повторное сохранение того же действия не дублировало историю.
    override suspend fun confirmWatch(key: MediaKey, confirmation: WatchConfirmation): MediaDetails =
        edit(key) { record ->
            checkOperation(confirmation.id.isNotBlank() && confirmation.isValidDate())
            val previous = dao.event(confirmation.id)
            if (previous != null) {
                checkOperation(previous.mediaId == key.id && previous.isRewatch == confirmation.isRewatch &&
                    previous.watchedAt == confirmation.watchedAt && previous.precision == confirmation.precision.name)
                return@edit
            }
            val hasFirstWatch = record.history.any { !it.isRewatch }
            if (!confirmation.isRewatch && hasFirstWatch) return@edit
            checkOperation(!confirmation.isRewatch || hasFirstWatch)
            checkOperation(key.type == MediaType.MOVIE || record.canCompleteSeries())
            val rating = record.collection?.rating
            dao.insertHistory(HistoryRecord(
                confirmation.id, key.id, confirmation.watchedAt, confirmation.precision.name,
                confirmation.isRewatch, rating, now()
            ))
            writeCollection(key, record.collection, WatchStatus.COMPLETED.value, rating)
        }

    // Удаляем позицию коллекции и её прогресс. События просмотра остаются в истории.
    override suspend fun removeFromCollection(key: MediaKey): MediaDetails = edit(key) {
        dao.removeProgress(key.id)
        dao.removeCollection(key.id)
    }

    // Транзакционная запись
    // Возвращаем карточку из изменённых строк в той же транзакции. При исключении запись откатывается.
    private suspend fun edit(key: MediaKey, change: suspend (DiaryRecord) -> Unit): MediaDetails =
        transaction {
            change(requireRecord(key))
            requireRecord(key).details(fallbackTitle)
        }

    private suspend fun writeCollection(key: MediaKey, previous: CollectionRecord?, status: String, rating: Int?) {
        val time = now()
        dao.saveCollection(CollectionRecord(key.id, status, rating, previous?.addedAt ?: time, time))
    }

    // Чтение и восстановление кэша
    // Для выдачи берём порядок из сохранённого списка ID. Если части записей нет, выдачу считаем неполной.
    private suspend fun readDetails(key: MediaKey): DiaryRecord? =
        storage { dao.getDetails(key.id)?.takeIf { it.identity.key() == key } }

    private suspend fun requireRecord(key: MediaKey): DiaryRecord =
        dao.getDetails(key.id)?.takeIf { it.identity.key() == key } ?: throw MediaLoadException(MediaFailure.NOT_FOUND)

    private suspend fun readCatalog(query: String): CatalogRead? = transaction { catalogRows(query) }

    private suspend fun catalogRows(query: String): CatalogRead? {
        val row = dao.catalog(query) ?: return null
        val ids = Json.decodeFromString<List<String>>(row.idsJson)
        val metadata = dao.metadata(ids).associateBy { it.mediaId }
        val identities = dao.identities(ids).associateBy { it.id }
        val items = ids.mapNotNull { id ->
            val identity = identities[id] ?: return@mapNotNull null
            metadata[id]?.summary(identity.key())
        }
        return CatalogRead(row.updatedAt, items).takeIf { items.size == ids.size }
    }

    private fun decodeEpisodes(row: SeasonCache): List<Episode> =
        Json.decodeFromString(row.episodesJson)

    // Периодическая очистка
    // Запускается при обращениях к Repository, а Mutex защищает проверку времени и операции очистки.
    private suspend fun pruneCache() = cleanupLock.withLock {
        val time = now()
        if (lastCleanup?.let { time - it in 0 until CATALOG_TTL } == true) return@withLock
        transaction {
            val cutoff = time - RETENTION
            dao.expireCatalog(cutoff)
            dao.expireSeasons(cutoff)
            dao.expireMetadata(cutoff)
            dao.expireDetails(cutoff)
        }
        lastCleanup = time
    }

    private fun Long?.isFresh(ttl: Long): Boolean = this != null && now() - this in 0 until ttl

    private fun DiaryRecord?.freshDetails(): Boolean =
        this?.metadata?.detailsUpdatedAt.isFresh(DETAILS_TTL)

    // Выполнение операций Room
    // Ошибку хранилища переводим в общий тип ошибок. Отмена корутины передаётся вызывающему коду.
    private suspend fun <T> transaction(block: suspend () -> T): T =
        storage { database.withTransaction { block() } }

    private suspend fun <T> storage(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: MediaLoadException) {
            throw error
        } catch (error: Exception) {
            throw MediaLoadException(MediaFailure.STORAGE, error)
        }
    }

    private data class CatalogRead(val updatedAt: Long, val items: List<MediaSummary>)

    // Фиксированный набор блокировок ограничивает расход памяти при большом числе ключей.
    private class RequestLocks {
        private val locks = List(32) { Mutex() }
        fun forKey(key: Any) = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]
    }
}

private fun MediaKey.tmdbId(): Long? = id.substringAfterLast('-').toLongOrNull()
    ?.takeIf { it > 0 && tmdbKey(type, it) == this }

private fun checkOperation(valid: Boolean) {
    if (!valid) throw MediaLoadException(MediaFailure.OPERATION)
}

/** Для разового чтения сохраняет уже полученный кэш при ошибке следующего обновления. */
private suspend fun <T : Any> Flow<T>.lastAvailable(): T {
    var latest: T? = null
    try {
        collect { latest = it }
    } catch (error: MediaLoadException) {
        return latest ?: throw error
    }
    return requireNotNull(latest)
}
