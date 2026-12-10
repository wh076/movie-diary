package com.moviediary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.moviediary.ui.catalog.CatalogCategory
import com.moviediary.ui.catalog.CatalogViewModel
import com.moviediary.ui.collection.CollectionFilters
import com.moviediary.ui.collection.CollectionSort
import com.moviediary.ui.collection.CollectionViewModel
import com.moviediary.ui.details.DetailsViewModel
import com.moviediary.ui.details.MediaDetails
import com.moviediary.ui.details.SeasonProgress
import com.moviediary.ui.details.SeriesDetails
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadException
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.profile.ProfileViewModel
import com.moviediary.ui.profile.ThemeMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
/** Проверяет переходы UiState с управляемым временем и тестовым репозиторием. */
class ScreenStateTest {
    // Жизненный цикл тестовых ViewModel
    // Хранилище очищается после каждого теста, чтобы завершить корутины моделей.
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private var modelCount = 0

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun <T : ViewModel> keep(model: T): T {
        store.put((modelCount++).toString(), model)
        return model
    }

    // Восстановление параметров и темы из SavedStateHandle
    @Test fun extraFiltersResetTogetherAndSavedValuesRestore() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val model = keep(CollectionViewModel(saved, null))
        model.onQuery("дом")
        model.onStatus(WatchStatus.REWATCHING)
        model.onSort(CollectionSort.RATING)
        model.onType(MediaType.TV)
        model.onYear(2022)
        model.onGenre("drama")
        runCurrent()
        assertEquals(
            CollectionFilters("дом", WatchStatus.REWATCHING, MediaType.TV, CollectionSort.RATING, 2022, "drama"),
            model.uiState.value.filters
        )
        model.resetExtraFilters()
        runCurrent()
        val expected = CollectionFilters("дом", WatchStatus.REWATCHING, sort = CollectionSort.RATING)
        assertEquals(expected, model.uiState.value.filters)
        val savedValue = saved.get<String>("collection.filters")
        val restored = keep(CollectionViewModel(SavedStateHandle(mapOf("collection.filters" to savedValue)), null))
        assertEquals(expected, restored.uiState.value.filters)
    }

    @Test fun themeModeIsRestoredFromSavedState() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val profile = keep(ProfileViewModel(saved))
        assertEquals(ThemeMode.DARK, profile.uiState.value.themeMode)
        profile.onThemeChange(ThemeMode.LIGHT)
        runCurrent()
        assertEquals(ThemeMode.LIGHT, profile.uiState.value.themeMode)
        profile.onThemeChange(ThemeMode.SYSTEM)
        runCurrent()
        assertEquals(ThemeMode.SYSTEM, profile.uiState.value.themeMode)
        val value = saved.get<String>("theme_mode")
        val restored = keep(ProfileViewModel(SavedStateHandle(mapOf("theme_mode" to value))))
        assertEquals(ThemeMode.SYSTEM, restored.uiState.value.themeMode)
    }

    // Отмена устаревшего поиска и восстановление после ошибки
    @Test fun catalogCancelsPreviousQueryAndRetriesFailedResult() = runTest(dispatcher) {
        val movie = title("same-id").summary
        val series = title("same-id", type = MediaType.TV).summary
        val repo = object : TestDiaryRepository() {
            var cancelled = false
            var calls = 0
            override suspend fun loadCatalog(query: String): List<MediaSummary> = when (query) {
                "old" -> try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
                "new" -> if (++calls == 1) error("Unavailable") else listOf(movie, series, movie)
                else -> emptyList()
            }
        }
        val model = keep(CatalogViewModel(SavedStateHandle(), repo))
        assertEquals(LoadState.Loading, model.uiState.value.results)
        runCurrent()
        assertEquals(LoadState.Ready(emptyList<MediaSummary>()), model.uiState.value.results)
        model.onQueryChange("old")
        advanceTimeBy(401)
        model.onQueryChange("new")
        advanceTimeBy(401)
        assertTrue(repo.cancelled)
        assertEquals(LoadState.Error, model.uiState.value.results)
        model.retry()
        runCurrent()
        assertEquals(LoadState.Ready(listOf(movie, series)), model.uiState.value.results)
        model.onCategoryChange(CatalogCategory.SERIES)
        assertEquals(LoadState.Ready(listOf(series)), model.uiState.value.results)
    }

    // Подтверждённые данные и ошибка сохранения карточки
    @Test fun detailsUsesCommittedResponseAndKeepsPreviousDataOnSaveFailure() = runTest(dispatcher) {
        val summary = title("local-show", type = MediaType.TV).summary
        val initial = MediaDetails(summary, personalRating = 7, status = WatchStatus.WATCHING)
        val updated = initial.copy(
            status = WatchStatus.COMPLETED,
            series = SeriesDetails(1, 8, listOf(SeasonProgress(0, 3), SeasonProgress(1, 8)))
        )
        val repo = object : TestDiaryRepository() {
            var loadCalls = 0
            var statusCalls = 0
            val pendingSave = CompletableDeferred<MediaDetails>()
            val ratingChanges = mutableListOf<Int?>()

            override suspend fun loadDetails(key: MediaKey): MediaDetails {
                assertEquals(summary.key, key)
                if (++loadCalls == 1) error("Unavailable")
                return initial
            }

            override suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails {
                assertEquals(WatchStatus.COMPLETED, status)
                statusCalls++
                return pendingSave.await()
            }

            override suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails {
                ratingChanges += rating
                error("Write failed")
            }
        }
        val model = keep(DetailsViewModel(summary.key, repo))
        runCurrent()
        assertEquals(LoadState.Error, model.uiState.value.details)
        model.retry()
        runCurrent()
        assertEquals(LoadState.Ready(initial), model.uiState.value.details)

        model.onStatusChange(WatchStatus.COMPLETED)
        model.onStatusChange(WatchStatus.COMPLETED)
        runCurrent()
        assertTrue(model.uiState.value.saving)
        assertEquals(LoadState.Ready(initial), model.uiState.value.details)
        repo.pendingSave.complete(updated)
        runCurrent()
        assertEquals(LoadState.Ready(updated), model.uiState.value.details)
        assertEquals(8, model.uiState.value.progress?.watched)
        assertEquals(listOf(1, 0), model.uiState.value.watchedSeasons?.map { it.seasonNumber })

        model.onStatusChange(WatchStatus.COMPLETED)
        model.onRatingChange(11)
        model.onRatingChange(7)
        runCurrent()
        assertEquals(1, repo.statusCalls)
        assertEquals(1, repo.ratingChanges.size)
        assertNull(repo.ratingChanges.single())
        assertTrue(model.uiState.value.saveFailed)
        assertFalse(model.uiState.value.saving)
        assertEquals(LoadState.Ready(updated), model.uiState.value.details)
    }

    // Обновление при наличии кэша
    // Управляем завершением потока, чтобы проверить состояние до и после ошибки.
    @Test fun catalogRefreshKeepsQueryAndFilterWhenFilteredResultsAreEmptyAndNetworkFails() = runTest(dispatcher) {
        val movie = title("movie").summary
        val attempts = mutableListOf<Pair<String, Boolean>>()
        val pendingRefresh = CompletableDeferred<Unit>()
        val repo = object : TestDiaryRepository() {
            override fun catalogUpdates(query: String, forceRefresh: Boolean) = flow {
                attempts += query to forceRefresh
                emit(listOf(movie))
                if (forceRefresh) pendingRefresh.await()
            }
        }
        val model = keep(CatalogViewModel(
            SavedStateHandle(mapOf("query" to "Дом", "category" to CatalogCategory.SERIES.name)),
            repo
        ))
        runCurrent()
        val before = model.uiState.value
        assertEquals(LoadState.Ready(emptyList<MediaSummary>()), before.results)

        model.retry()
        runCurrent()
        model.retry()
        runCurrent()
        assertEquals(listOf("Дом" to false, "Дом" to true), attempts)
        assertEquals(before.copy(refreshing = true), model.uiState.value)

        pendingRefresh.completeExceptionally(MediaLoadException(MediaFailure.OFFLINE))
        runCurrent()
        assertEquals(before.copy(failure = MediaFailure.OFFLINE), model.uiState.value)
        model.onCategoryChange(CatalogCategory.ALL)
        assertEquals(LoadState.Ready(listOf(movie)), model.uiState.value.results)
    }

    @Test fun detailsRefreshKeepsCachedDetailsWhenNetworkFails() = runTest(dispatcher) {
        val details = MediaDetails(title("movie").summary, personalRating = 7)
        val attempts = mutableListOf<Boolean>()
        val pendingRefresh = CompletableDeferred<Unit>()
        val repo = object : TestDiaryRepository() {
            override fun detailsUpdates(key: MediaKey, forceRefresh: Boolean) = flow {
                assertEquals(details.summary.key, key)
                attempts += forceRefresh
                if (forceRefresh) pendingRefresh.await()
                emit(details)
            }
        }
        val model = keep(DetailsViewModel(details.summary.key, repo))
        runCurrent()
        val before = model.uiState.value
        assertEquals(LoadState.Ready(details), before.details)

        model.retry()
        runCurrent()
        model.retry()
        runCurrent()
        assertEquals(listOf(false, true), attempts)
        assertEquals(before.copy(refreshing = true), model.uiState.value)

        pendingRefresh.completeExceptionally(MediaLoadException(MediaFailure.OFFLINE))
        runCurrent()
        assertEquals(before.copy(failure = MediaFailure.OFFLINE), model.uiState.value)
    }

    // Быстрое добавление в планы для обоих типов произведений
    @Test fun addToCollectionSavesFilmAndSeriesAsPlannedOnce() = runTest(dispatcher) {
        for (type in MediaType.entries) {
            val details = MediaDetails(title("new", type = type).summary)
            val statuses = mutableListOf<WatchStatus>()
            val repo = object : TestDiaryRepository() {
                override suspend fun loadDetails(key: MediaKey) = details

                override suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails {
                    assertEquals(details.summary.key, key)
                    statuses += status
                    return details.copy(status = status)
                }
            }
            val model = keep(DetailsViewModel(details.summary.key, repo))
            runCurrent()
            model.onAddToCollection()
            model.onAddToCollection()
            runCurrent()
            model.onAddToCollection()
            runCurrent()

            assertEquals(listOf(WatchStatus.PLANNED), statuses)
            assertEquals(LoadState.Ready(details.copy(status = WatchStatus.PLANNED)), model.uiState.value.details)
        }
    }
}
