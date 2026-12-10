package com.moviediary.ui.catalog

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.media.mediaFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CatalogCategory(val type: MediaType?) {
    ALL(null), MOVIES(MediaType.MOVIE), SERIES(MediaType.TV)
}

/** Хранит введённый запрос, выбранную категорию и состояние выдачи или обновления. */
data class CatalogUiState(
    val query: String = "",
    val category: CatalogCategory = CatalogCategory.ALL,
    val results: LoadState<List<MediaSummary>> = LoadState.Unavailable,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

fun interface CatalogSource {
    // Пустой запрос запрашивает содержимое каталога по умолчанию.
    suspend fun loadCatalog(query: String): List<MediaSummary>
    fun catalogUpdates(query: String, forceRefresh: Boolean): Flow<List<MediaSummary>> =
        flow { emit(loadCatalog(query)) }
}

/** Принимает действия каталога и публикует последнее состояние через StateFlow только для чтения. */
class CatalogViewModel(
    private val savedState: SavedStateHandle,
    private val source: CatalogSource?
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        CatalogUiState(
            query = savedState.get<String>("query").orEmpty(),
            category = savedState.get<String>("category")?.let(CatalogCategory::valueOf)
                ?: CatalogCategory.ALL
        )
    )
    val uiState = mutableState.asStateFlow()

    private var catalog = emptyList<MediaSummary>()
    private var loadJob: Job? = null

    init {
        load()
    }

    // Поиск и выбор категории
    // Сохраняем ввод в SavedStateHandle. Поиск использует запрос без крайних пробелов, категория фильтрует уже полученные записи.
    fun onQueryChange(query: String) {
        val previousQuery = uiState.value.query.trim()
        savedState["query"] = query
        mutableState.update { it.copy(query = query) }
        if (query.trim() != previousQuery) load(debounce = query.isNotBlank())
    }

    fun onCategoryChange(category: CatalogCategory) {
        savedState["category"] = category.name
        mutableState.update { filter(it.copy(category = category)) }
    }

    fun retry() {
        if (!uiState.value.refreshing) load(forceRefresh = true)
    }

    // Асинхронная загрузка выдачи
    // Новый запрос отменяет предыдущую работу. Пауза в 400 мс откладывает запрос, пока пользователь печатает.
    private fun load(debounce: Boolean = false, forceRefresh: Boolean = false) {
        val catalogSource = source ?: return
        val query = uiState.value.query.trim()
        loadJob?.cancel()
        mutableState.update {
            val results = it.results.takeIf { forceRefresh && it is LoadState.Ready } ?: LoadState.Loading
            it.copy(results = results, refreshing = true, failure = null)
        }
        loadJob = viewModelScope.launch {
            if (debounce) delay(400)
            try {
                // Каждую порцию из кэша или сети фильтруем по текущей категории.
                catalogSource.catalogUpdates(query, forceRefresh).collect { results ->
                    ensureActive()
                    catalog = results.distinctBy { it.key }
                    mutableState.update { it.copy(results = matchingItems(it)) }
                }
                mutableState.update { it.copy(refreshing = false) }
            } catch (exception: CancellationException) {
                throw exception
            // При ошибке обновления оставляем готовую выдачу и отдельно сообщаем причину.
            } catch (error: Exception) {
                ensureActive()
                mutableState.update {
                    it.copy(
                        results = it.results.takeIf { result -> result is LoadState.Ready } ?: LoadState.Error,
                        refreshing = false,
                        failure = error.mediaFailure()
                    )
                }
            }
        }
    }

    // Фильтрация полученной выдачи
    private fun filter(state: CatalogUiState): CatalogUiState =
        if (state.results is LoadState.Ready) state.copy(results = matchingItems(state)) else state

    private fun matchingItems(state: CatalogUiState): LoadState.Ready<List<MediaSummary>> {
        val type = state.category.type
        return LoadState.Ready(if (type == null) catalog else catalog.filter { it.key.type == type })
    }
}
