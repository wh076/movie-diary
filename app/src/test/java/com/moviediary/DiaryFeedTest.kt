package com.moviediary

import com.moviediary.ui.diary.DiaryFeed
import com.moviediary.ui.diary.DiarySnapshot
import com.moviediary.ui.media.LoadState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
/** Проверяет замену подписки и получение изменений после первого снимка. */
class DiaryFeedTest {
    @Test fun retriesEmptyFlowAndReceivesLaterUpdatesWithoutReloading() = runTest {
        val next = MutableStateFlow(snapshot())
        val repo = object : TestDiaryRepository() {
            var attempts = 0
            override fun observeDiary(): Flow<DiarySnapshot> = if (++attempts == 1) emptyFlow() else next
        }
        val feed = DiaryFeed(repo, backgroundScope)
        assertEquals(LoadState.Loading, feed.state.value.content)
        runCurrent()
        assertEquals(LoadState.Error, feed.state.value.content)
        feed.reload()
        runCurrent()
        assertEquals(LoadState.Ready(snapshot()), feed.state.value.content)
        next.value = snapshot(listOf(entry(title("planned"))))
        runCurrent()
        assertEquals(LoadState.Ready(next.value), feed.state.value.content)
    }

    @Test fun reloadCancelsOldObserverAndOnlyRefreshesOnExplicitRequest() = runTest {
        val repo = object : TestDiaryRepository() {
            var cancelled = 0
            var refreshed = 0
            val pending = CompletableDeferred<Unit>()
            override fun observeDiary() = flow {
                try {
                    emit(snapshot())
                    awaitCancellation()
                } finally {
                    cancelled++
                }
            }

            override suspend fun refreshDiary() {
                refreshed++
                pending.await()
                error("Refresh failed")
            }
        }
        val feed = DiaryFeed(repo, backgroundScope)
        runCurrent()
        feed.reload(refresh = true)
        feed.reload(refresh = true)
        runCurrent()
        assertEquals(1, repo.cancelled)
        assertEquals(1, repo.refreshed)
        assertEquals(LoadState.Ready(snapshot()), feed.state.value.content)
        assertTrue(feed.state.value.refreshing)
        repo.pending.complete(Unit)
        runCurrent()
        assertFalse(feed.state.value.refreshing)
        assertNotNull(feed.state.value.failure)
        assertEquals(LoadState.Ready(snapshot()), feed.state.value.content)
        feed.reload()
        runCurrent()
        assertEquals(1, repo.refreshed)
        assertEquals(LoadState.Ready(snapshot()), feed.state.value.content)
    }
}
