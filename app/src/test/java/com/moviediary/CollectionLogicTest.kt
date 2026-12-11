package com.moviediary

import com.moviediary.ui.collection.CollectionFilters
import com.moviediary.ui.collection.CollectionSort
import com.moviediary.ui.collection.collectionContent
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.diary.DiaryGenre
import com.moviediary.ui.media.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

/** Проверяет локальную фильтрацию, порядок строк и причины пустой выдачи. */
class CollectionLogicTest {
    private val drama = DiaryGenre("drama", "Драма")
    private val comedy = DiaryGenre("comedy", "Комедия")
    private val first = entry(title("movie", "Бумажный дом", year = 2020, genre = drama), WatchStatus.COMPLETED, 9)
    private val second = entry(title("tv", "Дом у озера", MediaType.TV, 2020, comedy), WatchStatus.WATCHING, 7)
    private val third = entry(title("manual", "Апрель", year = 2022, genre = drama))
    private val data = snapshot(listOf(second, first, third))

    private fun names(filters: CollectionFilters) =
        collectionContent(data, filters).rows.map { it.entry.title.summary.title }

    // Условия поиска и фильтрации
    @Test fun searchMatchesSubstringAndIgnoresCaseAndSpaces() {
        assertEquals(listOf("Бумажный дом", "Дом у озера"), names(CollectionFilters(query = "  дОМ ")))
        assertEquals(listOf("Дом у озера"), names(CollectionFilters(query = "озера")))
    }

    @Test fun filtersAllSixStatusesWithExactWireValues() {
        val byValue = mapOf(
            "watching" to WatchStatus.WATCHING,
            "rewatching" to WatchStatus.REWATCHING,
            "completed" to WatchStatus.COMPLETED,
            "planned" to WatchStatus.PLANNED,
            "dropped" to WatchStatus.DROPPED,
            "not_started" to WatchStatus.NOT_STARTED
        )
        assertEquals(byValue, WatchStatus.entries.associateBy { it.value })
        val all = snapshot(WatchStatus.entries.map { entry(title(it.value), it) })
        for (status in byValue.values) {
            val rows = collectionContent(all, CollectionFilters(status = status)).rows
            assertEquals(listOf(status), rows.map { it.entry.status })
        }
    }

    @Test fun typeYearAndGenreCanFilterSeparately() {
        assertEquals(listOf("Дом у озера"), names(CollectionFilters(type = MediaType.TV)))
        assertEquals(listOf("Апрель"), names(CollectionFilters(year = 2022)))
        assertEquals(listOf("Апрель", "Бумажный дом"), names(CollectionFilters(genreId = drama.id)))
    }

    // Сортировка, совместное применение условий и пустые состояния
    @Test fun titleSortUsesRussianOrderAndRatingSortPlacesUnratedLast() {
        assertEquals(listOf("Апрель", "Бумажный дом", "Дом у озера"), names(CollectionFilters()))
        assertEquals(
            listOf("Бумажный дом", "Дом у озера", "Апрель"),
            names(CollectionFilters(sort = CollectionSort.RATING))
        )
    }

    @Test fun filtersAndQueryAreCombined() {
        assertEquals(
            listOf("Дом у озера"),
            names(CollectionFilters(
                query = "дом", status = WatchStatus.WATCHING, type = MediaType.TV,
                year = 2020, genreId = comedy.id
            ))
        )
        assertEquals(emptyList<String>(), names(CollectionFilters(type = MediaType.TV, genreId = drama.id)))
    }

    @Test fun emptyStatesDistinguishCollectionSearchAndFilters() {
        assertEquals(R.string.collection_empty, collectionContent(snapshot(), CollectionFilters()).emptyMessage)
        assertEquals(R.string.catalog_no_results, collectionContent(data, CollectionFilters(query = "нет")).emptyMessage)
        assertEquals(R.string.collection_filtered_empty, collectionContent(data, CollectionFilters(year = 1990)).emptyMessage)
    }
}
