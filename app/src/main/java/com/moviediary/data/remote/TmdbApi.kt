package com.moviediary.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** Retrofit подставляет @Path в адрес, @Query в параметры и читает тело ответа в DTO. */
internal interface TmdbApi {
    @GET("discover/movie")
    suspend fun movies(@Query("language") language: String = RUSSIAN): MediaPageDto

    @GET("discover/tv")
    suspend fun shows(@Query("language") language: String = RUSSIAN): MediaPageDto

    @GET("search/multi")
    suspend fun search(
        @Query("query") query: String,
        @Query("language") language: String = RUSSIAN,
        @Query("include_adult") includeAdult: Boolean = false
    ): MediaPageDto

    // Карточки и эпизоды
    // Тип произведения определяет путь запроса, а числовые аргументы подставляются в него.
    @GET("movie/{id}")
    suspend fun movie(@Path("id") id: Long, @Query("language") language: String = RUSSIAN): MediaDto

    @GET("tv/{id}")
    suspend fun show(@Path("id") id: Long, @Query("language") language: String = RUSSIAN): MediaDto

    @GET("tv/{id}/season/{season}")
    suspend fun season(
        @Path("id") id: Long,
        @Path("season") season: Int,
        @Query("language") language: String = RUSSIAN
    ): SeasonDetailsDto

    @GET("genre/{type}/list")
    suspend fun genres(
        @Path("type") type: String,
        @Query("language") language: String = RUSSIAN
    ): GenresDto
}

// Локализация ответа и модели JSON
// SerialName связывает имена полей TMDB с именами свойств Kotlin, а nullable-поля допускают пропуски.
private const val RUSSIAN = "ru-RU"

@Serializable
internal data class MediaPageDto(val results: List<MediaDto>)

@Serializable
internal data class GenresDto(val genres: List<GenreDto>)

@Serializable
internal data class GenreDto(val id: Int? = null, val name: String? = null)

@Serializable
internal data class MediaDto(
    val id: Long? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val poster: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val popularity: Double? = null,
    @SerialName("genre_ids") val genreIds: List<Int>? = null,
    val genres: List<GenreDto>? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRuntimes: List<Int>? = null,
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    val status: String? = null,
    val seasons: List<SeasonDto>? = null
)

@Serializable
internal data class SeasonDto(
    @SerialName("season_number") val number: Int? = null,
    @SerialName("episode_count") val episodeCount: Int? = null
)

@Serializable
internal data class SeasonDetailsDto(val episodes: List<EpisodeDto>? = null)

@Serializable
internal data class EpisodeDto(
    @SerialName("episode_number") val number: Int? = null,
    val name: String? = null,
    val runtime: Int? = null
)
