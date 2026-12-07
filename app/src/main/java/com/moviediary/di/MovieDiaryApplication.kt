package com.moviediary.di

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.moviediary.BuildConfig
import com.moviediary.R
import com.moviediary.data.local.DiaryDatabase
import com.moviediary.data.remote.TmdbApi
import com.moviediary.data.remote.TmdbRemote
import com.moviediary.data.repository.RoomDiaryRepository
import com.moviediary.ui.diary.DiaryRepository
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class MovieDiaryApplication : Application() {
    val container by lazy { AppContainer(this) }
}

private val tmdbJson = Json { ignoreUnknownKeys = true }

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(
        context.applicationContext, DiaryDatabase::class.java, "movie-diary.db"
    ).build()

    private val token = BuildConfig.TMDB_READ_ACCESS_TOKEN
    private val tokenValid = token.isNotBlank() && token.all { it in '!'..'~' }
    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $token")
                .build()
            chain.proceed(request)
        }
        .build()

    private val api = Retrofit.Builder()
        .baseUrl("https://api.themoviedb.org/3/")
        .client(client)
        .addConverterFactory(tmdbJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TmdbApi::class.java)

    val repository: DiaryRepository = RoomDiaryRepository(
        database, TmdbRemote(api, tokenValid), context.getString(R.string.data_expired_title)
    )
}
