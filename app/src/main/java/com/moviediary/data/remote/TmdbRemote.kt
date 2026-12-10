package com.moviediary.data.remote

import com.moviediary.data.model.CachedGenre
import com.moviediary.data.model.CachedSeason
import com.moviediary.data.model.Episode
import com.moviediary.data.model.MediaRemote
import com.moviediary.data.model.RemoteMedia
import com.moviediary.ui.diary.SeriesStatus
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaLoadException
import com.moviediary.ui.media.MediaSummary
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException

/** Выполняет запросы TMDB и отдаёт репозиторию проверенные модели приложения. */
internal class TmdbRemote(private val api: TmdbApi, private val configured: Boolean) : MediaRemote {
    private val genresLock = Mutex()
    private var genreCache: Map<MediaType, Map<Int, String>>? = null

    // Каталог и поиск
    // Пустой запрос объединяет популярные фильмы и сериалы, а поисковая выдача пропускает другие типы.
    override suspend fun catalog(query: String): List<RemoteMedia> = request {
        coroutineScope {
            val genreNames = async { loadGenres() }
            val results = if (query.isBlank()) {
                val movies = async { api.movies().results.map { it to MediaType.MOVIE } }
                val shows = async { api.shows().results.map { it to MediaType.TV } }
                (movies.await() + shows.await()).sortedByDescending { (dto, _) -> dto.popularity }
            } else {
                api.search(query).results.mapNotNull { dto ->
                    val type = MediaType.entries.firstOrNull { it.routeValue == dto.mediaType }
                    type?.let { dto to it }
                }
            }
            val genres = genreNames.await()
            results.mapNotNull { (dto, type) -> dto.toMedia(type, genres[type].orEmpty()) }
                .distinctBy { it.summary.key }
        }
    }

    // Подробности и эпизоды
    // Карточку запрашиваем по числовому ID TMDB и сверяем ID ответа перед сохранением.
    override suspend fun details(key: MediaKey, tmdbId: Long): RemoteMedia = request {
        val dto = when (key.type) {
            MediaType.MOVIE -> api.movie(tmdbId)
            MediaType.TV -> api.show(tmdbId)
        }
        val media = dto.toMedia(key.type)?.takeIf { it.tmdbId == tmdbId }
            ?: throw MediaLoadException(MediaFailure.RESPONSE)
        media.copy(summary = media.summary.copy(key = key))
    }

    override suspend fun episodes(tmdbId: Long, season: Int): List<Episode> = request {
        api.season(tmdbId, season).episodes.orEmpty().mapNotNull { dto ->
            val number = dto.number?.takeIf { it > 0 } ?: return@mapNotNull null
            Episode(number, dto.name.nonBlank(), dto.runtime?.takeIf { it > 0 })
        }.distinctBy { it.number }.sortedBy { it.number }
    }

    // Справочник жанров
    // Имена загружаются параллельно для обоих типов и держатся в памяти до конца жизни источника.
    private suspend fun loadGenres() = genresLock.withLock {
        genreCache ?: coroutineScope {
            val movies = async { api.genres(MediaType.MOVIE.routeValue).genres.names() }
            val shows = async { api.genres(MediaType.TV.routeValue).genres.names() }
            mapOf(MediaType.MOVIE to movies.await(), MediaType.TV to shows.await())
                .also { genreCache = it }
        }
    }

    // Преобразование ошибок
    // HTTP-статусы, ошибки сети и разбора ответа переводим в причины, понятные интерфейсу.
    private suspend fun <T> request(block: suspend () -> T): T {
        if (!configured) throw MediaLoadException(MediaFailure.TOKEN_MISSING)
        return try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: HttpException) {
            val failure = when (error.code()) {
                401, 403 -> MediaFailure.AUTH
                404 -> MediaFailure.NOT_FOUND
                429 -> MediaFailure.RATE_LIMIT
                in 500..599 -> MediaFailure.SERVER
                else -> MediaFailure.RESPONSE
            }
            throw MediaLoadException(failure, error)
        } catch (error: SerializationException) {
            throw MediaLoadException(MediaFailure.RESPONSE, error)
        } catch (error: IOException) {
            throw MediaLoadException(MediaFailure.OFFLINE, error)
        } catch (error: IllegalArgumentException) {
            throw MediaLoadException(MediaFailure.RESPONSE, error)
        }
    }
}

// Преобразование DTO
// Тип в составе ключа разделяет фильм и сериал даже при одинаковом числовом ID.
internal fun tmdbKey(type: MediaType, id: Long): MediaKey =
    MediaKey("tmdb-${type.routeValue}-$id", type)

internal fun MediaDto.toMedia(type: MediaType, genreNames: Map<Int, String> = emptyMap()): RemoteMedia? {
    val tmdbId = id?.takeIf { it > 0 } ?: return null
    val movie = type == MediaType.MOVIE
    val original = (if (movie) originalTitle else originalName).nonBlank()
    val displayTitle = (if (movie) title else name).nonBlank() ?: original ?: return null
    val date = if (movie) releaseDate else firstAirDate
    val summary = MediaSummary(
        key = tmdbKey(type, tmdbId),
        title = displayTitle,
        year = date?.take(4)?.takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it > 0 },
        posterUrl = poster?.takeIf { it.startsWith("/") && it.length > 1 }
            ?.let { "https://image.tmdb.org/t/p/w342$it" },
        tmdbRating = voteAverage?.takeIf { it in 0.0..10.0 && (voteCount ?: 0) > 0 }
    )
    // При известных размерах обычных сезонов считаем их серии без спецвыпусков.
    val seasonRows = seasons.orEmpty().mapNotNull { season ->
        val number = season.number?.takeIf { it >= 0 } ?: return@mapNotNull null
        CachedSeason(number, season.episodeCount?.takeIf { it >= 0 })
    }.distinctBy { it.number }.sortedBy { it.number }
    val regularSeasons = seasonRows.filter { it.number > 0 }
    val count = numberOfSeasons?.takeIf { it >= 0 } ?: regularSeasons.size.takeIf { it > 0 }
    val episodes = if (regularSeasons.isNotEmpty() && regularSeasons.size == count &&
        regularSeasons.all { it.episodeCount != null }
    ) regularSeasons.sumOf { requireNotNull(it.episodeCount) }
    else numberOfEpisodes?.takeIf { it >= 0 }
    val namedGenres = genres?.names() ?: genreIds.orEmpty().mapNotNull { id ->
        genreNames[id]?.let { id to it }
    }.toMap()
    return RemoteMedia(
        summary, tmdbId, original, overview.nonBlank(),
        namedGenres.map { (id, label) -> CachedGenre("tmdb-genre-$id", label) },
        runtimeMinutes = runtime?.takeIf { movie && it > 0 },
        averageEpisodeMinutes = episodeRuntimes.orEmpty().filter { !movie && it > 0 }
            .takeIf { it.isNotEmpty() }?.average()?.let { kotlin.math.round(it).toInt() },
        seasonCount = count.takeUnless { movie },
        episodeCount = episodes.takeUnless { movie },
        seriesStatus = when (status) {
            "Ended" -> SeriesStatus.ENDED
            "Canceled", "Cancelled" -> SeriesStatus.CANCELLED
            "Returning Series", "In Production", "Planned", "Pilot" -> SeriesStatus.ONGOING
            else -> SeriesStatus.UNKNOWN
        },
        seasons = seasonRows
    )
}

private fun List<GenreDto>.names(): Map<Int, String> = mapNotNull { genre ->
    val id = genre.id ?: return@mapNotNull null
    genre.name.nonBlank()?.let { id to it }
}.toMap()

private fun String?.nonBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
