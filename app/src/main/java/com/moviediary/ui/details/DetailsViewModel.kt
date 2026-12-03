package com.moviediary.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.R
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
enum class WatchStatus(val value: String, val label: Int) {
    WATCHING("watching", R.string.status_watching),
    REWATCHING("rewatching", R.string.status_rewatching),
    COMPLETED("completed", R.string.status_watched),
    PLANNED("planned", R.string.status_planned),
    DROPPED("dropped", R.string.status_dropped),
    NOT_STARTED("not_started", R.string.status_not_started)
}

data class SeasonProgress(val seasonNumber: Int, val watchedCount: Int)

data class SeriesDetails(
    val seasonCount: Int? = null,
    // В общее число эпизодов входят только обычные сезоны.
    val episodeCount: Int? = null,
    val seasonsProgress: List<SeasonProgress>? = null
)

data class MediaDetails(
    val summary: MediaSummary,
    val originalTitle: String? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val runtimeMinutes: Int? = null,
    val series: SeriesDetails? = null,
    val personalRating: Int? = null,
    val status: WatchStatus? = null
)

data class WatchProgress(val watched: Int, val total: Int?) {
    val fraction: Float?
        get() = total?.takeIf { it > 0 }?.let { (watched.toFloat() / it).coerceIn(0f, 1f) }
}

data class DetailsUiState(
    val details: LoadState<MediaDetails> = LoadState.Unavailable,
    val progress: WatchProgress? = null,
    val watchedSeasons: List<SeasonProgress>? = null,
    val canEdit: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false
)

fun interface DetailsSource {
    suspend fun loadDetails(key: MediaKey): MediaDetails
}

interface PersonalDetailsActions {
    suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails
    suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails
}

class DetailsViewModel(
    private val key: MediaKey,
    private val repository: DiaryRepository?
) : ViewModel() {
    private val mutableState = MutableStateFlow(DetailsUiState(canEdit = repository != null))
    val uiState = mutableState.asStateFlow()

    init {
        load()
    }

    fun retry() {
        if (uiState.value.details == LoadState.Error) load()
    }

    fun onRatingChange(rating: Int) {
        if (rating !in 1..10) return
        save { details ->
            val newRating = rating.takeUnless { it == details.personalRating }
            setRating(key, newRating)
        }
    }

    fun onStatusChange(status: WatchStatus) {
        val details = (uiState.value.details as? LoadState.Ready)?.value
        if (details?.status == status) return
        save { setStatus(key, status) }
    }

    private fun load() {
        val detailsSource = repository ?: return
        mutableState.value = uiState.value.copy(details = LoadState.Loading)
        viewModelScope.launch {
            try {
                val details = detailsSource.loadDetails(key)
                ensureActive()
                showDetails(details)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                ensureActive()
                mutableState.value = uiState.value.copy(details = LoadState.Error)
            }
        }
    }

    private fun save(change: suspend PersonalDetailsActions.(MediaDetails) -> MediaDetails) {
        val editor = repository ?: return
        val state = uiState.value
        val details = (state.details as? LoadState.Ready)?.value ?: return
        if (state.saving) return

        mutableState.value = state.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            try {
                val updated = editor.change(details)
                ensureActive()
                showDetails(updated)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                ensureActive()
                mutableState.value = uiState.value.copy(saving = false, saveFailed = true)
            }
        }
    }

    private fun showDetails(details: MediaDetails) {
        require(details.summary.key == key)
        val series = details.series.takeIf { key.type == MediaType.TV }
        val seasons = series?.seasonsProgress
        mutableState.value = uiState.value.copy(
            details = LoadState.Ready(details),
            progress = seasons?.let { rows ->
                WatchProgress(rows.filter { it.seasonNumber > 0 }.sumOf { it.watchedCount }, series.episodeCount)
            },
            watchedSeasons = seasons?.filter { it.watchedCount > 0 }
                ?.sortedWith(compareBy({ it.seasonNumber == 0 }, { it.seasonNumber })),
            saving = false,
            saveFailed = false
        )
    }
}
