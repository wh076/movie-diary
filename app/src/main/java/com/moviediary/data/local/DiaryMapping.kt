package com.moviediary.data.local

import com.moviediary.data.model.CachedGenre
import com.moviediary.data.model.CachedSeason
import com.moviediary.data.model.RemoteMedia
import com.moviediary.ui.details.MediaDetails
import com.moviediary.ui.details.SeasonProgress
import com.moviediary.ui.details.SeriesDetails
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiaryEntry
import com.moviediary.ui.diary.DiaryGenre
import com.moviediary.ui.diary.DiarySeason
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.DiaryTitle
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.diary.WatchEvent
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Преобразование ответа сети в строки Room
// Отдельная метка времени показывает, была ли загружена полная карточка.
internal fun RemoteMedia.identity() = MediaIdentity(summary.key.id, summary.key.type.routeValue, tmdbId)

internal fun RemoteMedia.metadata(updatedAt: Long, fullDetails: Boolean) = MediaMetadata(
    summary.key.id, summary.title, originalTitle, overview, summary.posterUrl, summary.year,
    summary.tmdbRating, Json.encodeToString(genres), runtimeMinutes, averageEpisodeMinutes,
    seasonCount, episodeCount, seriesStatus.name, Json.encodeToString(seasons), updatedAt,
    updatedAt.takeIf { fullDetails }
)

// При обновлении каталога сохраняем дополнительные поля и дату загрузки полной карточки.
internal fun MediaMetadata.withCatalogMetadata(catalog: MediaMetadata) = copy(
    title = catalog.title,
    originalTitle = catalog.originalTitle,
    overview = catalog.overview,
    posterUrl = catalog.posterUrl,
    year = catalog.year,
    tmdbRating = catalog.tmdbRating,
    genresJson = catalog.genresJson,
    updatedAt = catalog.updatedAt
)

// Восстановление моделей приложения из Room
// Если кэш названия истёк, запись дневника остаётся доступной с названием-заглушкой.
internal fun MediaIdentity.key() = MediaKey(id, MediaType.entries.first { it.routeValue == type })

internal fun MediaMetadata.summary(key: MediaKey) =
    MediaSummary(key, title, year, posterUrl, tmdbRating)

private fun DiaryRecord.title(fallbackTitle: String): DiaryTitle {
    val key = identity.key()
    val data = metadata
    return DiaryTitle(
        summary = data?.summary(key) ?: MediaSummary(key, fallbackTitle),
        genres = data?.genres().orEmpty(),
        runtimeMinutes = data?.runtimeMinutes,
        averageEpisodeMinutes = data?.averageEpisodeMinutes,
        episodeCount = data?.episodeCount,
        seriesStatus = data?.seriesStatus?.let(SeriesStatus::valueOf) ?: SeriesStatus.UNKNOWN
    )
}

private fun MediaMetadata.genres(): List<DiaryGenre> =
    Json.decodeFromString<List<CachedGenre>>(genresJson).map { DiaryGenre(it.id, it.name) }

// Сводка сезонов
// Объединяем загруженные сезоны с прогрессом. Для сохранённого прогресса без метаданных размер сезона неизвестен.
internal fun DiaryRecord.seasons(): List<DiarySeason> {
    val known = metadata?.let { Json.decodeFromString<List<CachedSeason>>(it.seasonsJson) }.orEmpty()
    val byNumber = progress.associateBy { it.number }
    val knownNumbers = known.mapTo(mutableSetOf()) { it.number }
    val rows = known.map { season ->
        val count = byNumber[season.number]?.watchedCount ?: 0
        DiarySeason(season.number, season.episodeCount, season.episodeCount?.let { count.coerceAtMost(it) } ?: count)
    }
    return (rows + progress.filterNot { it.number in knownNumbers }
        .map { DiarySeason(it.number, null, it.watchedCount) }).sortedBy { it.number }
}

// Состояние карточки из согласованного набора строк
// Личные данные берём из коллекции, а возможность подтвердить просмотр считаем отдельно.
internal fun DiaryRecord.details(fallbackTitle: String): MediaDetails {
    val title = title(fallbackTitle)
    return MediaDetails(
        summary = title.summary,
        originalTitle = metadata?.originalTitle,
        overview = metadata?.overview,
        genres = title.genres.map { it.name },
        runtimeMinutes = title.runtimeMinutes,
        series = if (title.summary.key.type == MediaType.TV && (metadata?.detailsUpdatedAt != null || progress.isNotEmpty())) {
            SeriesDetails(
                metadata?.seasonCount, metadata?.episodeCount,
                seasons().takeIf { it.isNotEmpty() }?.map {
                    SeasonProgress(it.number, it.watchedCount, it.episodeCount)
                }
            )
        } else null,
        personalRating = collection?.rating,
        status = collection?.watchStatus(),
        hasWatchHistory = history.isNotEmpty(),
        canConfirmWatch = title.summary.key.type == MediaType.MOVIE || canCompleteSeries()
    )
}

internal fun DiaryRecord.canCompleteSeries(): Boolean {
    if (metadata?.seriesStatus !in listOf(SeriesStatus.ENDED.name, SeriesStatus.CANCELLED.name)) return false
    val seasonCount = metadata?.seasonCount ?: return false
    val regular = seasons().filter { it.number > 0 }
    return seasonCount > 0 && regular.size == seasonCount &&
        regular.all { it.episodeCount != null && it.episodeCount == it.watchedCount } &&
        regular.any { it.watchedCount > 0 }
}

internal fun CollectionRecord.watchStatus() = WatchStatus.entries.first { it.value == status }

// Снимок для главной, списков и статистики
// Одна запись базы может дать и позицию коллекции, и несколько событий истории.
internal fun List<DiaryRecord>.snapshot(fallbackTitle: String): DiarySnapshot {
    val collection = mutableListOf<DiaryEntry>()
    val history = mutableListOf<WatchEvent>()
    val seasons = mutableMapOf<MediaKey, List<DiarySeason>>()
    for (record in this) {
        val title = record.title(fallbackTitle)
        record.collection?.let { collection += DiaryEntry(title, it.watchStatus(), it.rating) }
        for (event in record.history) {
            history += WatchEvent(
                event.id, title, event.watchedAt, DatePrecision.valueOf(event.precision),
                event.isRewatch, event.rating
            )
        }
        record.seasons().takeIf { it.isNotEmpty() }?.let { seasons[title.summary.key] = it }
    }
    return DiarySnapshot(collection, history, seasons)
}
