package com.moviediary.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.R
import com.moviediary.data.model.Episode
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.mediaFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// Модели карточки и личных данных
// Статус имеет устойчивое значение для базы и отдельный ресурс подписи.
@Serializable
enum class WatchStatus(val value: String, val label: Int) {
    WATCHING("watching", R.string.status_watching),
    REWATCHING("rewatching", R.string.status_rewatching),
    COMPLETED("completed", R.string.status_watched),
    PLANNED("planned", R.string.status_planned),
    DROPPED("dropped", R.string.status_dropped),
    NOT_STARTED("not_started", R.string.status_not_started)
}

data class SeasonProgress(val seasonNumber: Int, val watchedCount: Int, val episodeCount: Int? = null)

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
    val status: WatchStatus? = null,
    val hasWatchHistory: Boolean = false,
    val canConfirmWatch: Boolean = false
)

data class WatchProgress(val watched: Int, val total: Int?) {
    val fraction: Float?
        get() = total?.takeIf { it > 0 }?.let { (watched.toFloat() / it).coerceIn(0f, 1f) }
}

/** Разделяет состояние карточки, запись личных данных и загрузку списка серий. */
data class DetailsUiState(
    val details: LoadState<MediaDetails> = LoadState.Unavailable,
    val progress: WatchProgress? = null,
    val watchedSeasons: List<SeasonProgress>? = null,
    val canEdit: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null,
    val saveFailure: MediaFailure? = null,
    val lastWatchId: String? = null,
    val episodeSeason: Int? = null,
    val episodes: LoadState<List<Episode>> = LoadState.Unavailable,
    val episodeFailure: MediaFailure? = null,
    val loadingEpisodes: Boolean = false
)

// Контракты загрузки и редактирования
// В рабочем приложении оба контракта реализует переданный DiaryRepository.
fun interface DetailsSource {
    suspend fun loadDetails(key: MediaKey): MediaDetails
    fun detailsUpdates(key: MediaKey, forceRefresh: Boolean): Flow<MediaDetails> =
        flow { emit(loadDetails(key)) }
}

interface PersonalDetailsActions {
    suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails
    suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails
    suspend fun setSeasonProgress(key: MediaKey, season: Int, watched: Int): MediaDetails =
        throw UnsupportedOperationException()
    suspend fun confirmWatch(key: MediaKey, confirmation: WatchConfirmation): MediaDetails =
        throw UnsupportedOperationException()
    suspend fun removeFromCollection(key: MediaKey): MediaDetails = throw UnsupportedOperationException()
}

/** Управляет карточкой конкретного MediaKey и отдаёт Compose последнее состояние через StateFlow. */
class DetailsViewModel(
    private val key: MediaKey,
    private val repository: DiaryRepository?
) : ViewModel() {
    private val mutableState = MutableStateFlow(DetailsUiState(canEdit = repository != null))
    val uiState = mutableState.asStateFlow()
    private var episodesJob: Job? = null

    init {
        load()
    }

    fun retry() {
        if (!uiState.value.refreshing && !uiState.value.saving) load(forceRefresh = true)
    }

    // Действия с личными данными
    // Повторный выбор текущей оценки снимает её. Кнопка добавления выбирает статус «В планах».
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

    fun onAddToCollection() {
        val details = (uiState.value.details as? LoadState.Ready)?.value ?: return
        if (details.status == null) onStatusChange(WatchStatus.PLANNED)
    }

    fun onSeasonProgress(season: Int, watched: Int) = save { setSeasonProgress(key, season, watched) }

    fun onConfirmWatch(confirmation: WatchConfirmation) =
        save(watchId = confirmation.id) { confirmWatch(key, confirmation) }

    fun onRemove() = save { removeFromCollection(key) }

    // Эпизоды открытого сезона
    // При смене сезона или закрытии списка отменяем прежнюю загрузку, чтобы она не меняла состояние нового диалога.
    fun onEpisodesRequested(season: Int, forceRefresh: Boolean = false) {
        val source = repository ?: return
        val state = uiState.value
        if (state.episodeSeason == season && (!forceRefresh || state.loadingEpisodes)) return
        episodesJob?.cancel()
        mutableState.value = state.copy(
            episodeSeason = season,
            episodes = state.episodes.takeIf { state.episodeSeason == season && it is LoadState.Ready }
                ?: LoadState.Loading,
            episodeFailure = null,
            loadingEpisodes = true
        )
        episodesJob = viewModelScope.launch {
            try {
                source.episodeUpdates(key, season, forceRefresh).collect { episodes ->
                    mutableState.value = uiState.value.copy(episodes = LoadState.Ready(episodes))
                }
                val current = uiState.value
                mutableState.value = current.copy(
                    loadingEpisodes = false,
                    episodes = current.episodes.takeIf { it is LoadState.Ready } ?: LoadState.Error
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val current = uiState.value
                mutableState.value = current.copy(
                    loadingEpisodes = false,
                    episodes = current.episodes.takeIf { it is LoadState.Ready } ?: LoadState.Error,
                    episodeFailure = error.mediaFailure()
                )
            }
        }
    }

    fun onEpisodesClosed() {
        episodesJob?.cancel()
        mutableState.value = uiState.value.copy(
            episodeSeason = null, episodes = LoadState.Unavailable, loadingEpisodes = false, episodeFailure = null
        )
    }

    // Загрузка карточки
    // Корутина привязана к ViewModel. Поток может отдать кэш и затем обновлённую карточку.
    private fun load(forceRefresh: Boolean = false) {
        val detailsSource = repository ?: return
        val previous = uiState.value
        mutableState.value = previous.copy(
            details = previous.details.takeIf { it is LoadState.Ready } ?: LoadState.Loading,
            refreshing = true,
            failure = null
        )
        viewModelScope.launch {
            try {
                detailsSource.detailsUpdates(key, forceRefresh).collect { details ->
                    ensureActive()
                    showDetails(details)
                }
                mutableState.value = uiState.value.copy(refreshing = false)
            } catch (exception: CancellationException) {
                throw exception
            } catch (error: Exception) {
                ensureActive()
                val state = uiState.value
                mutableState.value = state.copy(
                    details = state.details.takeIf { it is LoadState.Ready } ?: LoadState.Error,
                    refreshing = false,
                    failure = error.mediaFailure()
                )
            }
        }
    }

    // Сохранение действий
    // Во время загрузки или записи новые правки пропускаются. Интерфейс получает данные после успешной транзакции.
    private fun save(watchId: String? = null, change: suspend PersonalDetailsActions.(MediaDetails) -> MediaDetails) {
        val editor = repository ?: return
        val state = uiState.value
        val details = (state.details as? LoadState.Ready)?.value ?: return
        if (state.saving || state.refreshing) return

        mutableState.value = state.copy(saving = true, saveFailed = false, saveFailure = null)
        viewModelScope.launch {
            try {
                val updated = editor.change(details)
                ensureActive()
                showDetails(updated)
                if (watchId != null) mutableState.value = uiState.value.copy(lastWatchId = watchId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (error: Exception) {
                ensureActive()
                mutableState.value = uiState.value.copy(
                    saving = false, saveFailed = true, saveFailure = error.mediaFailure()
                )
            }
        }
    }

    // Состояние для отображения
    // Из полученной карточки считаем общий прогресс обычных сезонов и список сезонов с просмотренными сериями.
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
            saveFailed = false,
            saveFailure = null
        )
    }
}
