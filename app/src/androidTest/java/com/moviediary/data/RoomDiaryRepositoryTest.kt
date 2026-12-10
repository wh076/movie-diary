package com.moviediary.data

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.moviediary.data.local.DiaryDatabase
import com.moviediary.data.model.CachedSeason
import com.moviediary.data.model.Episode
import com.moviediary.data.model.MediaRemote
import com.moviediary.data.model.RemoteMedia
import com.moviediary.data.remote.tmdbKey
import com.moviediary.data.repository.CATALOG_TTL
import com.moviediary.data.repository.DETAILS_TTL
import com.moviediary.data.repository.RoomDiaryRepository
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadException
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
/** Проверяет Room на Android с изолированным файлом базы и управляемым сетевым источником. */
class RoomDiaryRepositoryTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: DiaryDatabase
    private lateinit var repository: RoomDiaryRepository
    private val databaseName = "repository-test-${UUID.randomUUID()}.db"
    private val remote = TestRemote()
    private var clock = 1_700_000_000_000L
    private val movie = tmdbKey(MediaType.MOVIE, 1)
    private val show = tmdbKey(MediaType.TV, 1)

    @Before fun setUp() = openDatabase()

    @After fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    // Повторное открытие базы, TTL и совместное обновление выдачи
    @Test fun restoresExactQueriesAndFullDetailsFromDiskAfterReopening() = runBlocking {
        val defaultCatalog = repository.loadCatalog("")
        val query = repository.loadCatalog("  Искомое  ")
        val details = repository.loadDetails(movie)
        repository.setStatus(movie, WatchStatus.PLANNED)
        assertTrue(repository.loadCatalog("пусто").isEmpty())
        database.close()
        remote.offline = true
        openDatabase()
        assertEquals(defaultCatalog, repository.loadCatalog(""))
        assertEquals(query, repository.loadCatalog("искомое"))
        assertEquals(details.copy(status = WatchStatus.PLANNED), repository.loadDetails(movie))
        assertTrue(repository.loadCatalog("пусто").isEmpty())
        assertEquals(3, remote.catalogRequests)
        assertEquals(1, remote.detailsRequests)
    }

    @Test fun emitsStaleCacheBeforeWaitingForNetworkAndUpdatesRoom() = runBlocking {
        val old = repository.loadCatalog("")
        clock += CATALOG_TTL
        remote.title = "Новая версия"
        val allowResponse = CompletableDeferred<Unit>()
        remote.waitForCatalog = allowResponse
        val values = Channel<List<MediaSummary>>(2)
        val refresh = launch { repository.catalogUpdates("", false).collect { values.send(it) } }
        withTimeout(5_000) {
            assertEquals(old, values.receive())
            allowResponse.complete(Unit)
            assertEquals("Новая версия", values.receive().first().title)
            refresh.join()
        }
        assertEquals("Новая версия", repository.loadCatalog("").first().title)
        assertEquals(2, remote.catalogRequests)
    }

    @Test fun expiredCacheSurvivesNetworkErrorAndColdStartReportsFailure() = runBlocking {
        remote.offline = true
        assertEquals(MediaFailure.OFFLINE, failure { repository.loadCatalog("") })
        assertEquals(MediaFailure.OFFLINE, failure { repository.loadDetails(movie) })
        remote.offline = false
        val saved = repository.loadCatalog("")
        val details = repository.loadDetails(movie)
        clock += DETAILS_TTL
        remote.offline = true
        val emitted = mutableListOf<List<MediaSummary>>()
        assertEquals(MediaFailure.OFFLINE, failure { repository.catalogUpdates("", false).toList(emitted) })
        assertEquals(listOf(saved), emitted)
        assertEquals(details, repository.loadDetails(movie))
    }

    @Test fun sharesAnInFlightRefreshForTheSameQuery() = runBlocking {
        val allowResponse = CompletableDeferred<Unit>()
        remote.waitForCatalog = allowResponse
        val first = async { repository.loadCatalog("один") }
        withTimeout(5_000) { remote.catalogStarted.await() }
        val another = async { repository.loadCatalog("ОДИН") }
        allowResponse.complete(Unit)
        assertEquals(first.await(), another.await())
        assertEquals(1, remote.catalogRequests)
    }

    // Личные записи, события просмотра и сохранность данных
    @Test fun statusAndRatingChangesUpdateSnapshotWithoutCreatingHistory() = runBlocking {
        repository.loadCatalog("")
        val updates = Channel<DiarySnapshot>(Channel.UNLIMITED)
        val observer = launch { repository.observeDiary().collect { updates.send(it) } }
        try {
            withTimeout(5_000) { assertTrue(updates.receive().collection.isEmpty()) }
            repository.setStatus(movie, WatchStatus.PLANNED)
            assertEquals(WatchStatus.PLANNED, withTimeout(5_000) { updates.receive() }.collection.single().status)
            assertEquals(WatchStatus.WATCHING, repository.setStatus(movie, WatchStatus.WATCHING).status)
            assertEquals(9, repository.setRating(movie, 9).personalRating)
            assertEquals(MediaFailure.OPERATION, failure { repository.setRating(movie, 11) })
            assertEquals(9, repository.loadDetails(movie).personalRating)
            assertNull(repository.setRating(movie, null).personalRating)
            val latest = repository.observeDiary().first()
            assertTrue(latest.history.isEmpty())
            assertNull(latest.collection.single().rating)
        } finally {
            observer.cancel()
        }
    }

    @Test fun progressBoundsAndConfirmedSeriesCompletionExcludeSpecials() = runBlocking {
        repository.loadDetails(show)
        assertEquals(MediaFailure.OPERATION, failure { repository.confirmWatch(show, event("too-early")) })
        assertEquals(MediaFailure.OPERATION, failure { repository.setSeasonProgress(show, 1, 4) })
        assertEquals(MediaFailure.OPERATION, failure { repository.setSeasonProgress(show, 1, -1) })
        repository.setSeasonProgress(show, 0, 1)
        val progress = repository.setSeasonProgress(show, 1, 3)
        assertTrue(progress.canConfirmWatch)
        assertTrue(repository.observeDiary().first().history.isEmpty())
        assertEquals(WatchStatus.COMPLETED, repository.confirmWatch(show, event("series")).status)
        val latest = repository.observeDiary().first()
        assertEquals(listOf(1, 3), latest.seasons.getValue(show).map { it.watchedCount })
        assertEquals(3, latest.history.single().title.episodeCount)
        assertFalse(latest.history.single().isRewatch)
    }

    @Test fun historyUsesRatingAtWatchAndIsIdempotentAcrossReopen() = runBlocking {
        repository.loadDetails(movie)
        repository.setRating(movie, 8)
        val first = event("movie")
        repository.confirmWatch(movie, first)
        repository.setRating(movie, 10)
        val repeat = event("repeat", true)
        repository.confirmWatch(movie, repeat)
        database.close()
        openDatabase()
        repository.confirmWatch(movie, first)
        repository.confirmWatch(movie, repeat)
        repository.confirmWatch(movie, event("duplicate-first"))
        val history = repository.observeDiary().first().history.associateBy { it.id }
        assertEquals(setOf("movie", "repeat"), history.keys)
        assertEquals(8, history.getValue("movie").rating)
        assertEquals(10, history.getValue("repeat").rating)
        assertEquals(DatePrecision.MONTH, history.getValue("repeat").precision)
        assertTrue(history.getValue("repeat").isRewatch)
    }

    @Test fun refreshAndRemovalPreserveTheIntendedUserData() = runBlocking {
        repository.loadDetails(show)
        repository.setSeasonProgress(show, 1, 3)
        repository.setRating(show, 7)
        repository.confirmWatch(show, event("finished"))
        clock += DETAILS_TTL
        remote.title = "Обновлено"
        val details = repository.loadDetails(show)
        assertEquals("Обновлено", details.summary.title)
        assertEquals(7, details.personalRating)
        assertEquals(3, details.series?.seasonsProgress?.first { it.seasonNumber == 1 }?.watchedCount)
        repository.removeFromCollection(show)
        val latest = repository.observeDiary().first()
        assertTrue(latest.collection.isEmpty())
        assertEquals(0, latest.seasons.getValue(show).sumOf { it.watchedCount })
        assertEquals(7, latest.history.single().rating)
    }

    // Очистка метаданных и независимый кэш эпизодов
    @Test fun retainsPersonalDataWhenProviderCacheIsPurged() = runBlocking {
        repository.loadDetails(movie)
        repository.setRating(movie, 8)
        repository.confirmWatch(movie, event("retention"))
        clock += 151 * DETAILS_TTL
        remote.offline = true
        val snapshot = repository.observeDiary().first()
        assertEquals("Данные недоступны", snapshot.collection.single().title.summary.title)
        assertEquals(8, snapshot.history.single().rating)
    }

    @Test fun episodeListIsCachedIndependently() = runBlocking {
        repository.loadDetails(show)
        val expected = listOf(Episode(1, "Первая серия", 40))
        assertEquals(listOf(expected), repository.episodeUpdates(show, 1, false).toList())
        clock += DETAILS_TTL
        remote.offline = true
        val emitted = mutableListOf<List<Episode>>()
        assertEquals(MediaFailure.OFFLINE, failure { repository.episodeUpdates(show, 1, false).toList(emitted) })
        assertEquals(listOf(expected), emitted)
    }

    // Вспомогательные данные и изоляция базы
    private fun event(id: String, repeat: Boolean = false) =
        WatchConfirmation(id, "2026-02", DatePrecision.MONTH, repeat)

    private fun openDatabase() {
        database = Room.databaseBuilder(context, DiaryDatabase::class.java, databaseName).build()
        repository = RoomDiaryRepository(database, remote, "Данные недоступны") { clock }
    }

    private suspend fun failure(block: suspend () -> Unit): MediaFailure? = try {
        block()
        null
    } catch (error: MediaLoadException) {
        error.failure
    }

    private class TestRemote : MediaRemote {
        var offline = false
        var title = "Исходная версия"
        var catalogRequests = 0
        var detailsRequests = 0
        var waitForCatalog: CompletableDeferred<Unit>? = null
        val catalogStarted = CompletableDeferred<Unit>()

        override suspend fun catalog(query: String): List<RemoteMedia> {
            catalogRequests++
            catalogStarted.complete(Unit)
            waitForCatalog?.await()
            requireNetwork()
            return when (query.lowercase()) {
                "" -> listOf(media(MediaType.MOVIE), media(MediaType.TV))
                "пусто" -> emptyList()
                else -> listOf(media(MediaType.TV))
            }
        }

        override suspend fun details(key: MediaKey, tmdbId: Long): RemoteMedia {
            detailsRequests++
            requireNetwork()
            return media(key.type)
        }

        override suspend fun episodes(tmdbId: Long, season: Int): List<Episode> {
            requireNetwork()
            return listOf(Episode(1, "Первая серия", 40))
        }

        private fun media(type: MediaType): RemoteMedia {
            val tv = type == MediaType.TV
            return RemoteMedia(
                MediaSummary(tmdbKey(type, 1), title), 1, null, "Описание", emptyList(),
                seasonCount = 1.takeIf { tv }, episodeCount = 3.takeIf { tv },
                seriesStatus = if (tv) SeriesStatus.ENDED else SeriesStatus.UNKNOWN,
                seasons = if (tv) listOf(CachedSeason(0, 2), CachedSeason(1, 3)) else emptyList()
            )
        }

        private fun requireNetwork() {
            if (offline) throw MediaLoadException(MediaFailure.OFFLINE)
        }
    }
}
