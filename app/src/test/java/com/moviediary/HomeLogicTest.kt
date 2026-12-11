package com.moviediary

import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiarySeason
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.home.MonthSummary
import com.moviediary.ui.home.homeContent
import com.moviediary.ui.media.MediaType
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверяет выбор недавних просмотров, разделов коллекции и сводку за месяц. */
class HomeLogicTest {
    private val now = GregorianCalendar(2026, Calendar.NOVEMBER, 30)
    private val movie = title("m")
    private val series = title("s", type = MediaType.TV, episodes = 8, seriesStatus = SeriesStatus.ONGOING)

    @Test fun recentHistoryKeepsFiveDatedEventsInDescendingOrder() {
        val events = listOf(
            event("year", movie, "2024", DatePrecision.YEAR),
            event("unknown", movie, null, DatePrecision.UNKNOWN),
            event("oct", movie, "2026-10", DatePrecision.MONTH),
            event("last", movie, "2026-11-18", repeat = true),
            event("old", movie, "2023-02-01"),
            event("nov", movie, "2026-11", DatePrecision.MONTH),
            event("day", movie, "2026-11-01")
        )
        val recent = homeContent(snapshot(history = events), now).recent
        assertEquals(listOf("last", "day", "nov", "oct", "year"), recent.map { it.event.id })
        assertTrue(recent.first().event.isRewatch)
        assertEquals("2024", recent.last().dateLabel)
    }

    @Test fun onlyWatchingOrRewatchingSeriesContinueAndPlannedAreSeparate() {
        val rewatching = title("rewatch", type = MediaType.TV, episodes = 8, seriesStatus = SeriesStatus.ENDED)
        val planned = title("planned", type = MediaType.TV)
        val data = snapshot(
            entries = listOf(
                entry(rewatching, WatchStatus.REWATCHING),
                entry(movie, WatchStatus.WATCHING),
                entry(series, WatchStatus.WATCHING),
                entry(planned)
            ),
            seasons = mapOf(
                series.summary.key to listOf(DiarySeason(0, 2, 2), DiarySeason(2, 8, 8)),
                rewatching.summary.key to listOf(DiarySeason(1, 8, 8))
            )
        )
        val result = homeContent(data, now)
        assertEquals(listOf(series, rewatching), result.continuing.map { it.card.entry.title })
        val current = result.continuing.first()
        assertEquals(2, current.season)
        assertEquals(8, current.card.progress?.watched)
        assertTrue(current.awaitingEpisodes)
        assertFalse(result.continuing.last().awaitingEpisodes)
        assertEquals(listOf(planned), result.planned.map { it.entry.title })
    }

    @Test fun monthlyCountsUseDayAndMonthPrecisionAndExcludeRewatches() {
        val data = snapshot(history = listOf(
            event("day", movie, "2026-11-17"),
            event("month", series, "2026-11", DatePrecision.MONTH),
            event("year", movie, "2026", DatePrecision.YEAR),
            event("unknown", movie, null, DatePrecision.UNKNOWN),
            event("repeat", movie, "2026-11-25", repeat = true),
            event("earlier", series, "2026-10-25")
        ))
        assertEquals(MonthSummary(1, 1, true), homeContent(data, now).month)
        assertEquals(MonthSummary(0, 0, false), homeContent(snapshot(), now).month)
    }
}
