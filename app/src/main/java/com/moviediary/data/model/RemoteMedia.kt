package com.moviediary.data.model

import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaSummary
import kotlinx.serialization.Serializable

internal data class RemoteMedia(
    val summary: MediaSummary,
    val tmdbId: Long,
    val originalTitle: String?,
    val overview: String?,
    val genres: List<CachedGenre>,
    val runtimeMinutes: Int? = null,
    val averageEpisodeMinutes: Int? = null,
    val seasonCount: Int? = null,
    val episodeCount: Int? = null,
    val seriesStatus: SeriesStatus = SeriesStatus.UNKNOWN,
    val seasons: List<CachedSeason> = emptyList()
)

@Serializable
internal data class CachedGenre(val id: String, val name: String)

@Serializable
internal data class CachedSeason(val number: Int, val episodeCount: Int?)

internal interface MediaRemote {
    suspend fun catalog(query: String): List<RemoteMedia>
    suspend fun details(key: MediaKey, tmdbId: Long): RemoteMedia
    suspend fun episodes(tmdbId: Long, season: Int): List<Episode>
}

@Serializable
data class Episode(val number: Int, val title: String?, val runtimeMinutes: Int?)
