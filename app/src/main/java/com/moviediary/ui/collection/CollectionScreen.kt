package com.moviediary.ui.collection

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DiaryMediaCard
import com.moviediary.ui.diary.DiaryPanel
import com.moviediary.ui.diary.ProgressLabel
import com.moviediary.ui.diary.StatusLabel
import com.moviediary.ui.diary.diaryCardSpacing
import com.moviediary.ui.media.RefreshError
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadFeedback
import com.moviediary.ui.media.MediaType

// Экран коллекции
// Значения фильтров приходят из ViewModel. Раскрытие блока дополнительных фильтров сохраняется в состоянии Compose.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    state: CollectionUiState,
    onQuery: (String) -> Unit,
    onStatus: (WatchStatus?) -> Unit,
    onType: (MediaType?) -> Unit,
    onSort: (CollectionSort) -> Unit,
    onYear: (Int?) -> Unit,
    onGenre: (String?) -> Unit,
    onResetExtras: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaKey) -> Unit
) {
    val filters = state.filters
    val content = (state.content as? LoadState.Ready)?.value
    var extrasExpanded by rememberSaveable { mutableStateOf(false) }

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
            // Поиск, фильтры и сортировка
            // Выбор передаётся обработчикам, а годы и жанры приходят вместе с содержимым коллекции.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = filters.query,
                        onValueChange = onQuery,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.catalog_search)) },
                        singleLine = true,
                        trailingIcon = {
                            if (filters.query.isNotEmpty()) {
                                TextButton(onClick = { onQuery("") }) { Text(stringResource(R.string.search_clear)) }
                            }
                        }
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filters.status == null,
                            onClick = { onStatus(null) },
                            label = { Text(stringResource(R.string.category_all)) }
                        )
                        WatchStatus.entries.forEach { status ->
                            FilterChip(
                                selected = filters.status == status,
                                onClick = { onStatus(status) },
                                label = { StatusLabel(status) }
                            )
                        }
                    }

                    FilterMenu(
                        title = stringResource(R.string.collection_sort),
                        selected = sortLabel(filters.sort),
                        options = CollectionSort.entries,
                        label = { sortLabel(it) },
                        onSelect = onSort
                    )
                    val hasExtras = filters.type != null || filters.year != null || filters.genreId != null
                    FilterChip(
                        selected = hasExtras || extrasExpanded,
                        onClick = { extrasExpanded = !extrasExpanded },
                        label = {
                            Text(stringResource(if (extrasExpanded) R.string.hide_filters else R.string.extra_filters))
                        }
                    )
                    if (extrasExpanded) {
                        DiaryPanel {
                            FilterMenu(
                                stringResource(R.string.collection_type), typeLabel(filters.type),
                                listOf(null, MediaType.MOVIE, MediaType.TV), { typeLabel(it) }, onType
                            )
                            val years = content?.years.orEmpty()
                            if (years.isNotEmpty() || filters.year != null) {
                                FilterMenu(
                                    stringResource(R.string.collection_year),
                                    filters.year?.toString() ?: stringResource(R.string.category_all),
                                    listOf(null) + years,
                                    { it?.toString() ?: stringResource(R.string.category_all) },
                                    onYear
                                )
                            }
                            val genres = content?.genres.orEmpty()
                            if (genres.isNotEmpty() || filters.genreId != null) {
                                val chosen = genres.firstOrNull { it.id == filters.genreId }?.name
                                FilterMenu(
                                    stringResource(R.string.collection_genre),
                                    chosen ?: stringResource(
                                        if (filters.genreId == null) R.string.category_all else R.string.no_data
                                    ),
                                    listOf(null) + genres,
                                    { it?.name ?: stringResource(R.string.category_all) },
                                    { onGenre(it?.id) }
                                )
                            }
                            if (hasExtras) {
                                TextButton(onClick = onResetExtras) { Text(stringResource(R.string.reset_filters)) }
                            }
                        }
                    }
                }
            }

            // Список и обратная связь
            // Готовые строки остаются видимыми при ошибке повторного чтения.
            if (content != null) state.failure?.let { failure -> item { RefreshError(failure) } }
            when {
                content == null -> item {
                    MediaLoadFeedback(state.content, R.string.diary_unavailable, onRetry, failure = state.failure)
                }
                content.rows.isEmpty() -> item { DiaryPanel { Text(stringResource(content.emptyMessage)) } }
                else -> items(content.rows, key = {
                    val key = it.entry.title.summary.key
                    "${key.type.routeValue}:${key.id}"
                }) { row ->
                    val summary = row.entry.title.summary
                    DiaryMediaCard(summary, { onMediaClick(summary.key) }) {
                        StatusLabel(row.entry.status)
                        val rating = row.entry.rating?.let { stringResource(R.string.rating_value, it) }
                            ?: stringResource(R.string.rating_unset)
                        Text(stringResource(R.string.personal_rating, rating))
                        row.progress?.let { ProgressLabel(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun typeLabel(type: MediaType?): String = stringResource(when (type) {
    MediaType.MOVIE -> R.string.category_movies
    MediaType.TV -> R.string.category_series
    null -> R.string.category_all
})

@Composable
private fun sortLabel(sort: CollectionSort): String = stringResource(when (sort) {
    CollectionSort.TITLE -> R.string.sort_title
    CollectionSort.RATING -> R.string.sort_rating
})

// Общее меню фильтра
// Вызывающий код задаёт варианты, подписи и действие для выбранного значения.
@Composable
private fun <T> FilterMenu(
    title: String,
    selected: String,
    options: List<T>,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text(stringResource(R.string.filter_value, title, selected))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    expanded = false
                    onSelect(option)
                })
            }
        }
    }
}
