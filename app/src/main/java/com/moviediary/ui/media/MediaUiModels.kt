package com.moviediary.ui.media

import com.moviediary.R
import kotlinx.serialization.Serializable

@Serializable
enum class MediaType(val routeValue: String, val label: Int) {
    MOVIE("movie", R.string.media_movie),
    TV("tv", R.string.media_tv)
}

// Стабильный идентификатор Repository, одинаковый в каталоге, коллекции и истории.
data class MediaKey(val id: String, val type: MediaType)

data class MediaSummary(
    val key: MediaKey,
    val title: String,
    val year: Int? = null,
    val posterUrl: String? = null,
    val tmdbRating: Double? = null
)

/** Отделяет пустой успешный результат от загрузки, ошибки и недоступного источника. */
sealed interface LoadState<out T> {
    data object Unavailable : LoadState<Nothing>
    data object Loading : LoadState<Nothing>
    data object Error : LoadState<Nothing>
    data class Ready<T>(val value: T) : LoadState<T>
}
