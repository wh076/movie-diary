package com.moviediary.data

import com.moviediary.data.remote.MediaDto
import com.moviediary.data.remote.SeasonDto
import com.moviediary.data.remote.tmdbKey
import com.moviediary.data.remote.toMedia
import com.moviediary.ui.diary.DatePrecision
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.diary.WatchConfirmation
import com.moviediary.ui.diary.isValidDate
import com.moviediary.ui.media.MediaType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверяет преобразования сетевых данных и правила формата даты просмотра. */
class TmdbMappingTest {
    // Локализация, ключи и данные сезонов
    @Test fun mapsLocalizedMovieAndPreservesUnknownFields() {
        val dto = Json { ignoreUnknownKeys = true }.decodeFromString<MediaDto>(
            """{"id":11,"title":" ","original_title":"Arrival","release_date":null,
                "overview":"","poster_path":"/a.jpg","vote_average":0,"vote_count":0,
                "runtime":0,"genre_ids":[18],"unused":true}"""
        )
        val movie = requireNotNull(dto.toMedia(MediaType.MOVIE, mapOf(18 to "Драма")))
        assertEquals("Arrival", movie.summary.title)
        assertEquals("Arrival", movie.originalTitle)
        assertEquals("https://image.tmdb.org/t/p/w342/a.jpg", movie.summary.posterUrl)
        assertEquals("Драма", movie.genres.single().name)
        assertNull(movie.summary.year)
        assertNull(movie.summary.tmdbRating)
        assertNull(movie.runtimeMinutes)
        assertNull(movie.overview)
    }

    @Test fun movieAndSeriesWithSameTmdbIdHaveDistinctKeys() {
        val movie = tmdbKey(MediaType.MOVIE, 42)
        val series = tmdbKey(MediaType.TV, 42)
        assertNotEquals(movie.id, series.id)
        assertEquals(movie, MediaDto(id = 42, title = "Movie").toMedia(MediaType.MOVIE)?.summary?.key)
        assertEquals(series, MediaDto(id = 42, name = "Show").toMedia(MediaType.TV)?.summary?.key)
    }

    @Test fun sumsRegularSeasonsAndKeepsSpecialsAsSeparateMetadata() {
        val show = requireNotNull(MediaDto(
            id = 9, name = "Сериал", originalName = "Show", firstAirDate = "2021-01-01",
            voteAverage = 8.3, voteCount = 40, numberOfSeasons = 2, numberOfEpisodes = 42,
            status = "Canceled", seasons = listOf(SeasonDto(0, 20), SeasonDto(1, 10), SeasonDto(2, 12))
        ).toMedia(MediaType.TV))
        assertEquals("Сериал", show.summary.title)
        assertEquals(2021, show.summary.year)
        assertEquals(8.3, show.summary.tmdbRating)
        assertEquals(22, show.episodeCount)
        assertEquals(listOf(0, 1, 2), show.seasons.map { it.number })
        assertEquals(SeriesStatus.CANCELLED, show.seriesStatus)
    }

    // Отбрасывание некорректных входных данных
    @Test fun rejectsInvalidIdsOrMissingLocalizedAndOriginalNames() {
        assertNull(MediaDto(id = -1, title = "Film").toMedia(MediaType.MOVIE))
        assertNull(MediaDto(id = 1, name = " ").toMedia(MediaType.TV))
    }

    @Test fun validatesCalendarDatesAndPrecision() {
        fun valid(date: String?, precision: DatePrecision) =
            WatchConfirmation("id", date, precision, false).isValidDate()
        assertTrue(valid("2024-02-29", DatePrecision.DAY))
        assertFalse(valid("2025-02-29", DatePrecision.DAY))
        assertFalse(valid("2025-00", DatePrecision.MONTH))
        assertTrue(valid("2025", DatePrecision.YEAR))
        assertFalse(valid("2025", DatePrecision.MONTH))
        assertTrue(valid(null, DatePrecision.UNKNOWN))
        assertFalse(valid("2025", DatePrecision.UNKNOWN))
    }
}
