package com.moviediary.ui.media

import com.moviediary.R

/** Причины ошибок слоя данных, связанные с текстами для пользователя. */
enum class MediaFailure(val label: Int) {
    TOKEN_MISSING(R.string.data_token_missing),
    AUTH(R.string.data_auth),
    OFFLINE(R.string.data_offline),
    NOT_FOUND(R.string.data_not_found),
    RATE_LIMIT(R.string.data_rate_limit),
    SERVER(R.string.data_server),
    RESPONSE(R.string.data_response),
    STORAGE(R.string.data_storage),
    OPERATION(R.string.data_operation)
}

class MediaLoadException(val failure: MediaFailure, cause: Throwable? = null) : Exception(cause)

internal fun Exception.mediaFailure(): MediaFailure =
    (this as? MediaLoadException)?.failure ?: MediaFailure.OPERATION
