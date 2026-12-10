package com.moviediary.ui.collection

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.R
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DiaryCard
import com.moviediary.ui.diary.DiaryFeed
import com.moviediary.ui.diary.DiaryGenre
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.card
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaType
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class CollectionSort { TITLE, RATING }

@Serializable
data class CollectionFilters(
    val query: String = "",
    val status: WatchStatus? = null,
    val type: MediaType? = null,
    val sort: CollectionSort = CollectionSort.TITLE,
    val year: Int? = null,
    val genreId: String? = null
)

data class CollectionContent(
    val rows: List<DiaryCard>,
    val years: List<Int>,
    val genres: List<DiaryGenre>,
    val emptyMessage: Int
)

/** Содержит действующие фильтры, результат обработки коллекции и состояние обновления. */
data class CollectionUiState(
    val filters: CollectionFilters = CollectionFilters(),
    val content: LoadState<CollectionContent> = LoadState.Unavailable,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

/** Соединяет сохранённые параметры списка с потоком локальных записей дневника. */
class CollectionViewModel(
    private val savedState: SavedStateHandle,
    repository: DiaryRepository?
) : ViewModel() {
    private val diary = DiaryFeed(repository, viewModelScope)
    private val filters = savedState.getStateFlow(FILTERS_KEY, Json.encodeToString(CollectionFilters()))

    // Новый снимок Room или новые фильтры пересчитывают список и публикуют его в StateFlow.
    val uiState = combine(filters, diary.state) { encoded, feed ->
        val filters = decodeFilters(encoded)
        CollectionUiState(filters, when (val state = feed.content) {
            is LoadState.Ready -> LoadState.Ready(collectionContent(state.value, filters))
            LoadState.Loading -> LoadState.Loading
            LoadState.Error -> LoadState.Error
            LoadState.Unavailable -> LoadState.Unavailable
        }, feed.refreshing, feed.failure)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        CollectionUiState(filters = decodeFilters(filters.value))
    )

    // Действия пользователя
    // Записываем изменения фильтров в SavedStateHandle, откуда их получает combine.
    fun onQuery(value: String) = updateFilters { copy(query = value) }
    fun onStatus(value: WatchStatus?) = updateFilters { copy(status = value) }
    fun onType(value: MediaType?) = updateFilters { copy(type = value) }
    fun onSort(value: CollectionSort) = updateFilters { copy(sort = value) }
    fun onYear(value: Int?) = updateFilters { copy(year = value) }
    fun onGenre(value: String?) = updateFilters { copy(genreId = value) }
    fun resetExtraFilters() = updateFilters { copy(type = null, year = null, genreId = null) }

    fun retry() = diary.reload()
    fun refresh() = diary.reload(refresh = true)

    // Сохранение параметров фильтрации
    // Набор фильтров сохраняем как JSON-строку. Некорректное значение заменяем настройками по умолчанию.
    private fun updateFilters(change: CollectionFilters.() -> CollectionFilters) {
        savedState[FILTERS_KEY] = Json.encodeToString(decodeFilters(filters.value).change())
    }

    private fun decodeFilters(value: String): CollectionFilters = try {
        Json.decodeFromString<CollectionFilters>(value)
    } catch (_: SerializationException) {
        CollectionFilters()
    }

    private companion object {
        const val FILTERS_KEY = "collection.filters"
    }
}

// Подготовка содержимого списка
// Из снимка получаем строки и доступные годы и жанры. После фильтров применяем поиск и сортировку.
internal fun collectionContent(snapshot: DiarySnapshot, filters: CollectionFilters): CollectionContent {
    val entries = snapshot.collection
    val collator = Collator.getInstance(Locale.forLanguageTag("ru-RU"))
    val matchingFilters = entries.filter { entry ->
        (filters.status == null || filters.status == entry.status) &&
            (filters.type == null || filters.type == entry.title.summary.key.type) &&
            (filters.year == null || filters.year == entry.title.summary.year) &&
            (filters.genreId == null || entry.title.genres.any { it.id == filters.genreId })
    }
    val query = filters.query.trim()
    val found = matchingFilters.filter { it.title.summary.title.contains(query, ignoreCase = true) }
    val ordered = when (filters.sort) {
        CollectionSort.TITLE -> found.sortedWith { a, b ->
            collator.compare(a.title.summary.title, b.title.summary.title)
        }
        CollectionSort.RATING -> found.sortedByDescending { it.rating ?: -1 }
    }
    val emptyMessage = when {
        entries.isEmpty() -> R.string.collection_empty
        matchingFilters.isEmpty() -> R.string.collection_filtered_empty
        else -> R.string.catalog_no_results
    }
    return CollectionContent(
        rows = ordered.map(snapshot::card),
        years = entries.mapNotNull { it.title.summary.year }.distinct().sortedDescending(),
        genres = entries.flatMap { it.title.genres }.distinctBy { it.id }
            .sortedWith { a, b -> collator.compare(a.name, b.name) },
        emptyMessage = emptyMessage
    )
}
