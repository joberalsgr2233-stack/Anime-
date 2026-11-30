package com.animoon.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

interface HasTitles {
    val titleAr: String?
    val titleEn: String?
    val titleJp: String?
}

@Serializable
data class AnimeCard(
    val id: Int,
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    override val titleJp: String? = null,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val year: Int? = null,
    val status: String = "ongoing",
    val totalEpisodes: Int? = null,
    val rating: Double = 0.0,
    val views: Long = 0,
) : HasTitles

@Serializable
data class LatestEpisode(
    val episodeId: Int,
    val number: Int,
    val seasonNumber: Int = 1,
    val thumbnailUrl: String? = null,
    val id: Int, // anime id
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    override val titleJp: String? = null,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val status: String = "ongoing",
    val rating: Double = 0.0,
) : HasTitles

@Serializable
data class HomeResponse(
    val featured: List<AnimeCard> = emptyList(),
    val latestEpisodes: List<LatestEpisode> = emptyList(),
    val trending: List<AnimeCard> = emptyList(),
    val seasonal: List<AnimeCard> = emptyList(),
    val topRated: List<AnimeCard> = emptyList(),
    val ongoing: List<AnimeCard> = emptyList(),
    val completed: List<AnimeCard> = emptyList(),
    val recommended: List<AnimeCard> = emptyList(),
)

@Serializable
data class Genre(val id: Int, val slug: String, val nameAr: String, val nameEn: String)

@Serializable
data class GenreRef(val slug: String, val nameAr: String, val nameEn: String)

@Serializable
data class SearchResponse(val page: Int = 1, val items: List<AnimeCard> = emptyList())

@Serializable
data class CharacterItem(val name: String, val role: String? = null, val imageUrl: String? = null)

@Serializable
data class EpisodeItem(
    val id: Int,
    val seasonNumber: Int = 1,
    val number: Int,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val durationSec: Int? = null,
)

@Serializable
data class AnimeDetail(
    val id: Int,
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    override val titleJp: String? = null,
    val synopsisAr: String? = null,
    val synopsisEn: String? = null,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val year: Int? = null,
    val season: String? = null,
    val status: String = "ongoing",
    val totalEpisodes: Int? = null,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val views: Long = 0,
    val genres: List<GenreRef> = emptyList(),
    val characters: List<CharacterItem> = emptyList(),
    val episodes: List<EpisodeItem> = emptyList(),
    val user: UserState? = null,
) : HasTitles

@Serializable
data class SourceItem(
    val id: Int,
    val quality: String,
    val url: String,
    val kind: String = "hls",
    val downloadable: Boolean = false,
)

@Serializable
data class SubtitleItem(val lang: String, val label: String? = null, val url: String)

@Serializable
data class PlayEpisode(
    val id: Int,
    val animeId: Int = 0,
    val seasonNumber: Int = 1,
    val number: Int,
    val title: String? = null,
    @SerialName("title_ar") val animeTitleAr: String? = null,
    @SerialName("title_en") val animeTitleEn: String? = null,
    val durationSec: Int? = null,
)

@Serializable
data class PlayResponse(
    val episode: PlayEpisode,
    val sources: List<SourceItem> = emptyList(),
    val subtitles: List<SubtitleItem> = emptyList(),
    val nextEpisodeId: Int? = null,
    val resumeSec: Int = 0,
)

@Serializable
data class UserState(val favorite: Boolean = false, val watchlist: Boolean = false, val score: Int? = null)

@Serializable data class UserInfo(val id: Int, val email: String, val username: String, val role: String = "user")
@Serializable data class AuthResponse(val token: String, val user: UserInfo)
@Serializable data class LoginBody(val email: String, val password: String)
@Serializable data class RegisterBody(val email: String, val username: String, val password: String)
@Serializable data class ScoreBody(val score: Int)
@Serializable data class CommentBody(val animeId: Int, val body: String)
@Serializable data class ReportBody(val commentId: Int, val reason: String)

@Serializable
data class CommentItem(val id: Int, val body: String, val createdAt: String = "", val username: String = "")

@Serializable
data class ProgressItem(val episodeId: Int, val positionSec: Int, val durationSec: Int, val updatedAt: String)

@Serializable
data class StatsResponse(
    val episodesCompleted: Int = 0,
    val hoursWatched: Double = 0.0,
    val animeStarted: Int = 0,
    val favorites: Int = 0,
)

@Serializable
data class HistoryItem(
    val episodeId: Int,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val completed: Boolean = false,
    val updatedAt: String = "",
    val number: Int = 0,
    val seasonNumber: Int = 1,
    val thumbnailUrl: String? = null,
    val id: Int, // anime id
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    override val titleJp: String? = null,
    val posterUrl: String? = null,
) : HasTitles

@Serializable
data class CalendarAnime(
    val id: Int,
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    override val titleJp: String? = null,
    val posterUrl: String? = null,
    val status: String = "ongoing",
    val rating: Double = 0.0,
    val airingTime: String? = null,
) : HasTitles

@Serializable
data class CalendarDay(val weekday: Int, val items: List<CalendarAnime> = emptyList())

@Serializable
data class NewsItem(
    val id: Int,
    val title: String,
    val body: String? = null,
    val imageUrl: String? = null,
    val sourceUrl: String? = null,
    val publishedAt: String = "",
)

@Serializable
data class NotificationItem(
    val id: Int,
    val title: String,
    val body: String,
    val animeId: Int? = null,
    val createdAt: String = "",
)

@Serializable
data class FriendItem(val username: String, val status: String = "pending", val incoming: Boolean = false)

@Serializable
data class FriendActivity(
    val username: String,
    val animeId: Int,
    override val titleAr: String? = null,
    override val titleEn: String? = null,
    val posterUrl: String? = null,
    val number: Int = 0,
) : HasTitles {
    override val titleJp: String? get() = null
}
