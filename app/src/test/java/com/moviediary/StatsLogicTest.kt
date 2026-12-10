package com.moviediary

import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.DiarySeason
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.stats.WatchTime
import com.moviediary.ui.stats.YearStats
import com.moviediary.ui.stats.statsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверяет сводку из коллекции и истории на заранее известных значениях. */
class StatsLogicTest {
    private val movie = title("same-id", runtime = 100)
    private val series = title("same-id", type = MediaType.TV, episodeMinutes = 30, episodes = 8)
    private val planned = title("planned", runtime = 90)

    // Счётчики, оценки и даты просмотров
    @Test fun countsCompletedStatusesEpisodesAndRewatchesIndependently() {
        val result = statsContent(snapshot(
            entries = listOf(entry(movie, WatchStatus.COMPLETED), entry(series, WatchStatus.COMPLETED), entry(planned)),
            history = listOf(event("repeat", movie, null, DatePrecision.UNKNOWN, repeat = true)),
            seasons = mapOf(series.summary.key to listOf(DiarySeason(0, 4, 4), DiarySeason(1, 8, 6)))
        ))
        assertEquals(1, result.movies)
        assertEquals(1, result.completedSeries)
        assertEquals(6, result.episodes)
        assertEquals(1, result.rewatches)
        assertEquals(1, result.statusCounts[WatchStatus.PLANNED])
    }

    @Test fun averagesOnlyRatedEntriesAndRoundsLikeOriginal() {
        val ratings = listOf(1, 2, 2, 4, 5, 7, 8, 9)
        val entries = ratings.mapIndexed { index, rating -> entry(title("rated-$index"), rating = rating) }
        val result = statsContent(snapshot(entries + entry(planned)))
        assertEquals(8, result.ratedCount)
        assertEquals(4.8, result.averageRating ?: 0.0, 0.0)
        assertEquals(listOf(9, 8, 7, 5, 4), result.topRated.map { it.entry.rating })
        assertTrue(statsContent(snapshot()).emptyCollection)
        assertNull(statsContent(snapshot(listOf(entry(planned)))).averageRating)
    }

    @Test fun annualCountsAcceptDayMonthAndYearButExcludeUnknownAndRepeats() {
        val dates = listOf(
            event("year", series, "2025", DatePrecision.YEAR),
            event("day", movie, "2026-01-03"),
            event("month", series, "2026-02", DatePrecision.MONTH),
            event("unknown", movie, null, DatePrecision.UNKNOWN),
            event("repeat", series, "2026-12-03", repeat = true)
        )
        assertEquals(
            listOf(YearStats(2026, 1, 1), YearStats(2025, 0, 1)),
            statsContent(snapshot(history = dates)).years
        )
    }

    // Длительность просмотра и недостающие метаданные
    @Test fun timeCountsRepeatsAndAddsOnlyNewPartialSeriesProgress() {
        val fallback = title("no-event", runtime = 50)
        val events = listOf(
            event("movie", movie, null, DatePrecision.UNKNOWN),
            event("movie-repeat", movie, null, DatePrecision.UNKNOWN, repeat = true),
            event("series", series, null, DatePrecision.UNKNOWN),
            event("series-repeat", series, null, DatePrecision.UNKNOWN, repeat = true)
        )
        val entries = listOf(entry(movie, WatchStatus.COMPLETED), entry(fallback, WatchStatus.COMPLETED),
            entry(series, WatchStatus.REWATCHING), entry(planned))
        val progress = mapOf(series.summary.key to listOf(DiarySeason(0, 3, 3), DiarySeason(1, 8, 2)))
        val result = statsContent(snapshot(entries, events, progress))
        assertEquals(WatchTime(250, 540, false), result.time)
        assertEquals(790L, result.time.total)
        val notReset = mapOf(series.summary.key to listOf(DiarySeason(1, 8, 8)))
        assertEquals(480L, statsContent(snapshot(entries, events, notReset)).time.series)
    }

    @Test fun unknownDurationLeavesKnownSubtotalAndMarksItIncomplete() {
        val missing = title("unknown", type = MediaType.TV, episodes = 3)
        val entries = listOf(entry(movie, WatchStatus.COMPLETED), entry(missing, WatchStatus.WATCHING))
        val progress = mapOf(missing.summary.key to listOf(DiarySeason(1, 3, 2)))
        val result = statsContent(snapshot(entries, seasons = progress))
        assertEquals(WatchTime(100, null, true), result.time)
        assertEquals(100L, result.time.total)
        val unknownMovie = title("without-runtime")
        assertEquals(
            WatchTime(null, null, true),
            statsContent(snapshot(listOf(entry(unknownMovie, WatchStatus.COMPLETED)))).time
        )
    }
}
