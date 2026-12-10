package com.moviediary.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaLoadFeedback
import com.moviediary.ui.media.MediaPoster
import com.moviediary.ui.media.MediaType
import java.util.UUID

// Экран карточки
// Отображает UiState, а правки отправляет в ViewModel через переданные обработчики.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    state: DetailsUiState,
    onRetry: () -> Unit,
    onRatingChange: (Int) -> Unit,
    onStatusChange: (WatchStatus) -> Unit,
    onAddToCollection: () -> Unit,
    onSeasonProgress: (Int, Int) -> Unit,
    onConfirmWatch: (WatchConfirmation) -> Unit,
    onRemove: () -> Unit,
    onEpisodesRequested: (Int, Boolean) -> Unit,
    onEpisodesClosed: () -> Unit
) {
    // Восстановление диалогов
    // Сохраняем ID подтверждения и признаки открытых диалогов при пересоздании экрана.
    var watchId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingRewatch by rememberSaveable { mutableStateOf(false) }
    var seasonNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var remove by rememberSaveable { mutableStateOf(false) }
    val result = state.details
    if (result !is LoadState.Ready) {
        MediaLoadFeedback(result, R.string.details_unavailable, onRetry, failure = state.failure)
        return
    }

    val details = result.value
    val enabled = state.canEdit && !state.saving && !state.refreshing
    val series = details.series.takeIf { details.summary.key.type == MediaType.TV }
    // Подтверждение закрывается после получения ID успешно записанного действия.
    LaunchedEffect(state.lastWatchId) {
        if (state.lastWatchId != null && state.lastWatchId == watchId) watchId = null
    }
    watchId?.let { id ->
        WatchDialog(id, confirmingRewatch, state, onConfirmWatch) { watchId = null }
    }
    seasonNumber?.let { number ->
        val season = series?.seasonsProgress?.firstOrNull { it.seasonNumber == number }
        if (season != null) {
            SeasonDialog(season, state, onEpisodesRequested, onSeasonProgress) {
                onEpisodesClosed()
                seasonNumber = null
            }
        }
    }
    if (remove) {
        RemoveDialog(onConfirm = {
            remove = false
            onRemove()
        }, onDismiss = { remove = false })
    }
    // Содержимое карточки
    // Обновление запускает повторную загрузку, а уже готовые данные остаются на экране.
    PullToRefreshBox(
        modifier = Modifier.fillMaxSize(),
        isRefreshing = state.refreshing,
        onRefresh = onRetry
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            state.failure?.let { failure ->
                item {
                    Text(stringResource(failure.label), color = MaterialTheme.colorScheme.error)
                }
            }
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MediaPoster(details.summary.posterUrl, Modifier.size(width = 180.dp, height = 270.dp))
                }
            }
            item {
                MediaInformation(details) {
                    if (state.canEdit) {
                        if (details.status == null) {
                            Button(onClick = onAddToCollection, enabled = enabled) {
                                Text(stringResource(R.string.data_add_to_collection))
                            }
                        } else {
                            Text(
                                stringResource(R.string.data_in_collection, stringResource(details.status.label)),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        when {
                            state.saving -> Text(stringResource(R.string.details_saving))
                            state.saveFailed -> Text(
                                stringResource(state.saveFailure?.label ?: R.string.details_save_failed),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            item {
                PersonalDetails(
                    details = details,
                    enabled = enabled,
                    onRatingChange = onRatingChange,
                    onStatusChange = onStatusChange
                )
            }
            if (details.canConfirmWatch) item {
                OutlinedButton(onClick = {
                    confirmingRewatch = details.hasWatchHistory
                    watchId = UUID.randomUUID().toString()
                }, enabled = enabled) {
                    Text(stringResource(if (details.hasWatchHistory) R.string.data_rewatch else R.string.data_watch))
                }
            }
            if (details.status != null) item {
                TextButton(onClick = { remove = true }, enabled = enabled) {
                    Text(stringResource(R.string.data_remove))
                }
            }
            if (!state.canEdit) item { Text(stringResource(R.string.details_edit_unavailable)) }
            // Сезоны и прогресс
            // Выбор сезона открывает диалог, а итоговый прогресс приходит из ViewModel.
            if (series != null) {
                item { SeriesProgress(series, state.progress) }
                val seasons = series.seasonsProgress.orEmpty()
                if (seasons.isNotEmpty()) item {
                    DetailsMenu(
                        label = stringResource(R.string.data_edit_season),
                        enabled = enabled,
                        options = seasons,
                        optionLabel = { seasonLabel(it.seasonNumber) },
                        onSelect = { seasonNumber = it.seasonNumber }
                    )
                }
                item {
                    Text(
                        stringResource(R.string.watched_episodes),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                val watched = state.watchedSeasons
                when {
                    watched == null -> item { Text(stringResource(R.string.no_data)) }
                    watched.isEmpty() -> item { Text(stringResource(R.string.no_watched_episodes)) }
                    else -> items(watched, key = { it.seasonNumber }) { season ->
                        val label = if (season.seasonNumber == 0) {
                            stringResource(R.string.specials)
                        } else {
                            stringResource(R.string.season_number, season.seasonNumber)
                        }
                        val episodes = if (season.watchedCount == 1) {
                            stringResource(R.string.first_episode)
                        } else {
                            stringResource(R.string.watched_episode_range, season.watchedCount)
                        }
                        Text(stringResource(R.string.season_watched_episodes, label, episodes))
                    }
                }
            }
        }
    }
}

// Блоки карточки
// Блок сведений принимает отдельный Composable для действия с коллекцией.
@Composable
private fun MediaInformation(details: MediaDetails, collectionAction: @Composable () -> Unit) {
    val summary = details.summary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(summary.title, style = MaterialTheme.typography.headlineSmall)
        collectionAction()
        details.originalTitle?.takeIf { it.isNotBlank() && it != summary.title }?.let {
            Text(stringResource(R.string.original_title, it))
        }
        Text(listOfNotNull(stringResource(summary.key.type.label), summary.year?.toString())
            .joinToString(" · "))
        summary.tmdbRating?.let {
            Text(stringResource(R.string.tmdb_rating, it), color = MaterialTheme.colorScheme.primary)
        }
        if (summary.key.type == MediaType.MOVIE) {
            details.runtimeMinutes?.let { Text(stringResource(R.string.runtime_minutes, it)) }
        }
        if (details.genres.isNotEmpty()) {
            Text(stringResource(R.string.genres, details.genres.joinToString(", ")))
        }
        Text(stringResource(R.string.overview), style = MaterialTheme.typography.titleMedium)
        Text(details.overview?.takeIf(String::isNotBlank) ?: stringResource(R.string.no_data))
    }
}

@Composable
private fun SeriesProgress(series: SeriesDetails, progress: WatchProgress?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        series.seasonCount?.let { Text(stringResource(R.string.season_count, it)) }
        series.episodeCount?.let { Text(stringResource(R.string.episode_count, it)) }
        Text(stringResource(R.string.watch_progress), style = MaterialTheme.typography.titleMedium)
        if (progress == null) {
            Text(stringResource(R.string.no_data))
        } else {
            progress.fraction?.let { fraction ->
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }
            val total = progress.total
            Text(
                if (total == null) stringResource(R.string.watched_count_unknown_total, progress.watched)
                else stringResource(R.string.watched_count, progress.watched, total)
            )
        }
    }
}

// Меню личных данных
// Отображают сохранённые значения и передают выбранную оценку или статус.
@Composable
private fun PersonalDetails(
    details: MediaDetails,
    enabled: Boolean,
    onRatingChange: (Int) -> Unit,
    onStatusChange: (WatchStatus) -> Unit
) {
    val rating = details.personalRating?.let { stringResource(R.string.rating_value, it) }
        ?: stringResource(R.string.rating_unset)
    val status = details.status?.let { stringResource(it.label) } ?: stringResource(R.string.no_data)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DetailsMenu(
            label = stringResource(R.string.personal_rating, rating),
            enabled = enabled,
            options = (1..10).toList(),
            optionLabel = {
                if (it == details.personalRating) stringResource(R.string.clear_rating, it)
                else it.toString()
            },
            onSelect = onRatingChange
        )
        DetailsMenu(
            label = stringResource(R.string.watch_status, status),
            enabled = enabled,
            options = WatchStatus.entries,
            optionLabel = { stringResource(it.label) },
            onSelect = onStatusChange
        )
    }
}

@Composable
private fun <T> DetailsMenu(
    label: String,
    enabled: Boolean,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text(label) }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}
