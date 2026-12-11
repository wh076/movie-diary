package com.moviediary.ui.diary

import com.moviediary.data.model.Episode
import com.moviediary.ui.catalog.CatalogSource
import com.moviediary.ui.details.DetailsSource
import com.moviediary.ui.details.PersonalDetailsActions
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Общий контракт для каталога, карточки, личных изменений и наблюдения за дневником. */
interface DiaryRepository : CatalogSource, DetailsSource, PersonalDetailsActions {
    // Каждый подписчик получает текущий снимок и последующие обновления.
    fun observeDiary(): Flow<DiarySnapshot>
    suspend fun refreshDiary()
    fun episodeUpdates(key: MediaKey, season: Int, forceRefresh: Boolean): Flow<List<Episode>> = emptyFlow()
}

// Снимок содержит только активные записи. Отсутствующий список сезонов означает,
// что прогресс недоступен. В известных сезонах без просмотров watchedCount равен 0.
data class DiarySnapshot(
    val collection: List<DiaryEntry>,
    val history: List<WatchEvent>,
    val seasons: Map<MediaKey, List<DiarySeason>>
)

data class DiaryTitle(
    val summary: MediaSummary,
    val genres: List<DiaryGenre> = emptyList(),
    val runtimeMinutes: Int? = null,
    val averageEpisodeMinutes: Int? = null,
    val episodeCount: Int? = null, // Только эпизоды основных сезонов.
    val seriesStatus: SeriesStatus = SeriesStatus.UNKNOWN
)

enum class SeriesStatus { ONGOING, ENDED, CANCELLED, UNKNOWN }

data class DiaryGenre(val id: String, val name: String)

data class DiaryEntry(val title: DiaryTitle, val status: WatchStatus, val rating: Int?)

data class DiarySeason(val number: Int, val episodeCount: Int?, val watchedCount: Int)

enum class DatePrecision { DAY, MONTH, YEAR, UNKNOWN }

/** Подтверждённое в диалоге действие с ID для безопасного повтора записи. */
data class WatchConfirmation(
    val id: String,
    val watchedAt: String?,
    val precision: DatePrecision,
    val isRewatch: Boolean
)

data class WatchEvent(
    val id: String,
    val title: DiaryTitle,
    // ISO YYYY-MM-DD, YYYY-MM, YYYY или null в зависимости от точности.
    val watchedAt: String?,
    val precision: DatePrecision,
    val isRewatch: Boolean,
    val rating: Int?
)
