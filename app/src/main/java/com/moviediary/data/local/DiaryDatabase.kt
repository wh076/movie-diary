package com.moviediary.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Идентификаторы и сетевой кэш
// Постоянный ключ переживает очистку метаданных, поскольку на него ссылаются личные записи.
@Entity(tableName = "media_keys", indices = [Index(value = ["type", "tmdbId"], unique = true)])
internal data class MediaIdentity(
    @PrimaryKey val id: String,
    val type: String,
    val tmdbId: Long?
)

@Entity(
    tableName = "media_metadata",
    foreignKeys = [ForeignKey(entity = MediaIdentity::class, parentColumns = ["id"], childColumns = ["mediaId"])]
)
internal data class MediaMetadata(
    @PrimaryKey val mediaId: String,
    val title: String,
    val originalTitle: String?,
    val overview: String?,
    val posterUrl: String?,
    val year: Int?,
    val tmdbRating: Double?,
    val genresJson: String,
    val runtimeMinutes: Int?,
    val averageEpisodeMinutes: Int?,
    val seasonCount: Int?,
    val episodeCount: Int?,
    val seriesStatus: String,
    val seasonsJson: String,
    val updatedAt: Long,
    val detailsUpdatedAt: Long?
)

@Entity(tableName = "catalog_cache")
internal data class CatalogCache(@PrimaryKey val query: String, val idsJson: String, val updatedAt: Long)

@Entity(
    tableName = "season_cache",
    primaryKeys = ["mediaId", "number"],
    foreignKeys = [ForeignKey(entity = MediaIdentity::class, parentColumns = ["id"], childColumns = ["mediaId"])]
)
internal data class SeasonCache(val mediaId: String, val number: Int, val episodesJson: String, val updatedAt: Long)

// Пользовательские данные
// Статус и оценка, прогресс по сезонам и события просмотра хранятся отдельно от сетевого кэша.
@Entity(
    tableName = "collection",
    foreignKeys = [ForeignKey(entity = MediaIdentity::class, parentColumns = ["id"], childColumns = ["mediaId"])]
)
internal data class CollectionRecord(
    @PrimaryKey val mediaId: String,
    val status: String,
    val rating: Int?,
    val addedAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "season_progress",
    primaryKeys = ["mediaId", "number"],
    foreignKeys = [ForeignKey(entity = MediaIdentity::class, parentColumns = ["id"], childColumns = ["mediaId"])]
)
internal data class ProgressRecord(val mediaId: String, val number: Int, val watchedCount: Int, val updatedAt: Long)

@Entity(
    tableName = "watch_history",
    indices = [Index("mediaId")],
    foreignKeys = [ForeignKey(entity = MediaIdentity::class, parentColumns = ["id"], childColumns = ["mediaId"])]
)
internal data class HistoryRecord(
    @PrimaryKey val id: String,
    val mediaId: String,
    val watchedAt: String?,
    val precision: String,
    val isRewatch: Boolean,
    val rating: Int?,
    val createdAt: Long
)

/** Собирает содержимое связанных таблиц вокруг одного произведения для чтения через DAO. */
internal data class DiaryRecord(
    @Embedded val identity: MediaIdentity,
    @Relation(parentColumn = "id", entityColumn = "mediaId") val metadata: MediaMetadata?,
    @Relation(parentColumn = "id", entityColumn = "mediaId") val collection: CollectionRecord?,
    @Relation(parentColumn = "id", entityColumn = "mediaId") val progress: List<ProgressRecord>,
    @Relation(parentColumn = "id", entityColumn = "mediaId") val history: List<HistoryRecord>
)

// Запросы Room
// DAO задаёт SQL и операции записи. Реализацию создаёт Room по аннотациям.
@Dao
internal interface DiaryDao {
// Дневник наблюдает за записями коллекции и истории, включая удалённые из коллекции произведения с историей.
    @Transaction
    @Query("""
        SELECT * FROM media_keys WHERE id IN
        (SELECT mediaId FROM collection UNION SELECT mediaId FROM watch_history)
        ORDER BY id
    """)
    fun observeDiary(): Flow<List<DiaryRecord>>

    @Transaction
    @Query("SELECT * FROM media_keys WHERE id = :id")
    suspend fun getDetails(id: String): DiaryRecord?

    @Query("SELECT * FROM media_metadata WHERE mediaId IN (:ids)")
    suspend fun metadata(ids: List<String>): List<MediaMetadata>

    @Query("SELECT * FROM media_keys WHERE id IN (:ids)")
    suspend fun identities(ids: List<String>): List<MediaIdentity>

    @Query("SELECT * FROM catalog_cache WHERE query = :query")
    suspend fun catalog(query: String): CatalogCache?

    @Query("SELECT * FROM season_cache WHERE mediaId = :id AND number = :season")
    suspend fun season(id: String, season: Int): SeasonCache?

    // Запись данных
    // Upsert добавляет или обновляет строку по ключу, а история использует отдельный ID события.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIdentities(values: List<MediaIdentity>)

    @Upsert
    suspend fun saveMetadata(values: List<MediaMetadata>)

    @Upsert
    suspend fun saveCatalog(value: CatalogCache)

    @Upsert
    suspend fun saveSeason(value: SeasonCache)

    @Upsert
    suspend fun saveCollection(value: CollectionRecord)

    @Upsert
    suspend fun saveProgress(value: ProgressRecord)

    @Insert
    suspend fun insertHistory(value: HistoryRecord)

    @Query("SELECT * FROM watch_history WHERE id = :id")
    suspend fun event(id: String): HistoryRecord?

    @Query("DELETE FROM collection WHERE mediaId = :id")
    suspend fun removeCollection(id: String)

    @Query("DELETE FROM season_progress WHERE mediaId = :id")
    suspend fun removeProgress(id: String)

    // Очистка сетевого кэша
    // Запросы ограничены метаданными, поисковыми выдачами и эпизодами.
    @Query("DELETE FROM catalog_cache WHERE updatedAt <= :cutoff")
    suspend fun expireCatalog(cutoff: Long)

    @Query("DELETE FROM media_metadata WHERE updatedAt <= :cutoff")
    suspend fun expireMetadata(cutoff: Long)

    @Query("""
        UPDATE media_metadata SET detailsUpdatedAt = NULL, runtimeMinutes = NULL,
            averageEpisodeMinutes = NULL, seasonCount = NULL, episodeCount = NULL,
            seriesStatus = 'UNKNOWN', seasonsJson = '[]'
        WHERE detailsUpdatedAt <= :cutoff
    """)
    suspend fun expireDetails(cutoff: Long)

    @Query("DELETE FROM season_cache WHERE updatedAt <= :cutoff")
    suspend fun expireSeasons(cutoff: Long)
}

// Схема базы
// Room открывает указанные таблицы и предоставляет доступ к DiaryDao.
@Database(
    entities = [
        MediaIdentity::class, MediaMetadata::class, CatalogCache::class, SeasonCache::class,
        CollectionRecord::class, ProgressRecord::class, HistoryRecord::class
    ],
    version = 1
)
internal abstract class DiaryDatabase : RoomDatabase() {
    abstract fun diaryDao(): DiaryDao
}
