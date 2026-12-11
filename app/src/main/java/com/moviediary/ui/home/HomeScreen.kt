package com.moviediary.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.diary.DiaryMediaCard
import com.moviediary.ui.diary.DiarySection
import com.moviediary.ui.diary.MetricRow
import com.moviediary.ui.diary.ProgressLabel
import com.moviediary.ui.diary.diaryCardSpacing
import com.moviediary.ui.media.RefreshError
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadFeedback

// Главная страница дневника
// Получает уже рассчитанные разделы и передаёт нажатие на произведение через его ключ.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaKey) -> Unit
) {
    val listState = rememberLazyListState()
    val loaded = state.content
    if (loaded !is LoadState.Ready) {
        MediaLoadFeedback(loaded, R.string.diary_unavailable, onRetry, failure = state.failure)
        return
    }
    val content = loaded.value
    // Локальное обновление и список разделов
    // Жест перечитывает дневник. У каждого раздела есть сообщение для пустого содержимого.
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(diaryCardSpacing)
        ) {
            state.failure?.let { failure -> item { RefreshError(failure) } }

            item { HomeSectionHeader(R.string.home_continue, R.string.home_continue_empty, content.continuing.isEmpty()) }
            items(content.continuing) { show ->
                val summary = show.card.entry.title.summary
                DiaryMediaCard(summary, { onMediaClick(summary.key) }) {
                    show.card.progress?.let { ProgressLabel(it) }
                    show.season?.let { Text(stringResource(R.string.season_number, it)) }
                    if (show.awaitingEpisodes) Text(stringResource(R.string.awaiting_episodes), color = MaterialTheme.colorScheme.primary)
                }
            }

            item { HomeSectionHeader(R.string.home_recent, R.string.home_recent_empty, content.recent.isEmpty()) }
            items(content.recent, key = { "history:${it.event.id}" }) { recent ->
                val summary = recent.event.title.summary
                DiaryMediaCard(summary, { onMediaClick(summary.key) }) {
                    Text(recent.dateLabel)
                    recent.event.rating?.let { Text(stringResource(R.string.personal_rating, stringResource(R.string.rating_value, it))) }
                    if (recent.event.isRewatch) Text(stringResource(R.string.rewatch_label), color = MaterialTheme.colorScheme.primary)
                }
            }

            item {
                DiarySection(stringResource(R.string.home_month)) {
                    val month = content.month
                    if (month.hasEvents) {
                        MetricRow(stringResource(R.string.watched_movies), month.movies.toString())
                        MetricRow(stringResource(R.string.completed_series), month.series.toString())
                    } else {
                        Text(stringResource(R.string.home_month_empty))
                    }
                }
            }

            item { HomeSectionHeader(R.string.home_planned, R.string.home_planned_empty, content.planned.isEmpty()) }
            items(content.planned) { planned ->
                val summary = planned.entry.title.summary
                DiaryMediaCard(summary, { onMediaClick(summary.key) }) {}
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(title: Int, emptyText: Int, empty: Boolean) {
    if (empty) {
        DiarySection(stringResource(title)) { Text(stringResource(emptyText)) }
    } else {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    }
}
