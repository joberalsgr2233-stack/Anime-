package com.animoon.app.data

import com.animoon.app.BuildConfig
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface AnimoonApi {
    @GET("home") suspend fun home(): HomeResponse
    @GET("genres") suspend fun genres(): List<Genre>

    @GET("anime")
    suspend fun search(
        @Query("q") q: String?,
        @Query("genre") genre: String?,
        @Query("year") year: Int?,
        @Query("status") status: String?,
        @Query("min_rating") minRating: Double?,
        @Query("sort") sort: String,
        @Query("page") page: Int,
    ): SearchResponse

    @GET("anime/{id}") suspend fun detail(@Path("id") id: Int): AnimeDetail
    @GET("episodes/{id}/play") suspend fun play(@Path("id") id: Int): PlayResponse

    @POST("auth/login") suspend fun login(@Body b: LoginBody): AuthResponse
    @POST("auth/register") suspend fun register(@Body b: RegisterBody): AuthResponse

    @GET("me/favorites") suspend fun favorites(): List<AnimeCard>
    @PUT("me/favorites/{id}") suspend fun addFavorite(@Path("id") id: Int)
    @DELETE("me/favorites/{id}") suspend fun removeFavorite(@Path("id") id: Int)
    @GET("me/watchlist") suspend fun watchlist(): List<AnimeCard>
    @PUT("me/watchlist/{id}") suspend fun addWatchlist(@Path("id") id: Int)
    @DELETE("me/watchlist/{id}") suspend fun removeWatchlist(@Path("id") id: Int)

    @PUT("me/progress") suspend fun syncProgress(@Body items: List<ProgressItem>)
    @GET("me/history") suspend fun history(): List<HistoryItem>
    @GET("me/continue") suspend fun continueWatching(): List<HistoryItem>
    @GET("me/stats") suspend fun stats(): StatsResponse

    @PUT("me/rating/{id}") suspend fun rate(@Path("id") id: Int, @Body b: ScoreBody)
    @GET("anime/{id}/comments") suspend fun comments(@Path("id") id: Int): List<CommentItem>
    @POST("me/comments") suspend fun postComment(@Body b: CommentBody)
    @POST("me/reports") suspend fun report(@Body b: ReportBody)

    @GET("calendar") suspend fun calendar(): List<CalendarDay>
    @GET("news") suspend fun news(): List<NewsItem>
    @GET("me/notifications") suspend fun notifications(@Query("since_id") sinceId: Int): List<NotificationItem>

    @GET("me/friends") suspend fun friends(): List<FriendItem>
    @GET("me/friends/activity") suspend fun friendsActivity(): List<FriendActivity>
    @POST("me/friends/{u}") suspend fun addFriend(@Path("u") username: String)
    @POST("me/friends/{u}/accept") suspend fun acceptFriend(@Path("u") username: String)
}

@OptIn(ExperimentalSerializationApi::class)
object Net {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private val authInterceptor = Interceptor { chain ->
        val token = Session.token.value
        val req = if (token != null) chain.request().newBuilder().header("Authorization", "Bearer $token").build() else chain.request()
        val res = chain.proceed(req)
        if (res.code == 401 && token != null) Session.logout() // expired or revoked
        res
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val api: AnimoonApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AnimoonApi::class.java)
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Error(val message: String) : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
}
