package com.moviediary.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiaryCard
import com.moviediary.ui.diary.DiaryFeed
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.card
import com.moviediary.ui.diary.inProgress
import com.moviediary.ui.diary.watchedEpisodes
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.math.roundToInt

data class YearStats(val year: Int, val movies: Int, val series: Int) {
    val total: Int get() = movies + series
}

data class WatchTime(
    val movies: Long? = null,
    val series: Long? = null,
    val incomplete: Boolean = false
) {
    val total: Long? get() = if (movies == null && series == null) null else
        (movies ?: 0L) + (series ?: 0L)
}

data class StatsContent(
    val movies: Int,
    val completedSeries: Int,
    val episodes: Int,
    val rewatches: Int,
    val time: WatchTime,
    val averageRating: Double?,
    val ratedCount: Int,
    val statusCounts: Map<WatchStatus, Int>,
    val topRated: List<DiaryCard>,
    val years: List<YearStats>,
    val emptyCollection: Boolean
)

/** Состояние статистики с рассчитанными показателями и результатом чтения дневника. */
data class StatsUiState(
    val content: LoadState<StatsContent> = LoadState.Unavailable,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

/** Преобразует изменения локального дневника в статистику, которую наблюдает экран. */
class StatsViewModel(repository: DiaryRepository?) : ViewModel() {
    private val diary = DiaryFeed(repository, viewModelScope)
    val uiState = diary.state.map { feed ->
        StatsUiState(when (val state = feed.content) {
            is LoadState.Ready -> LoadState.Ready(statsContent(state.value))
            LoadState.Loading -> LoadState.Loading
            LoadState.Error -> LoadState.Error
            LoadState.Unavailable -> LoadState.Unavailable
        }, feed.refreshing, feed.failure)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StatsUiState())

    fun retry() = diary.reload()
    fun refresh() = diary.reload(refresh = true)
}

// Показатели коллекции и истории
// Статусы берём из коллекции, повторы и просмотры по годам считаем по событиям истории.
internal fun statsContent(snapshot: DiarySnapshot): StatsContent {
    val entries = snapshot.collection
    val completed = entries.filter { it.status == WatchStatus.COMPLETED }
    val ratings = entries.mapNotNull { it.rating }
    val years = snapshot.history.asSequence()
        .filter { !it.isRewatch && it.precision != DatePrecision.UNKNOWN }
        .mapNotNull { event ->
            event.watchedAt?.take(4)?.toIntOrNull()?.let { year -> year to event.title.summary.key.type }
        }
        .groupBy({ it.first }, { it.second })
        .map { (year, types) ->
            val movies = types.count { it == MediaType.MOVIE }
            YearStats(year, movies, types.size - movies)
        }
        .sortedByDescending { it.year }

    return StatsContent(
        movies = completed.count { it.title.summary.key.type == MediaType.MOVIE },
        completedSeries = completed.count { it.title.summary.key.type == MediaType.TV },
        episodes = snapshot.seasons.values.sumOf { it.watchedEpisodes() },
        rewatches = snapshot.history.count { it.isRewatch },
        time = watchTime(snapshot),
        averageRating = ratings.takeIf { it.isNotEmpty() }?.let { (it.average() * 10).roundToInt() / 10.0 },
        ratedCount = ratings.size,
        statusCounts = entries.groupingBy { it.status }.eachCount(),
        topRated = entries.filter { it.rating != null }.sortedByDescending { it.rating }
            .take(5).map(snapshot::card),
        years = years,
        emptyCollection = entries.isEmpty()
    )
}

// Расчёт времени просмотра
// Складываем известную длительность и помечаем итог неполным, если для части записей данных недостаточно.
private fun watchTime(snapshot: DiarySnapshot): WatchTime {
    val history = snapshot.history.groupBy { it.title.summary.key }
    var movies: Long? = null
    var series: Long? = null
    var incomplete = false

    for (events in history.values.filter { it.first().title.summary.key.type == MediaType.MOVIE }) {
        for (event in events) {
            val runtime = event.title.runtimeMinutes?.takeIf { it > 0 }
            if (runtime == null) incomplete = true else movies = (movies ?: 0L) + runtime
        }
    }

    for (entry in snapshot.collection) {
        val title = entry.title
        val key = title.summary.key
        val watchCount = history[key]?.size ?: 0
        if (key.type == MediaType.MOVIE) {
            if (watchCount == 0 && entry.status == WatchStatus.COMPLETED) {
                val runtime = title.runtimeMinutes?.takeIf { it > 0 }
                if (runtime == null) incomplete = true else movies = (movies ?: 0L) + runtime
            }
        } else {
            val seasons = snapshot.seasons[key]
            val watched = seasons.orEmpty().watchedEpisodes()
            val total = title.episodeCount?.takeIf { it > 0 }
            val episodes = if (watchCount > 0 && total != null) {
                val partial = if (entry.status.inProgress() && watched < total) watched else 0
                total.toLong() * watchCount + partial
            } else {
                if (watchCount > 0) incomplete = true
                watched.toLong()
            }
            if (entry.status.inProgress() && seasons == null) incomplete = true
            if (episodes > 0) {
                val runtime = title.averageEpisodeMinutes?.takeIf { it > 0 }
                if (runtime == null) incomplete = true else series = (series ?: 0L) + episodes * runtime
            }
        }
    }
    return WatchTime(movies, series, incomplete)
}
