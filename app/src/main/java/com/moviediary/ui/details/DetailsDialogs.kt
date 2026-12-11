package com.moviediary.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.diary.isValidDate
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.RefreshError

// Подтверждение просмотра
// Черновик даты привязан к ID действия и сохраняется при пересоздании интерфейса.
@Composable
internal fun WatchDialog(
    id: String,
    rewatch: Boolean,
    state: DetailsUiState,
    onConfirm: (WatchConfirmation) -> Unit,
    onDismiss: () -> Unit
) {
    var date by rememberSaveable(id) { mutableStateOf("") }
    val confirmation = watchConfirmation(id, date, rewatch)
    AlertDialog(
        onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(stringResource(if (rewatch) R.string.data_rewatch else R.string.data_watch)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    enabled = !state.saving,
                    singleLine = true,
                    label = { Text(stringResource(R.string.data_watch_date)) },
                    isError = confirmation == null,
                    supportingText = { Text(stringResource(R.string.data_watch_date_format)) }
                )
                SaveFeedback(state)
            }
        },
        confirmButton = {
            TextButton(
                enabled = confirmation != null && !state.saving && !state.refreshing,
                onClick = { confirmation?.let(onConfirm) }
            ) { Text(stringResource(R.string.data_confirm)) }
        },
        dismissButton = { CancelButton(!state.saving, onDismiss) }
    )
}

// Прогресс сезона и список серий
// Эпизоды запрашиваются при раскрытии списка. Введённое число проверяем перед передачей в ViewModel.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeasonDialog(
    season: SeasonProgress,
    state: DetailsUiState,
    onEpisodesRequested: (Int, Boolean) -> Unit,
    onSave: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var count by rememberSaveable(season.seasonNumber) { mutableStateOf(season.watchedCount.toString()) }
    var showEpisodes by rememberSaveable(season.seasonNumber) { mutableStateOf(false) }
    val available = season.episodeCount
    val watched = count.toIntOrNull()?.takeIf { available != null && it in 0..available }
    LaunchedEffect(showEpisodes, season.seasonNumber) {
        if (showEpisodes) onEpisodesRequested(season.seasonNumber, false)
    }
    AlertDialog(
        onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(seasonLabel(season.seasonNumber)) },
        text = {
            val currentSeason = state.episodeSeason == season.seasonNumber
            val content: @Composable () -> Unit = {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (available != null) {
                        OutlinedTextField(
                            value = count,
                            onValueChange = { count = it.take(9) },
                            enabled = !state.saving,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.data_season_count, available)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = watched == null
                        )
                    } else {
                        Text(stringResource(R.string.watched_count_unknown_total, season.watchedCount))
                    }
                    SaveFeedback(state)
                    if (showEpisodes && currentSeason) {
                        val episodes = (state.episodes as? LoadState.Ready)?.value
                        state.episodeFailure?.let { RefreshError(it) }
                        if (state.episodes == LoadState.Error) {
                            TextButton(onClick = { onEpisodesRequested(season.seasonNumber, true) }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                        if (episodes != null) {
                            if (episodes.isEmpty()) Text(stringResource(R.string.no_data))
                            episodes.forEach { episode ->
                                val label = stringResource(R.string.data_episode, episode.number)
                                Text(listOfNotNull(label, episode.title).joinToString(" · "))
                            }
                        }
                    } else if (!showEpisodes) {
                        TextButton(onClick = { showEpisodes = true }) {
                            Text(stringResource(R.string.data_show_episodes))
                        }
                    }
                }
            }
            if (showEpisodes) {
                PullToRefreshBox(
                    isRefreshing = currentSeason && state.loadingEpisodes,
                    onRefresh = { onEpisodesRequested(season.seasonNumber, true) }
                ) { content() }
            } else {
                content()
            }
        },
        confirmButton = {
            if (available != null) TextButton(
                enabled = watched != null && watched != season.watchedCount && !state.saving && !state.refreshing,
                onClick = { watched?.let { onSave(season.seasonNumber, it) } }
            ) { Text(stringResource(R.string.data_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) {
            Text(stringResource(R.string.data_close))
        } }
    )
}

// Удаление из коллекции и общие элементы диалогов
@Composable
internal fun RemoveDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.data_remove)) },
        text = { Text(stringResource(R.string.data_remove_message)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.data_confirm)) } },
        dismissButton = { CancelButton(true, onDismiss) }
    )
}

@Composable
internal fun seasonLabel(number: Int): String =
    if (number == 0) stringResource(R.string.specials) else stringResource(R.string.season_number, number)

@Composable
private fun CancelButton(enabled: Boolean, onDismiss: () -> Unit) {
    TextButton(onClick = onDismiss, enabled = enabled) { Text(stringResource(R.string.data_cancel)) }
}

@Composable
private fun SaveFeedback(state: DetailsUiState) {
    when {
        state.saving -> Text(stringResource(R.string.details_saving))
        state.saveFailed -> Text(
            stringResource(state.saveFailure?.label ?: R.string.details_save_failed),
            color = MaterialTheme.colorScheme.error
        )
    }
}

// Проверка даты и подготовка команды
// Длина строки задаёт точность, а проверка даты отбрасывает невозможные календарные значения.
internal fun watchConfirmation(id: String, date: String, rewatch: Boolean): WatchConfirmation? {
    val value = date.trim()
    val precision = when (value.length) {
        0 -> DatePrecision.UNKNOWN
        4 -> DatePrecision.YEAR
        7 -> DatePrecision.MONTH
        10 -> DatePrecision.DAY
        else -> return null
    }
    return WatchConfirmation(id, value.ifEmpty { null }, precision, rewatch).takeIf { it.isValidDate() }
}
