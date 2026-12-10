package com.moviediary.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.EmptyScreen
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadFeedback
import com.moviediary.ui.media.MediaPoster
import com.moviediary.ui.media.MediaSummary

// Экран каталога
// Получает готовое состояние от ViewModel через граф и передаёт пользовательские действия в колбэки.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    state: CatalogUiState,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (CatalogCategory) -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaKey) -> Unit
) {
    // Поиск и категории
    // Поле и чипы читают значения UiState, поэтому восстановленные параметры сразу видны.
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth(),
            label = { Text(stringResource(R.string.catalog_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    TextButton(onClick = { onQueryChange("") }) {
                        Text(stringResource(R.string.search_clear))
                    }
                }
            }
        )
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CatalogCategory.entries.forEach { category ->
                FilterChip(
                    selected = state.category == category,
                    onClick = { onCategoryChange(category) },
                    label = { Text(stringResource(category.label())) }
                )
            }
        }

        // Выдача и обратная связь
        // Пустой успешный результат оставляем в прокручиваемом списке, чтобы работал жест обновления.
        when (val results = state.results) {
            is LoadState.Ready -> {
                state.failure?.let {
                    Text(
                        stringResource(it.label),
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.error
                    )
                }
                PullToRefreshBox(
                    modifier = Modifier.fillMaxSize(),
                    isRefreshing = state.refreshing,
                    onRefresh = onRetry
                ) {
                    val isEmpty = results.value.isEmpty()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = if (isEmpty) PaddingValues(0.dp)
                            else PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isEmpty) {
                            item {
                                val message = when {
                                    state.query.isNotBlank() -> R.string.catalog_no_results
                                    state.category != CatalogCategory.ALL -> R.string.catalog_category_empty
                                    else -> R.string.catalog_empty
                                }
                                EmptyScreen(stringResource(message), Modifier.fillParentMaxSize())
                            }
                        } else {
                            items(results.value, key = { "${it.key.type.routeValue}:${it.key.id}" }) { item ->
                                CatalogCard(item, onClick = { onMediaClick(item.key) })
                            }
                        }
                    }
                }
            }
            else -> MediaLoadFeedback(results, R.string.catalog_unavailable, onRetry, failure = state.failure)
        }
    }
}

private fun CatalogCategory.label(): Int = when (this) {
    CatalogCategory.ALL -> R.string.category_all
    CatalogCategory.MOVIES -> R.string.category_movies
    CatalogCategory.SERIES -> R.string.category_series
}

// Карточка результата
// По нажатию передаём ключ произведения через обработчик родительского экрана.
@Composable
private fun CatalogCard(item: MediaSummary, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MediaPoster(item.posterUrl, Modifier.size(width = 76.dp, height = 114.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(stringResource(item.key.type.label), item.year?.toString())
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                item.tmdbRating?.let { rating ->
                    Text(
                        stringResource(R.string.tmdb_rating, rating),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
