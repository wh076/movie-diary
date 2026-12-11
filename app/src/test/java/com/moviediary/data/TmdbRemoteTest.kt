package com.moviediary.data

import com.moviediary.data.remote.TmdbApi
import com.moviediary.data.remote.TmdbRemote
import com.moviediary.data.remote.tmdbKey
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.MediaLoadException
import com.moviediary.ui.media.MediaType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

/** Проверяет запросы Retrofit и ошибки на подставных HTTP-ответах. */
class TmdbRemoteTest {
    // Параметры поиска и фильтрация типов
    @Test fun usesLocalizedSearchAndExcludesPeopleAndUnknownTypes() = runBlocking {
        val requests = ConcurrentLinkedQueue<Request>()
        val remote = remote { request ->
            requests.add(request)
            val body = when (request.url.encodedPath) {
                "/3/search/multi" -> """{"results":[
                    {"id":1,"media_type":"movie","title":"Фильм","genre_ids":[18]},
                    {"id":1,"media_type":"tv","name":"Сериал"},
                    {"id":1,"media_type":"person","name":"Человек"},
                    {"id":2,"media_type":"collection","title":"Подборка"}
                ]}"""
                else -> """{"genres":[{"id":18,"name":"Драма"}]}"""
            }
            reply(request, 200, body)
        }
        val results = remote.catalog("Точный запрос")
        assertEquals(listOf(tmdbKey(MediaType.MOVIE, 1), tmdbKey(MediaType.TV, 1)), results.map { it.summary.key })
        assertEquals("Драма", results.first().genres.single().name)
        assertEquals(3, requests.size)
        assertTrue(requests.all { it.url.queryParameter("language") == "ru-RU" })
        val search = requests.single { it.url.encodedPath == "/3/search/multi" }
        assertEquals("Точный запрос", search.url.queryParameter("query"))
        assertEquals("false", search.url.queryParameter("include_adult"))
    }

    // Преобразование ошибок ответа и конфигурации
    @Test fun mapsHttpErrorsAndInvalidResponses() = runBlocking {
        val key = tmdbKey(MediaType.MOVIE, 1)
        val cases = mapOf(
            401 to MediaFailure.AUTH, 403 to MediaFailure.AUTH, 404 to MediaFailure.NOT_FOUND,
            429 to MediaFailure.RATE_LIMIT, 503 to MediaFailure.SERVER, 200 to MediaFailure.RESPONSE
        )
        for ((code, expected) in cases) {
            val remote = remote { request -> reply(request, code, """{"id":"invalid"}""") }
            assertEquals(expected, failure { remote.details(key, 1) })
        }
        val offline = remote { throw IOException("Connection failed") }
        assertEquals(MediaFailure.OFFLINE, failure { offline.details(key, 1) })
    }

    @Test fun missingTokenSkipsTheRequest() = runBlocking {
        val remote = remote(configured = false) { error("Unexpected HTTP request") }
        assertEquals(MediaFailure.TOKEN_MISSING, failure { remote.catalog("") })
    }

    // Управляемые ответы HTTP
    // Перехватчик возвращает ответ теста для сформированного Retrofit запроса.
    private fun remote(configured: Boolean = true, response: (Request) -> Response): TmdbRemote {
        val client = OkHttpClient.Builder().addInterceptor { response(it.request()) }.build()
        val api = Retrofit.Builder()
            .client(client)
            .baseUrl("https://example.com/3/")
            .addConverterFactory(responseJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TmdbApi::class.java)
        return TmdbRemote(api, configured)
    }

    private fun reply(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test response")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    private suspend fun failure(block: suspend () -> Unit): MediaFailure? = try {
        block()
        null
    } catch (error: MediaLoadException) {
        error.failure
    }

    private companion object {
        val responseJson = Json { ignoreUnknownKeys = true }
    }
}
