package com.moviediary

import com.moviediary.ui.details.MediaDetails
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiaryEntry
import com.moviediary.ui.diary.DiaryGenre
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.diary.DiarySeason
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.DiaryTitle
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.diary.WatchEvent
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal fun title(
    id: String,
    name: String = id,
    type: MediaType = MediaType.MOVIE,
    year: Int? = null,
    genre: DiaryGenre? = null,
    runtime: Int? = null,
    episodeMinutes: Int? = null,
    episodes: Int? = null,
    seriesStatus: SeriesStatus = SeriesStatus.UNKNOWN
) = DiaryTitle(
    MediaSummary(MediaKey(id, type), name, year), listOfNotNull(genre),
    runtime, episodeMinutes, episodes, seriesStatus
)

internal fun entry(
    title: DiaryTitle,
    status: WatchStatus = WatchStatus.PLANNED,
    rating: Int? = null
) = DiaryEntry(title, status, rating)

internal fun event(
    id: String,
    title: DiaryTitle,
    date: String?,
    precision: DatePrecision = DatePrecision.DAY,
    repeat: Boolean = false
) = WatchEvent(id, title, date, precision, repeat, null)

internal fun snapshot(
    entries: List<DiaryEntry> = emptyList(),
    history: List<WatchEvent> = emptyList(),
    seasons: Map<MediaKey, List<DiarySeason>> = emptyMap()
) = DiarySnapshot(entries, history, seasons)

internal open class TestDiaryRepository : DiaryRepository {
    override fun observeDiary(): Flow<DiarySnapshot> = flowOf(snapshot())
    override suspend fun refreshDiary() = Unit
    override suspend fun loadCatalog(query: String): List<MediaSummary> = emptyList()
    override suspend fun loadDetails(key: MediaKey): MediaDetails = error("Unexpected loadDetails")
    override suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails = error("Unexpected setRating")
    override suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails = error("Unexpected setStatus")
}
