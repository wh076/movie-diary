package com.moviediary.ui.catalog

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CatalogCategory(val type: MediaType?) {
    ALL(null), MOVIES(MediaType.MOVIE), SERIES(MediaType.TV)
}

data class CatalogUiState(
    val query: String = "",
    val category: CatalogCategory = CatalogCategory.ALL,
    val results: LoadState<List<MediaSummary>> = LoadState.Unavailable
)

fun interface CatalogSource {
    // Пустой запрос запрашивает содержимое каталога по умолчанию.
    suspend fun loadCatalog(query: String): List<MediaSummary>
}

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
        if (uiState.value.results == LoadState.Error) load()
    }

    private fun load(debounce: Boolean = false) {
        val catalogSource = source ?: return
        val query = uiState.value.query.trim()
        loadJob?.cancel()
        mutableState.update { it.copy(results = LoadState.Loading) }
        loadJob = viewModelScope.launch {
            if (debounce) delay(400)
            try {
                val results = catalogSource.loadCatalog(query)
                ensureActive()
                catalog = results.distinctBy { it.key }
                mutableState.update { it.copy(results = matchingItems(it)) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                ensureActive()
                mutableState.update { it.copy(results = LoadState.Error) }
            }
        }
    }

    private fun filter(state: CatalogUiState): CatalogUiState =
        if (state.results is LoadState.Ready) state.copy(results = matchingItems(state)) else state

    private fun matchingItems(state: CatalogUiState): LoadState.Ready<List<MediaSummary>> {
        val type = state.category.type
        return LoadState.Ready(if (type == null) catalog else catalog.filter { it.key.type == type })
    }
}
