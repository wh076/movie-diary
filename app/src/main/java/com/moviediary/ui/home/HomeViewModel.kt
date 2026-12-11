package com.moviediary.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiaryCard
import com.moviediary.ui.diary.DiaryFeed
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.diary.WatchEvent
import com.moviediary.ui.diary.card
import com.moviediary.ui.diary.watchedEpisodes
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaType
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ContinuingShow(val card: DiaryCard, val season: Int?, val awaitingEpisodes: Boolean)
data class RecentWatch(val event: WatchEvent, val dateLabel: String)
data class MonthSummary(val movies: Int, val series: Int, val hasEvents: Boolean)

data class HomeContent(
    val continuing: List<ContinuingShow>,
    val recent: List<RecentWatch>,
    val month: MonthSummary,
    val planned: List<DiaryCard>
)

/** Состояние главной включает сводку дневника, индикатор обновления и возможную ошибку. */
data class HomeUiState(
    val content: LoadState<HomeContent> = LoadState.Unavailable,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

/** Строит главную из снимка дневника и текущего месяца. */
class HomeViewModel(repository: DiaryRepository?) : ViewModel() {
    private val diary = DiaryFeed(repository, viewModelScope)
    private val currentMonth = MutableStateFlow(Calendar.getInstance())

    // Поток состояния главной
    // Пересчитываем сводку при изменении базы или даты и храним последнюю версию в StateFlow.
    val uiState = combine(diary.state, currentMonth) { feed, now ->
        HomeUiState(when (val content = feed.content) {
            is LoadState.Ready -> LoadState.Ready(homeContent(content.value, now))
            LoadState.Loading -> LoadState.Loading
            LoadState.Error -> LoadState.Error
            LoadState.Unavailable -> LoadState.Unavailable
        }, feed.refreshing, feed.failure)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    // Возврат на экран и обновление
    // При возобновлении экрана берём дату заново, чтобы учесть смену месяца.
    fun onResume() {
        currentMonth.value = Calendar.getInstance()
    }

    fun refresh() {
        onResume()
        diary.reload(refresh = true)
    }

    fun retry() = diary.reload()
}

// Подготовка разделов главной
// Из коллекции выбираем планы и сериалы в процессе, из истории берём недавнее и сводку за месяц.
internal fun homeContent(snapshot: DiarySnapshot, now: Calendar): HomeContent {
    val year = now.get(Calendar.YEAR)
    val month = (now.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
    val monthPrefix = "$year-$month"
    val dated = snapshot.history.filter { it.watchedAt != null && it.precision != DatePrecision.UNKNOWN }
    val thisMonth = dated.filter {
        when (it.precision) {
            DatePrecision.DAY -> it.watchedAt?.startsWith("$monthPrefix-") == true
            DatePrecision.MONTH -> it.watchedAt == monthPrefix
            else -> false
        }
    }
    val continuing = listOf(WatchStatus.WATCHING, WatchStatus.REWATCHING).flatMap { status ->
        snapshot.collection.filter { it.status == status && it.title.summary.key.type == MediaType.TV }
    }.map { entry ->
        val seasons = snapshot.seasons[entry.title.summary.key].orEmpty()
        val season = seasons.filter { it.number > 0 && it.watchedCount > 0 }.maxOfOrNull { it.number }
        val known = seasons.filter { it.number > 0 }.mapNotNull { it.episodeCount }
        val ongoing = entry.title.seriesStatus in listOf(SeriesStatus.ONGOING, SeriesStatus.UNKNOWN)
        ContinuingShow(
            snapshot.card(entry), season,
            ongoing && known.isNotEmpty() && seasons.watchedEpisodes() >= known.sum()
        )
    }
    return HomeContent(
        continuing,
        dated.sortedByDescending { it.watchedAt }.take(5).map { RecentWatch(it, dateLabel(it, year)) },
        MonthSummary(
            thisMonth.count { !it.isRewatch && it.title.summary.key.type == MediaType.MOVIE },
            thisMonth.count { !it.isRewatch && it.title.summary.key.type == MediaType.TV },
            thisMonth.isNotEmpty()
        ),
        snapshot.collection.filter { it.status == WatchStatus.PLANNED }.map(snapshot::card)
    )
}

private fun dateLabel(event: WatchEvent, currentYear: Int): String {
    val iso = event.watchedAt.orEmpty()
    val parts = iso.split('-')
    val year = parts.firstOrNull()?.toIntOrNull() ?: return iso
    val month = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return iso
    val monthName = DateFormatSymbols(Locale.forLanguageTag("ru-RU")).shortMonths[month - 1]
    if (event.precision == DatePrecision.MONTH) return "$monthName $year"
    val day = parts.getOrNull(2)?.toIntOrNull() ?: return iso
    return if (year == currentYear) "$day $monthName" else "$day $monthName $year"
}
