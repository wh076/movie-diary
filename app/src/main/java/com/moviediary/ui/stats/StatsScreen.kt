package com.moviediary.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DiaryMediaCard
import com.moviediary.ui.diary.DiaryPanel
import com.moviediary.ui.diary.DiarySection
import com.moviediary.ui.diary.MetricRow
import com.moviediary.ui.diary.StatusLabel
import com.moviediary.ui.diary.diaryCardSpacing
import com.moviediary.ui.media.RefreshError
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadFeedback

// Экран статистики
// Выводит рассчитанные ViewModel значения и отдельно показывает состояния загрузки и пустой коллекции.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    state: StatsUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaKey) -> Unit
) {
    val result = state.content
    if (result !is LoadState.Ready) {
        MediaLoadFeedback(result, R.string.diary_unavailable, onRetry, failure = state.failure)
        return
    }
    val stats = result.value
    // Показатели дневника
    // Жест повторно читает локальные данные, а карточки лучших оценок ведут к подробностям.
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(diaryCardSpacing)
        ) {
            state.failure?.let { failure -> item { RefreshError(failure) } }
            if (stats.emptyCollection) {
                item { DiaryPanel { Text(stringResource(R.string.stats_empty)) } }
            } else {
                item {
                    DiarySection(stringResource(R.string.stats_watched)) {
                        MetricRow(stringResource(R.string.watched_movies), stats.movies.toString())
                        MetricRow(stringResource(R.string.completed_series), stats.completedSeries.toString())
                        MetricRow(stringResource(R.string.stats_episodes), stats.episodes.toString())
                        MetricRow(stringResource(R.string.stats_rewatches), stats.rewatches.toString())
                    }
                }
                item { WatchTimeSection(stats.time) }
                item {
                    DiarySection(stringResource(R.string.stats_rating)) {
                        val average = stats.averageRating
                        if (average == null) {
                            Text(stringResource(R.string.stats_no_ratings))
                        } else {
                            MetricRow(stringResource(R.string.stats_rating), stringResource(R.string.stats_average, average))
                            MetricRow(stringResource(R.string.stats_rated_count), stats.ratedCount.toString())
                        }
                    }
                }
                item {
                    DiarySection(stringResource(R.string.stats_statuses)) {
                        WatchStatus.entries.forEach { status ->
                            Row(Modifier.fillMaxWidth()) {
                                StatusLabel(status, Modifier.weight(1f))
                                Text((stats.statusCounts[status] ?: 0).toString())
                            }
                        }
                    }
                }
                item { Text(stringResource(R.string.stats_top), style = MaterialTheme.typography.titleLarge) }
                if (stats.topRated.isEmpty()) item { DiaryPanel { Text(stringResource(R.string.stats_no_ratings)) } }
                items(stats.topRated) { row ->
                    val summary = row.entry.title.summary
                    DiaryMediaCard(summary, { onMediaClick(summary.key) }) {
                        row.entry.rating?.let { Text(stringResource(R.string.rating_value, it)) }
                    }
                }
                item { Text(stringResource(R.string.stats_years), style = MaterialTheme.typography.titleLarge) }
                if (stats.years.isEmpty()) item { DiaryPanel { Text(stringResource(R.string.stats_no_years)) } }
                items(stats.years, key = { it.year }) { year ->
                    DiaryPanel {
                        Text(year.year.toString(), style = MaterialTheme.typography.titleMedium)
                        MetricRow(stringResource(R.string.watched_movies), year.movies.toString())
                        MetricRow(stringResource(R.string.completed_series), year.series.toString())
                        MetricRow(stringResource(R.string.stats_total), year.total.toString())
                    }
                }
            }
        }
    }
}

// Время просмотра
// Отображаем известные значения и сообщаем, когда длительность рассчитана лишь по части записей.
@Composable
private fun WatchTimeSection(time: WatchTime) {
    DiarySection(stringResource(R.string.stats_time)) {
        MetricRow(stringResource(R.string.stats_total), duration(time.total))
        MetricRow(stringResource(R.string.stats_movie_time), duration(time.movies))
        MetricRow(stringResource(R.string.stats_series_time), duration(time.series))
        if (time.incomplete) Text(stringResource(R.string.stats_time_incomplete))
    }
}

@Composable
private fun duration(minutes: Long?): String {
    if (minutes == null) return stringResource(R.string.no_data)
    return if (minutes < 60) stringResource(R.string.stats_minutes, minutes)
    else stringResource(R.string.stats_hours_minutes, minutes / 60, minutes % 60)
}
