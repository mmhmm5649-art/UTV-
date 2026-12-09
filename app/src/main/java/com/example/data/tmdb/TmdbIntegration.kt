package com.example.data.tmdb

import com.example.BuildConfig
import com.example.R
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.Season
import com.example.domain.provider.ContentClassificationValidator
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.TitleMatchVerifier
import com.squareup.moshi.Json
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.Locale

/**
 * Authentication mode selected by [TmdbCredentials]:
 * - [V4_BEARER]: Preferred. Sends `Authorization: Bearer <TMDB_READ_ACCESS_TOKEN>` header.
 * - [V3_API_KEY]: Fallback. Appends `?api_key=<TMDB_API_KEY>` query parameter when v4 token is absent.
 * - [UNCONFIGURED]: Neither credential is configured (or placeholders are still present).
 */
enum class TmdbAuthMode(val statusLabel: String) {
    V4_BEARER("TMDB v4 Bearer Read Access Token Active"),
    V3_API_KEY("TMDB v3 API Key Active"),
    UNCONFIGURED("TMDB Credentials Not Configured (Add in AI Studio Secrets)"),
}

/**
 * Centralized, secure TMDB credential holder with automatic placeholder detection and log redaction.
 * Never logs or exposes raw secret values.
 */
data class TmdbCredentials(
    val readAccessTokenV4: String = resolveDefaultV4Token(),
    val apiKeyV3: String = resolveDefaultV3Key(),
) {
    val hasValidV4Token: Boolean
        get() = isRealSecret(readAccessTokenV4, PLACEHOLDER_V4_TOKEN)

    val hasValidV3ApiKey: Boolean
        get() = isRealSecret(apiKeyV3, PLACEHOLDER_V3_KEY)

    val authMode: TmdbAuthMode
        get() = when {
            hasValidV4Token -> TmdbAuthMode.V4_BEARER
            hasValidV3ApiKey -> TmdbAuthMode.V3_API_KEY
            else -> TmdbAuthMode.UNCONFIGURED
        }

    val isConfigured: Boolean
        get() = authMode != TmdbAuthMode.UNCONFIGURED

    /**
     * Redacts any occurrence of the v4 token or v3 API key from error messages, URLs, or diagnostics.
     */
    fun redact(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        var sanitized = raw
        if (readAccessTokenV4.isNotBlank() && readAccessTokenV4.length >= 6) {
            sanitized = sanitized.replace(readAccessTokenV4, "[REDACTED_TMDB_V4_TOKEN]", ignoreCase = true)
        }
        if (apiKeyV3.isNotBlank() && apiKeyV3.length >= 6) {
            sanitized = sanitized.replace(apiKeyV3, "[REDACTED_TMDB_V3_KEY]", ignoreCase = true)
        }
        sanitized = sanitized.replace(Regex("api_key=[^&\\s]+", RegexOption.IGNORE_CASE), "api_key=[REDACTED]")
        sanitized = sanitized.replace(Regex("Bearer\\s+[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
        return sanitized
    }

    companion object {
        const val PLACEHOLDER_V4_TOKEN = "YOUR_TMDB_V4_READ_ACCESS_TOKEN"
        const val PLACEHOLDER_V3_KEY = "YOUR_TMDB_V3_API_KEY"
        const val OFFICIAL_ATTRIBUTION = "This product uses the TMDB API but is not endorsed or certified by TMDB."

        fun resolveDefaultV4Token(): String {
            val fromBuildConfig = runCatching { BuildConfig.TMDB_READ_ACCESS_TOKEN }.getOrDefault("")
            if (isRealSecret(fromBuildConfig, PLACEHOLDER_V4_TOKEN)) return fromBuildConfig
            val fromProp = runCatching { System.getProperty("TMDB_READ_ACCESS_TOKEN") }.getOrNull().orEmpty()
            if (isRealSecret(fromProp, PLACEHOLDER_V4_TOKEN)) return fromProp
            val fromEnv = runCatching { System.getenv("TMDB_READ_ACCESS_TOKEN") }.getOrNull().orEmpty()
            if (isRealSecret(fromEnv, PLACEHOLDER_V4_TOKEN)) return fromEnv
            return fromBuildConfig
        }

        fun resolveDefaultV3Key(): String {
            val fromBuildConfig = runCatching { BuildConfig.TMDB_API_KEY }.getOrDefault("")
            if (isRealSecret(fromBuildConfig, PLACEHOLDER_V3_KEY)) return fromBuildConfig
            val fromProp = runCatching { System.getProperty("TMDB_API_KEY") }.getOrNull().orEmpty()
            if (isRealSecret(fromProp, PLACEHOLDER_V3_KEY)) return fromProp
            val fromEnv = runCatching { System.getenv("TMDB_API_KEY") }.getOrNull().orEmpty()
            if (isRealSecret(fromEnv, PLACEHOLDER_V3_KEY)) return fromEnv
            return fromBuildConfig
        }

        private fun isRealSecret(candidate: String?, placeholder: String): Boolean {
            val trimmed = candidate?.trim().orEmpty()
            if (trimmed.length < 8) return false
            if (trimmed.equals(placeholder, ignoreCase = true)) return false
            val upper = trimmed.uppercase(Locale.US)
            if (upper.startsWith("YOUR_") || upper.startsWith("MY_") || upper.startsWith("REPLACE_") || upper == "NULL") {
                return false
            }
            return true
        }
    }
}

/**
 * Redacted HTTP diagnostic snapshot recorded by [TmdbAuthInterceptor].
 */
data class TmdbHttpDiagnostic(
    val authModeAttempted: TmdbAuthMode,
    val authModeSucceeded: TmdbAuthMode,
    val usedV3FallbackOn401: Boolean,
    val httpStatusCode: Int,
    val redactedEndpoint: String,
)

/**
 * OkHttp Interceptor that injects EITHER the v4 Bearer token OR the v3 `api_key` query parameter.
 * Never sends both credentials in the same request.
 * If both v4 and v3 credentials are configured and the v4 Bearer token receives HTTP 401,
 * automatically fails over to the v3 `api_key` query parameter on retry.
 */
class TmdbAuthInterceptor(
    private val credentialsProvider: () -> TmdbCredentials = { TmdbCredentials() },
) : Interceptor {

    @Volatile
    var lastDiagnostic: TmdbHttpDiagnostic? = null
        private set

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val creds = credentialsProvider()
        val initialMode = creds.authMode

        val primaryRequest = when (initialMode) {
            TmdbAuthMode.V4_BEARER -> {
                val cleanUrl = original.url.newBuilder()
                    .removeAllQueryParameters("api_key")
                    .build()
                original.newBuilder()
                    .url(cleanUrl)
                    .header("Authorization", "Bearer ${creds.readAccessTokenV4.trim()}")
                    .header("Accept", "application/json")
                    .build()
            }

            TmdbAuthMode.V3_API_KEY -> {
                val urlWithKey = original.url.newBuilder()
                    .setQueryParameter("api_key", creds.apiKeyV3.trim())
                    .build()
                original.newBuilder()
                    .url(urlWithKey)
                    .removeHeader("Authorization")
                    .header("Accept", "application/json")
                    .build()
            }

            TmdbAuthMode.UNCONFIGURED -> {
                original.newBuilder()
                    .header("Accept", "application/json")
                    .build()
            }
        }

        val primaryResponse = chain.proceed(primaryRequest)
        if (initialMode == TmdbAuthMode.V4_BEARER && primaryResponse.code == 401 && creds.hasValidV3ApiKey) {
            primaryResponse.close()
            val fallbackUrl = original.url.newBuilder()
                .removeAllQueryParameters("api_key")
                .setQueryParameter("api_key", creds.apiKeyV3.trim())
                .build()
            val fallbackRequest = original.newBuilder()
                .url(fallbackUrl)
                .removeHeader("Authorization")
                .header("Accept", "application/json")
                .build()
            val fallbackResponse = chain.proceed(fallbackRequest)
            lastDiagnostic = TmdbHttpDiagnostic(
                authModeAttempted = TmdbAuthMode.V4_BEARER,
                authModeSucceeded = TmdbAuthMode.V3_API_KEY,
                usedV3FallbackOn401 = true,
                httpStatusCode = fallbackResponse.code,
                redactedEndpoint = creds.redact(fallbackRequest.url.toString()),
            )
            return fallbackResponse
        }

        lastDiagnostic = TmdbHttpDiagnostic(
            authModeAttempted = initialMode,
            authModeSucceeded = initialMode,
            usedV3FallbackOn401 = false,
            httpStatusCode = primaryResponse.code,
            redactedEndpoint = creds.redact(primaryRequest.url.toString()),
        )
        return primaryResponse
    }
}

/**
 * Official TMDB Image URL builder (`https://image.tmdb.org/t/p/`).
 */
object TmdbImageUrlBuilder {
    const val IMAGE_BASE_URL = "https://image.tmdb.org/t/p/"

    enum class PosterSize(val pathSegment: String) {
        W342("w342"),
        W500("w500"),
        W780("w780"),
        ORIGINAL("original"),
    }

    enum class BackdropSize(val pathSegment: String) {
        W780("w780"),
        W1280("w1280"),
        ORIGINAL("original"),
    }

    enum class StillSize(val pathSegment: String) {
        W300("w300"),
        W500("w500"),
        ORIGINAL("original"),
    }

    fun buildPosterUrl(posterPath: String?, size: PosterSize = PosterSize.W500): String? {
        val clean = normalizePath(posterPath) ?: return null
        return "$IMAGE_BASE_URL${size.pathSegment}/$clean"
    }

    fun buildBackdropUrl(backdropPath: String?, size: BackdropSize = BackdropSize.W1280): String? {
        val clean = normalizePath(backdropPath) ?: return null
        return "$IMAGE_BASE_URL${size.pathSegment}/$clean"
    }

    fun buildStillUrl(stillPath: String?, size: StillSize = StillSize.W300): String? {
        val clean = normalizePath(stillPath) ?: return null
        return "$IMAGE_BASE_URL${size.pathSegment}/$clean"
    }

    fun posterArtwork(posterPath: String?, fallbackBackdropPath: String? = null): ArtworkSource {
        val url = buildPosterUrl(posterPath, PosterSize.W500)
            ?: buildBackdropUrl(fallbackBackdropPath, BackdropSize.W780)
        return if (url != null) {
            ArtworkSource.RemoteUrl(url = url, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
        } else {
            ArtworkSource.LocalDrawable(R.drawable.img_hero_obsidian_horizon_1796727327870)
        }
    }

    fun backdropArtwork(backdropPath: String?, fallbackPosterPath: String? = null): ArtworkSource {
        val url = buildBackdropUrl(backdropPath, BackdropSize.W1280)
            ?: buildPosterUrl(fallbackPosterPath, PosterSize.W780)
        return if (url != null) {
            ArtworkSource.RemoteUrl(url = url, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
        } else {
            ArtworkSource.LocalDrawable(R.drawable.img_hero_obsidian_horizon_1796727327870)
        }
    }

    fun stillArtwork(stillPath: String?): ArtworkSource? {
        val url = buildStillUrl(stillPath, StillSize.W500) ?: return null
        return ArtworkSource.RemoteUrl(url = url, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
    }

    private fun normalizePath(rawPath: String?): String? {
        val trimmed = rawPath?.trim()?.removePrefix("/") ?: return null
        return trimmed.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}

// ============================================================================
// TMDB API DTOs (Moshi)
// ============================================================================

data class TmdbPagedResponse<T>(
    val page: Int = 1,
    val results: List<T> = emptyList(),
    @Json(name = "total_pages") val totalPages: Int = 1,
    @Json(name = "total_results") val totalResults: Int = 0,
)

data class TmdbMovieDto(
    val id: Int,
    val title: String? = null,
    @Json(name = "original_title") val originalTitle: String? = null,
    val overview: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "genre_ids") val genreIds: List<Int> = emptyList(),
    @Json(name = "vote_average") val voteAverage: Double? = null,
    @Json(name = "vote_count") val voteCount: Int? = null,
    val popularity: Double? = null,
    val adult: Boolean = false,
    val video: Boolean = false,
)

data class TmdbTvDto(
    val id: Int,
    val name: String? = null,
    @Json(name = "original_name") val originalName: String? = null,
    val overview: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "origin_country") val originCountry: List<String> = emptyList(),
    @Json(name = "genre_ids") val genreIds: List<Int> = emptyList(),
    @Json(name = "vote_average") val voteAverage: Double? = null,
    @Json(name = "vote_count") val voteCount: Int? = null,
    val popularity: Double? = null,
)

data class TmdbMultiSearchDto(
    val id: Int,
    @Json(name = "media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @Json(name = "original_title") val originalTitle: String? = null,
    @Json(name = "original_name") val originalName: String? = null,
    val overview: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "genre_ids") val genreIds: List<Int> = emptyList(),
    @Json(name = "vote_average") val voteAverage: Double? = null,
    val adult: Boolean = false,
)

data class TmdbGenreDto(
    val id: Int,
    val name: String,
)

data class TmdbGenreListResponse(
    val genres: List<TmdbGenreDto> = emptyList(),
)

data class TmdbCastMemberDto(
    val id: Int = 0,
    val name: String = "",
    val character: String? = null,
    val order: Int = 0,
)

data class TmdbCrewMemberDto(
    val id: Int = 0,
    val name: String = "",
    val job: String? = null,
    val department: String? = null,
)

data class TmdbCreditsDto(
    val cast: List<TmdbCastMemberDto> = emptyList(),
    val crew: List<TmdbCrewMemberDto> = emptyList(),
)

data class TmdbSpokenLanguageDto(
    @Json(name = "iso_639_1") val iso639_1: String? = null,
    @Json(name = "english_name") val englishName: String? = null,
    val name: String? = null,
)

data class TmdbReleaseDateEntryDto(
    val certification: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    val type: Int? = null,
)

data class TmdbReleaseDatesCountryDto(
    @Json(name = "iso_3166_1") val countryCode: String? = null,
    @Json(name = "release_dates") val releaseDates: List<TmdbReleaseDateEntryDto> = emptyList(),
)

data class TmdbReleaseDatesEnvelopeDto(
    val results: List<TmdbReleaseDatesCountryDto> = emptyList(),
)

data class TmdbMovieDetailDto(
    val id: Int,
    val title: String? = null,
    @Json(name = "original_title") val originalTitle: String? = null,
    val overview: String? = null,
    val runtime: Int? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "vote_average") val voteAverage: Double? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    @Json(name = "spoken_languages") val spokenLanguages: List<TmdbSpokenLanguageDto> = emptyList(),
    val credits: TmdbCreditsDto? = null,
    @Json(name = "release_dates") val releaseDates: TmdbReleaseDatesEnvelopeDto? = null,
    val status: String? = null,
    val tagline: String? = null,
)

data class TmdbCreatorDto(
    val id: Int = 0,
    val name: String = "",
)

data class TmdbSeasonSummaryDto(
    val id: Int = 0,
    @Json(name = "season_number") val seasonNumber: Int = 1,
    val name: String? = null,
    val overview: String? = null,
    @Json(name = "episode_count") val episodeCount: Int = 0,
    @Json(name = "air_date") val airDate: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
)

data class TmdbTvDetailDto(
    val id: Int,
    val name: String? = null,
    @Json(name = "original_name") val originalName: String? = null,
    val overview: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @Json(name = "vote_average") val voteAverage: Double? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    @Json(name = "created_by") val createdBy: List<TmdbCreatorDto> = emptyList(),
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
    val credits: TmdbCreditsDto? = null,
    @Json(name = "spoken_languages") val spokenLanguages: List<TmdbSpokenLanguageDto> = emptyList(),
    @Json(name = "number_of_seasons") val numberOfSeasons: Int = 0,
    @Json(name = "number_of_episodes") val numberOfEpisodes: Int = 0,
)

data class TmdbEpisodeDto(
    val id: Int,
    @Json(name = "episode_number") val episodeNumber: Int = 1,
    @Json(name = "season_number") val seasonNumber: Int = 1,
    val name: String? = null,
    val overview: String? = null,
    @Json(name = "still_path") val stillPath: String? = null,
    @Json(name = "air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @Json(name = "vote_average") val voteAverage: Double? = null,
)

data class TmdbSeasonDetailDto(
    val id: Int = 0,
    @Json(name = "season_number") val seasonNumber: Int = 1,
    val name: String? = null,
    val overview: String? = null,
    val episodes: List<TmdbEpisodeDto> = emptyList(),
)

// ============================================================================
// TMDB Retrofit Interface (https://api.themoviedb.org/3/)
// ============================================================================

interface TmdbApi {

    @GET("trending/movie/{time_window}")
    suspend fun getTrendingMovies(
        @Path("time_window") timeWindow: String = "week",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("movie/popular")
    suspend fun getPopularMovies(
        @Query("region") region: String = "IN",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("movie/now_playing")
    suspend fun getNowPlayingMovies(
        @Query("region") region: String = "IN",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("movie/upcoming")
    suspend fun getUpcomingMovies(
        @Query("region") region: String = "IN",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("movie/top_rated")
    suspend fun getTopRatedMovies(
        @Query("region") region: String = "IN",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("region") region: String = "IN",
        @Query("with_original_language") originalLanguage: String? = null,
        @Query("without_original_language") withoutOriginalLanguage: String? = null,
        @Query("with_genres") withGenres: String? = null,
        @Query("primary_release_year") primaryReleaseYear: Int? = null,
        @Query("primary_release_date.lte") releaseDateLte: String? = null,
        @Query("primary_release_date.gte") releaseDateGte: String? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") minVoteCount: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("include_video") includeVideo: Boolean = false,
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("append_to_response") appendToResponse: String = "credits,release_dates",
        @Query("language") language: String = "en-IN",
    ): TmdbMovieDetailDto

    @GET("trending/tv/{time_window}")
    suspend fun getTrendingTv(
        @Path("time_window") timeWindow: String = "week",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("tv/popular")
    suspend fun getPopularTv(
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("tv/airing_today")
    suspend fun getAiringTodayTv(
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("tv/on_the_air")
    suspend fun getOnTheAirTv(
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("tv/top_rated")
    suspend fun getTopRatedTv(
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("with_origin_country") originCountry: String? = null,
        @Query("with_original_language") originalLanguage: String? = null,
        @Query("with_genres") withGenres: String? = null,
        @Query("first_air_date_year") firstAirYear: Int? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("tv/{series_id}")
    suspend fun getTvDetails(
        @Path("series_id") seriesId: Int,
        @Query("append_to_response") appendToResponse: String = "credits",
        @Query("language") language: String = "en-IN",
    ): TmdbTvDetailDto

    @GET("tv/{series_id}/season/{season_number}")
    suspend fun getTvSeasonDetails(
        @Path("series_id") seriesId: Int,
        @Path("season_number") seasonNumber: Int,
        @Query("language") language: String = "en-IN",
    ): TmdbSeasonDetailDto

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMultiSearchDto>

    @GET("search/movie")
    suspend fun searchMovies(
        @Query("query") query: String,
        @Query("primary_release_year") primaryReleaseYear: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("region") region: String = "IN",
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbMovieDto>

    @GET("search/tv")
    suspend fun searchTv(
        @Query("query") query: String,
        @Query("first_air_date_year") firstAirDateYear: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("language") language: String = "en-IN",
        @Query("page") page: Int = 1,
    ): TmdbPagedResponse<TmdbTvDto>

    @GET("genre/movie/list")
    suspend fun getMovieGenres(
        @Query("language") language: String = "en-IN",
    ): TmdbGenreListResponse

    @GET("genre/tv/list")
    suspend fun getTvGenres(
        @Query("language") language: String = "en-IN",
    ): TmdbGenreListResponse
}

// ============================================================================
// TMDB Catalogue Discovery Provider (Metadata Only unless matched to stream)
// ============================================================================

/**
 * Production TMDB Discovery & Metadata Provider for UTV:
 * - Supports v4 Bearer Read Access Token (preferred) and v3 API Key (fallback).
 * - Supplies real theatrical/OTT movie & web-series discovery, Indian regional cinema
 *   (Telugu `te`, Hindi `hi`, English `en`), seasons/episodes, cast/crew, and official
 *   `image.tmdb.org` posters, backdrops, and episode stills.
 * - Strictly honours UTV playback honesty: TMDB is a metadata provider, NOT a video stream host.
 *   Every TMDB item defaults to `hasDirectPlayableStream = false` (`PlaybackAvailabilityStatus.METADATA_ONLY` /
 *   `UNPLAYABLE`) unless cross-matched with an authorized direct stream in `RealCatalogRepository`.
 * - Never fabricates dubbed audio availability from `original_language`.
 */
class TmdbCatalogProvider(
    private val api: TmdbApi,
    private val credentialsProvider: () -> TmdbCredentials = { TmdbCredentials() },
) : MetadataProvider {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = PROVIDER_NAME

    val currentCredentials: TmdbCredentials
        get() = credentialsProvider()

    val isConfigured: Boolean
        get() = currentCredentials.isConfigured

    val authMode: TmdbAuthMode
        get() = currentCredentials.authMode

    suspend fun fetchTrendingMovies(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getTrendingMovies(timeWindow = "week", page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPopularMovies(page: Int = 1, region: String = "IN"): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getPopularMovies(region = region, page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchNowPlayingMovies(page: Int = 1, region: String = "IN"): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getNowPlayingMovies(region = region, page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchUpcomingMovies(page: Int = 1, region: String = "IN"): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getUpcomingMovies(region = region, page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchTopRatedMovies(page: Int = 1, region: String = "IN"): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getTopRatedMovies(region = region, page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchLatestReleases(page: Int = 1, region: String = "IN"): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.discoverMovies(
                region = region,
                releaseDateGte = "2023-01-01",
                releaseDateLte = "2026-12-31",
                sortBy = "primary_release_date.desc",
                minVoteCount = 5,
                page = page,
            ).results.mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchRegionalMovies(
        iso639_1: String,
        page: Int = 1,
        releaseYear: Int? = null,
        withGenres: String? = null,
        sortBy: String = "popularity.desc",
    ): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.discoverMovies(
                region = "IN",
                originalLanguage = iso639_1,
                primaryReleaseYear = releaseYear,
                withGenres = withGenres,
                sortBy = sortBy,
                page = page,
            ).results.mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    /**
     * Fetches pan-India / international theatrical discovery titles localized for a target language
     * (`te`, `hi`, `en`) without falsely claiming verified dubbed audio tracks exist on a stream.
     * The resulting items keep their true `primaryLanguage` (e.g. `orig_lang`) and set `isDubbed = false`
     * unless verified by an actual multi-audio stream source.
     */
    suspend fun fetchDubbedDiscoveryMovies(
        targetLanguage: AudioLanguage,
        page: Int = 1,
    ): List<MediaItem> {
        if (!isConfigured) return emptyList()
        val displayLocale = when (targetLanguage) {
            AudioLanguage.TELUGU -> "te-IN"
            AudioLanguage.HINDI -> "hi-IN"
            AudioLanguage.ENGLISH -> "en-IN"
            else -> "en-IN"
        }
        return runCatching {
            api.discoverMovies(
                region = "IN",
                withoutOriginalLanguage = targetLanguage.iso639_1,
                releaseDateGte = "2020-01-01",
                sortBy = "popularity.desc",
                minVoteCount = 25,
                language = displayLocale,
                page = page,
            ).results.mapNotNull { dto ->
                dto.toMediaItem(
                    discoveryNote = "${targetLanguage.displayName} Release Discovery (Orig: ${mapIsoToAudioLanguage(dto.originalLanguage).displayName} • Audio unverified until stream resolved)",
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchTrendingWebSeries(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getTrendingTv(timeWindow = "week", page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPopularWebSeries(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getPopularTv(page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchAiringTodayWebSeries(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getAiringTodayTv(page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchOnTheAirWebSeries(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getOnTheAirTv(page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchTopRatedWebSeries(page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.getTopRatedTv(page = page)
                .results
                .mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchRegionalWebSeries(
        iso639_1: String,
        page: Int = 1,
        firstAirYear: Int? = null,
    ): List<MediaItem> {
        if (!isConfigured) return emptyList()
        return runCatching {
            api.discoverTv(
                originalLanguage = iso639_1,
                firstAirYear = firstAirYear,
                sortBy = "popularity.desc",
                page = page,
            ).results.mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchMoviesByGenre(genreName: String, page: Int = 1): List<MediaItem> {
        if (!isConfigured) return emptyList()
        val genreId = MOVIE_GENRE_NAME_TO_ID[genreName.lowercase(Locale.US).trim()]
        return runCatching {
            api.discoverMovies(
                region = "IN",
                withGenres = genreId?.toString(),
                sortBy = "popularity.desc",
                page = page,
            ).results.mapNotNull { it.toMediaItem() }
        }.getOrDefault(emptyList())
    }

    override suspend fun search(query: String): List<MediaItem> {
        return searchPaginated(query = query, page = 1)
    }

    suspend fun searchPaginated(
        query: String,
        page: Int = 1,
        releaseYear: Int? = null,
        languageFilter: AudioLanguage? = null,
    ): List<MediaItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank() || !isConfigured) return emptyList()

        return runCatching {
            val items = if (releaseYear != null) {
                val movies = api.searchMovies(query = trimmed, primaryReleaseYear = releaseYear, page = page)
                    .results.mapNotNull { it.toMediaItem() }
                val shows = api.searchTv(query = trimmed, firstAirDateYear = releaseYear, page = page)
                    .results.mapNotNull { it.toMediaItem() }
                (movies + shows).distinctBy { it.id }
            } else {
                api.searchMulti(query = trimmed, page = page)
                    .results
                    .mapNotNull { it.toMediaItem() }
            }
            if (languageFilter != null && languageFilter != AudioLanguage.MULTI) {
                items.filter { it.primaryLanguage == languageFilter }
            } else {
                items
            }
        }.getOrDefault(emptyList())
    }

    suspend fun enrichMovieDetails(item: MediaItem): MediaItem {
        if (!isConfigured) return item
        val movieId = item.sourceIdentifier.removePrefix("movie_").toIntOrNull() ?: return item
        return runCatching {
            val detail = api.getMovieDetails(movieId = movieId)
            val castNames = detail.credits?.cast
                ?.sortedBy { it.order }
                ?.mapNotNull { it.name.trim().takeIf { name -> name.isNotEmpty() } }
                ?.take(10)
                .orEmpty()
            val directors = detail.credits?.crew
                ?.filter { it.job.equals("Director", ignoreCase = true) }
                ?.mapNotNull { it.name.trim().takeIf { name -> name.isNotEmpty() } }
                .orEmpty()
            val genres = detail.genres.map { it.name }.ifEmpty { item.genres }
            val indiaCert = detail.releaseDates?.results
                ?.firstOrNull { it.countryCode.equals("IN", ignoreCase = true) }
                ?.releaseDates
                ?.firstOrNull { !it.certification.isNullOrBlank() }
                ?.certification
            val ratingLabel = buildList {
                detail.voteAverage?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "%.1f", it)) }
                indiaCert?.let { add("IN $it") }
            }.joinToString(" • ").ifEmpty { item.rating }

            item.copy(
                title = detail.title?.trim()?.takeIf { it.isNotEmpty() } ?: item.title,
                overview = detail.overview?.trim()?.takeIf { it.isNotEmpty() } ?: item.overview,
                durationMinutes = detail.runtime?.takeIf { it > 0 } ?: item.durationMinutes,
                rating = ratingLabel,
                genres = genres,
                cast = castNames.ifEmpty { item.cast },
                directorOrCreator = directors.joinToString(", ").takeIf { it.isNotEmpty() } ?: item.directorOrCreator,
                releaseDateIso = detail.releaseDate?.takeIf { it.isNotBlank() } ?: item.releaseDateIso,
                releaseYear = parseYear(detail.releaseDate) ?: item.releaseYear,
                posterArtwork = if (!detail.posterPath.isNullOrBlank()) {
                    TmdbImageUrlBuilder.posterArtwork(detail.posterPath, detail.backdropPath)
                } else {
                    item.posterArtwork
                },
                backdropArtwork = if (!detail.backdropPath.isNullOrBlank()) {
                    TmdbImageUrlBuilder.backdropArtwork(detail.backdropPath, detail.posterPath)
                } else {
                    item.backdropArtwork
                },
            )
        }.getOrDefault(item)
    }

    suspend fun enrichTvDetails(item: MediaItem): MediaItem {
        if (!isConfigured) return item
        val seriesId = item.sourceIdentifier.removePrefix("tv_").toIntOrNull() ?: return item
        return runCatching {
            val detail = api.getTvDetails(seriesId = seriesId)
            val castNames = detail.credits?.cast
                ?.sortedBy { it.order }
                ?.mapNotNull { it.name.trim().takeIf { name -> name.isNotEmpty() } }
                ?.take(10)
                .orEmpty()
            val creators = detail.createdBy
                .mapNotNull { it.name.trim().takeIf { name -> name.isNotEmpty() } }
                .joinToString(", ")
                .ifEmpty {
                    detail.credits?.crew
                        ?.filter { it.job.equals("Executive Producer", ignoreCase = true) || it.job.equals("Creator", ignoreCase = true) }
                        ?.mapNotNull { it.name.trim().takeIf { name -> name.isNotEmpty() } }
                        ?.take(2)
                        ?.joinToString(", ")
                        .orEmpty()
                }
            val genres = detail.genres.map { it.name }.ifEmpty { item.genres }
            val seasons = fetchSeasonsFromDetail(seriesId, item.id, detail.seasons)

            item.copy(
                title = detail.name?.trim()?.takeIf { it.isNotEmpty() } ?: item.title,
                overview = detail.overview?.trim()?.takeIf { it.isNotEmpty() } ?: item.overview,
                durationMinutes = detail.episodeRunTime.firstOrNull { it > 0 } ?: item.durationMinutes,
                rating = detail.voteAverage?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) } ?: item.rating,
                genres = genres,
                cast = castNames.ifEmpty { item.cast },
                directorOrCreator = creators.takeIf { it.isNotEmpty() } ?: item.directorOrCreator,
                releaseDateIso = detail.firstAirDate?.takeIf { it.isNotBlank() } ?: item.releaseDateIso,
                releaseYear = parseYear(detail.firstAirDate) ?: item.releaseYear,
                seasons = seasons.ifEmpty { item.seasons },
                posterArtwork = if (!detail.posterPath.isNullOrBlank()) {
                    TmdbImageUrlBuilder.posterArtwork(detail.posterPath, detail.backdropPath)
                } else {
                    item.posterArtwork
                },
                backdropArtwork = if (!detail.backdropPath.isNullOrBlank()) {
                    TmdbImageUrlBuilder.backdropArtwork(detail.backdropPath, detail.posterPath)
                } else {
                    item.backdropArtwork
                },
            )
        }.getOrDefault(item)
    }

    override suspend fun fetchSeasons(mediaItem: MediaItem): List<Season> {
        if (mediaItem.seasons.isNotEmpty()) return mediaItem.seasons
        if (!isConfigured) return emptyList()
        val seriesId = mediaItem.sourceIdentifier.removePrefix("tv_").toIntOrNull() ?: return emptyList()
        return runCatching {
            val detail = api.getTvDetails(seriesId = seriesId)
            fetchSeasonsFromDetail(seriesId, mediaItem.id, detail.seasons)
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchSeasonsFromDetail(
        seriesId: Int,
        mediaId: String,
        seasonSummaries: List<TmdbSeasonSummaryDto>,
    ): List<Season> {
        val validSeasons = seasonSummaries
            .filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            .sortedBy { it.seasonNumber }
            .take(5) // Fetch up to 5 seasons to keep detail response fast and responsive

        return validSeasons.mapNotNull { summary ->
            runCatching {
                val seasonDetail = api.getTvSeasonDetails(seriesId = seriesId, seasonNumber = summary.seasonNumber)
                val episodes = seasonDetail.episodes.map { ep ->
                    Episode(
                        id = "${mediaId}_s${summary.seasonNumber}_e${ep.episodeNumber}",
                        seriesId = mediaId,
                        seasonNumber = summary.seasonNumber,
                        episodeNumber = ep.episodeNumber,
                        title = ep.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Episode ${ep.episodeNumber}",
                        overview = ep.overview?.trim()?.takeIf { it.isNotEmpty() }
                            ?: "Season ${summary.seasonNumber}, Episode ${ep.episodeNumber}",
                        runtimeMinutes = ep.runtime?.takeIf { it > 0 },
                        airDate = ep.airDate,
                        thumbnail = TmdbImageUrlBuilder.stillArtwork(ep.stillPath),
                        providerId = PROVIDER_ID,
                        sourceIdentifier = "tv_${seriesId}_s${summary.seasonNumber}_e${ep.episodeNumber}",
                        directStreams = emptyList(), // Strict: TMDB never supplies fake episode video URLs
                    )
                }
                Season(
                    seasonNumber = summary.seasonNumber,
                    title = summary.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Season ${summary.seasonNumber}",
                    episodes = episodes,
                )
            }.getOrNull()
        }
    }

    private fun TmdbMovieDto.toMediaItem(discoveryNote: String? = null): MediaItem? {
        if (adult) return null
        val displayTitle = (title ?: originalTitle)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (ContentClassificationValidator.isLivestreamOrNonMovieVideo(displayTitle, overview)) return null
        if (TitleMatchVerifier.isLikelyCommercialRip("$displayTitle ${overview.orEmpty()}")) return null

        val year = parseYear(releaseDate)
        val lang = mapIsoToAudioLanguage(originalLanguage)
        val genres = mapGenreIds(genreIds, isMovie = true)
        val isClassic = (year != null && year < 2000) || ContentClassificationValidator.isClassicTitle(displayTitle)
        val hasRealBackdrop = !backdropPath.isNullOrBlank()
        val hasRealPoster = !posterPath.isNullOrBlank()
        if (!hasRealPoster && !hasRealBackdrop) return null

        return MediaItem(
            id = "tmdb_movie_$id",
            title = displayTitle,
            mediaType = MediaType.MOVIE,
            overview = overview?.trim()?.takeIf { it.isNotEmpty() }
                ?: "$displayTitle (${year ?: "Release"}) — Theatrical & OTT discovery via TMDB.",
            releaseYear = year,
            durationMinutes = null,
            rating = voteAverage?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) },
            qualityLabel = "TMDB Catalog",
            primaryLanguage = lang,
            genres = genres,
            posterArtwork = TmdbImageUrlBuilder.posterArtwork(posterPath, backdropPath),
            backdropArtwork = TmdbImageUrlBuilder.backdropArtwork(backdropPath, posterPath),
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            sourceIdentifier = "movie_$id",
            licenceLabel = discoveryNote ?: "TMDB Catalogue Metadata (No Direct Stream Hosted by TMDB)",
            hasDirectPlayableStream = false,
            directStreams = emptyList(),
            isDubbed = false, // Never fabricate dubbed audio tracks from TMDB metadata alone
            dubbedLanguages = emptySet(),
            availableAudioLanguages = emptyList(),
            availableSubtitleLanguages = emptyList(),
            releaseDateIso = releaseDate?.takeIf { it.isNotBlank() },
            availabilityStatus = PlaybackAvailabilityStatus.METADATA_ONLY,
            isArchivalClassic = isClassic,
            contentClassification = if (isClassic) ContentClassification.ARCHIVAL_CLASSIC else ContentClassification.FEATURE_FILM,
            isCommercialRelease = true,
            hasVerifiedBackdrop = hasRealBackdrop,
        )
    }

    private fun TmdbTvDto.toMediaItem(): MediaItem? {
        val displayTitle = (name ?: originalName)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (ContentClassificationValidator.isLivestreamOrNonMovieVideo(displayTitle, overview)) return null
        if (TitleMatchVerifier.isLikelyCommercialRip("$displayTitle ${overview.orEmpty()}")) return null

        val year = parseYear(firstAirDate)
        val lang = mapIsoToAudioLanguage(originalLanguage)
        val genres = mapGenreIds(genreIds, isMovie = false)
        val isClassic = (year != null && year < 2000) || ContentClassificationValidator.isClassicTitle(displayTitle)
        val hasRealBackdrop = !backdropPath.isNullOrBlank()
        val hasRealPoster = !posterPath.isNullOrBlank()
        if (!hasRealPoster && !hasRealBackdrop) return null

        return MediaItem(
            id = "tmdb_tv_$id",
            title = displayTitle,
            mediaType = MediaType.TV_SERIES,
            overview = overview?.trim()?.takeIf { it.isNotEmpty() }
                ?: "$displayTitle (${year ?: "Series"}) — Web series & episode guide via TMDB.",
            releaseYear = year,
            durationMinutes = null,
            rating = voteAverage?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) },
            qualityLabel = "Series Guide",
            primaryLanguage = lang,
            genres = genres,
            posterArtwork = TmdbImageUrlBuilder.posterArtwork(posterPath, backdropPath),
            backdropArtwork = TmdbImageUrlBuilder.backdropArtwork(backdropPath, posterPath),
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            sourceIdentifier = "tv_$id",
            licenceLabel = "TMDB Series & Episode Metadata (No Direct Stream Hosted by TMDB)",
            hasDirectPlayableStream = false,
            directStreams = emptyList(),
            isDubbed = false,
            dubbedLanguages = emptySet(),
            availableAudioLanguages = emptyList(),
            availableSubtitleLanguages = emptyList(),
            releaseDateIso = firstAirDate?.takeIf { it.isNotBlank() },
            availabilityStatus = PlaybackAvailabilityStatus.METADATA_ONLY,
            isArchivalClassic = isClassic,
            contentClassification = if (isClassic) ContentClassification.ARCHIVAL_CLASSIC else ContentClassification.TV_SERIES,
            isCommercialRelease = true,
            hasVerifiedBackdrop = hasRealBackdrop,
        )
    }

    private fun TmdbMultiSearchDto.toMediaItem(): MediaItem? {
        if (adult) return null
        return when (mediaType?.lowercase(Locale.US)) {
            "movie" -> TmdbMovieDto(
                id = id,
                title = title,
                originalTitle = originalTitle,
                overview = overview,
                posterPath = posterPath,
                backdropPath = backdropPath,
                releaseDate = releaseDate,
                originalLanguage = originalLanguage,
                genreIds = genreIds,
                voteAverage = voteAverage,
                adult = adult,
            ).toMediaItem()

            "tv" -> TmdbTvDto(
                id = id,
                name = name ?: title,
                originalName = originalName ?: originalTitle,
                overview = overview,
                posterPath = posterPath,
                backdropPath = backdropPath,
                firstAirDate = firstAirDate ?: releaseDate,
                originalLanguage = originalLanguage,
                genreIds = genreIds,
                voteAverage = voteAverage,
            ).toMediaItem()

            else -> null // Ignore person results
        }
    }

    companion object {
        const val PROVIDER_ID = "tmdb"
        const val PROVIDER_NAME = "TMDB (The Movie Database)"

        private val MOVIE_GENRE_ID_TO_NAME = mapOf(
            28 to "Action",
            12 to "Adventure",
            16 to "Animation",
            35 to "Comedy",
            80 to "Crime",
            99 to "Documentary",
            18 to "Drama",
            10751 to "Family",
            14 to "Fantasy",
            36 to "History",
            27 to "Horror",
            10402 to "Music",
            9648 to "Mystery",
            10749 to "Romance",
            878 to "Sci-Fi",
            10770 to "TV Movie",
            53 to "Thriller",
            10752 to "War",
            37 to "Western",
        )

        private val TV_GENRE_ID_TO_NAME = mapOf(
            10759 to "Action & Adventure",
            16 to "Animation",
            35 to "Comedy",
            80 to "Crime",
            99 to "Documentary",
            18 to "Drama",
            10751 to "Family",
            10762 to "Kids",
            9648 to "Mystery",
            10765 to "Sci-Fi & Fantasy",
            10768 to "War & Politics",
            37 to "Western",
        )

        private val MOVIE_GENRE_NAME_TO_ID = mapOf(
            "action" to 28,
            "adventure" to 12,
            "animation" to 16,
            "comedy" to 35,
            "crime" to 80,
            "documentary" to 99,
            "drama" to 18,
            "family" to 10751,
            "fantasy" to 14,
            "history" to 36,
            "horror" to 27,
            "mystery" to 9648,
            "romance" to 10749,
            "sci-fi" to 878,
            "science fiction" to 878,
            "thriller" to 53,
        )

        fun mapIsoToAudioLanguage(iso639_1: String?): AudioLanguage {
            return when (iso639_1?.lowercase(Locale.US)?.trim()) {
                "te", "tel" -> AudioLanguage.TELUGU
                "hi", "hin" -> AudioLanguage.HINDI
                "ta", "tam" -> AudioLanguage.TAMIL
                "ml", "mal" -> AudioLanguage.MALAYALAM
                "kn", "kan" -> AudioLanguage.KANNADA
                "en", "eng" -> AudioLanguage.ENGLISH
                else -> AudioLanguage.ENGLISH
            }
        }

        private fun mapGenreIds(ids: List<Int>, isMovie: Boolean): List<String> {
            val lookup = if (isMovie) MOVIE_GENRE_ID_TO_NAME else TV_GENRE_ID_TO_NAME
            val mapped = ids.mapNotNull { lookup[it] }
            return mapped.ifEmpty { listOf(if (isMovie) "Cinema" else "Web Series") }
        }

        private fun parseYear(isoDate: String?): Int? {
            val clean = isoDate?.trim() ?: return null
            if (clean.length < 4) return null
            return clean.substring(0, 4).toIntOrNull()
        }
    }
}
