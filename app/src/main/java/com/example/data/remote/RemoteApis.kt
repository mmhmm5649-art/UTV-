package com.example.data.remote

import com.squareup.moshi.Json
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

// ─────────────────────────────────────────────────────────────────────────────
// 1. Internet Archive Open API (https://archive.org) — No API Key Required
// ─────────────────────────────────────────────────────────────────────────────

interface InternetArchiveApi {
    @GET("advancedsearch.php")
    suspend fun searchItems(
        @Query("q") query: String,
        @Query("fl[]") fields: List<String> = DEFAULT_FIELDS,
        @Query("sort[]") sort: String = "downloads desc",
        @Query("rows") rows: Int = 20,
        @Query("page") page: Int = 1,
        @Query("output") output: String = "json",
    ): ArchiveSearchResponse

    @GET("metadata/{identifier}")
    suspend fun getItemMetadata(
        @Path("identifier") identifier: String,
    ): ArchiveMetadataResponse

    companion object {
        val DEFAULT_FIELDS = listOf(
            "identifier",
            "title",
            "description",
            "year",
            "creator",
            "subject",
            "language",
            "downloads",
            "collection",
            "publicdate",
            "runtime",
            "avg_rating",
            "licenseurl",
        )
    }
}

data class ArchiveSearchResponse(
    val response: ArchiveDocsContainer? = null,
)

data class ArchiveDocsContainer(
    val numFound: Int = 0,
    val docs: List<ArchiveDocDto> = emptyList(),
)

/**
 * Internet Archive fields can be String or List<String> depending on the item;
 * typing them as Any? with safe normalization prevents JSON deserialization failures.
 */
data class ArchiveDocDto(
    val identifier: String? = null,
    val title: Any? = null,
    val description: Any? = null,
    val year: Any? = null,
    val creator: Any? = null,
    val subject: Any? = null,
    val language: Any? = null,
    val downloads: Long? = null,
    val collection: Any? = null,
    val publicdate: String? = null,
    val runtime: Any? = null,
    @Json(name = "avg_rating") val avgRating: Any? = null,
    val licenseurl: Any? = null,
)

data class ArchiveMetadataResponse(
    val server: String? = null,
    val dir: String? = null,
    val d1: String? = null,
    val d2: String? = null,
    @Json(name = "is_dark") val isDark: Boolean? = null,
    val metadata: Map<String, Any?>? = null,
    val files: List<ArchiveFileDto> = emptyList(),
)

data class ArchiveFileDto(
    val name: String? = null,
    val format: String? = null,
    val size: String? = null,
    val length: String? = null,
    val width: String? = null,
    val height: String? = null,
    val title: String? = null,
    val source: String? = null,
    val private: String? = null,
)

fun Any?.asCleanString(): String? = when (this) {
    is String -> this.trim().takeIf { it.isNotEmpty() }
    is List<*> -> this.firstNotNullOfOrNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
    is Number -> this.toString()
    else -> null
}

fun Any?.asCleanStringList(): List<String> = when (this) {
    is String -> this.split(";", ",").map { it.trim() }.filter { it.isNotEmpty() }
    is List<*> -> this.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
    else -> emptyList()
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. TVmaze Public API (https://api.tvmaze.com) — CC BY-SA 4.0, No API Key
// ─────────────────────────────────────────────────────────────────────────────

interface TvMazeApi {
    @GET("shows")
    suspend fun getShows(
        @Query("page") page: Int = 0,
    ): List<TvMazeShowDto>

    @GET("search/shows")
    suspend fun searchShows(
        @Query("q") query: String,
    ): List<TvMazeSearchResultDto>

    @GET("shows/{id}")
    suspend fun getShowWithEmbeds(
        @Path("id") showId: Int,
        @Query("embed[]") embeds: List<String> = listOf("seasons", "cast"),
    ): TvMazeShowDto

    @GET("shows/{id}/episodes")
    suspend fun getShowEpisodes(
        @Path("id") showId: Int,
    ): List<TvMazeEpisodeDto>

    @GET("schedule/web")
    suspend fun getWebSchedule(
        @Query("country") country: String? = null,
    ): List<TvMazeWebScheduleDto>
}

data class TvMazeWebScheduleDto(
    val id: Int? = null,
    val name: String? = null,
    val airdate: String? = null,
    @Json(name = "_embedded") val embedded: TvMazeScheduleEmbeddedDto? = null,
)

data class TvMazeScheduleEmbeddedDto(
    val show: TvMazeShowDto? = null,
)

data class TvMazeSearchResultDto(
    val score: Double? = null,
    val show: TvMazeShowDto? = null,
)

data class TvMazeShowDto(
    val id: Int,
    val name: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val status: String? = null,
    val averageRuntime: Int? = null,
    val runtime: Int? = null,
    val premiered: String? = null,
    val rating: TvMazeRatingDto? = null,
    val image: TvMazeImageDto? = null,
    val summary: String? = null,
    @Json(name = "_embedded") val embedded: TvMazeEmbeddedDto? = null,
)

data class TvMazeRatingDto(
    val average: Double? = null,
)

data class TvMazeImageDto(
    val medium: String? = null,
    val original: String? = null,
)

data class TvMazeEmbeddedDto(
    val seasons: List<TvMazeSeasonDto>? = null,
    val cast: List<TvMazeCastEntryDto>? = null,
)

data class TvMazeSeasonDto(
    val id: Int,
    val number: Int? = null,
    val name: String? = null,
)

data class TvMazeCastEntryDto(
    val person: TvMazePersonDto? = null,
)

data class TvMazePersonDto(
    val name: String? = null,
)

data class TvMazeEpisodeDto(
    val id: Int,
    val name: String? = null,
    val season: Int? = null,
    val number: Int? = null,
    val airdate: String? = null,
    val runtime: Int? = null,
    val image: TvMazeImageDto? = null,
    val summary: String? = null,
)

// ─────────────────────────────────────────────────────────────────────────────
// 3. NASA Image & Video Library (https://images-api.nasa.gov) — Public Domain
// ─────────────────────────────────────────────────────────────────────────────

interface NasaVideoApi {
    @GET("search")
    suspend fun searchVideos(
        @Query("q") query: String,
        @Query("media_type") mediaType: String = "video",
        @Query("page") page: Int = 1,
    ): NasaSearchResponse

    @GET("asset/{nasa_id}")
    suspend fun getAssetManifest(
        @Path("nasa_id") nasaId: String,
    ): NasaAssetResponse
}

data class NasaSearchResponse(
    val collection: NasaCollectionDto? = null,
)

data class NasaCollectionDto(
    val items: List<NasaItemDto> = emptyList(),
)

data class NasaItemDto(
    val data: List<NasaItemDataDto> = emptyList(),
    val links: List<NasaLinkDto> = emptyList(),
)

data class NasaItemDataDto(
    @Json(name = "nasa_id") val nasaId: String? = null,
    val title: String? = null,
    val description: String? = null,
    @Json(name = "date_created") val dateCreated: String? = null,
    val keywords: List<String> = emptyList(),
    val center: String? = null,
)

data class NasaLinkDto(
    val href: String? = null,
    val rel: String? = null,
)

data class NasaAssetResponse(
    val collection: NasaAssetCollectionDto? = null,
)

data class NasaAssetCollectionDto(
    val items: List<NasaAssetHrefDto> = emptyList(),
)

data class NasaAssetHrefDto(
    val href: String? = null,
)

fun String?.stripHtmlTags(): String {
    if (this.isNullOrBlank()) return ""
    return this
        .replace(Regex("<[^>]*>"), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. Wikimedia Commons Action API (https://commons.wikimedia.org/w/) — Open Licences
// ─────────────────────────────────────────────────────────────────────────────

interface WikimediaCommonsApi {
    @GET("api.php")
    suspend fun searchVideos(
        @Query("action") action: String = "query",
        @Query("generator") generator: String = "search",
        @Query("gsrnamespace") namespace: Int = 6,
        @Query("gsrsearch") search: String,
        @Query("gsrlimit") limit: Int = 16,
        @Query("prop") prop: String = "videoinfo",
        @Query("viprop") viprop: String = "url|size|mime|dimensions|derivatives|timedtext|extmetadata",
        @Query("viextmetadatafilter") metadataFilter: String = "LicenseShortName|UsageTerms|ObjectName|ImageDescription|Artist|DateTimeOriginal",
        @Query("format") format: String = "json",
        @Query("formatversion") formatVersion: Int = 2,
    ): WikimediaQueryResponse

    @GET("api.php")
    suspend fun getVideoByTitle(
        @Query("action") action: String = "query",
        @Query("titles") titles: String,
        @Query("prop") prop: String = "videoinfo",
        @Query("viprop") viprop: String = "url|size|mime|dimensions|derivatives|timedtext|extmetadata",
        @Query("viextmetadatafilter") metadataFilter: String = "LicenseShortName|UsageTerms|ObjectName|ImageDescription|Artist|DateTimeOriginal",
        @Query("format") format: String = "json",
        @Query("formatversion") formatVersion: Int = 2,
    ): WikimediaQueryResponse
}

data class WikimediaQueryResponse(
    val query: WikimediaQueryContainer? = null,
)

data class WikimediaQueryContainer(
    val pages: List<WikimediaPageDto> = emptyList(),
)

data class WikimediaPageDto(
    val pageid: Long? = null,
    val title: String? = null,
    val videoinfo: List<WikimediaVideoInfoDto> = emptyList(),
)

data class WikimediaVideoInfoDto(
    val url: String? = null,
    val descriptionurl: String? = null,
    val size: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Double? = null,
    val mime: String? = null,
    val thumburl: String? = null,
    val derivatives: List<WikimediaDerivativeDto> = emptyList(),
    val timedtext: List<WikimediaTimedTextDto> = emptyList(),
    val extmetadata: Map<String, WikimediaMetadataFieldDto>? = null,
)

data class WikimediaDerivativeDto(
    val src: String? = null,
    val type: String? = null,
    val title: String? = null,
    val shorttitle: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val bandwidth: Long? = null,
)

data class WikimediaTimedTextDto(
    val src: String? = null,
    val type: String? = null,
    val lang: String? = null,
    val label: String? = null,
)

data class WikimediaMetadataFieldDto(
    val value: Any? = null,
)

// ─────────────────────────────────────────────────────────────────────────────
// 5. PeerTube / Blender Studio & SepiaSearch Open Cinema APIs (HLS + MP4)
// ─────────────────────────────────────────────────────────────────────────────

interface PeerTubeApi {
    @GET("video-channels/{channelHandle}/videos")
    suspend fun getChannelVideos(
        @Path("channelHandle") channelHandle: String = "blender_open_movies",
        @Query("count") count: Int = 30,
        @Query("sort") sort: String = "-publishedAt",
        @Query("nsfw") nsfw: String = "false",
    ): PeerTubeVideoListResponse = getVideos(
        count = count,
        sort = sort,
        categoryOneOf = 2,
        nsfw = nsfw,
    )

    @GET("videos")
    suspend fun getVideos(
        @Query("count") count: Int = 20,
        @Query("sort") sort: String = "-publishedAt",
        @Query("categoryOneOf") categoryOneOf: Int? = null,
        @Query("startDate") startDate: String? = null,
        @Query("languageOneOf") languageOneOf: String? = null,
        @Query("nsfw") nsfw: String = "false",
    ): PeerTubeVideoListResponse

    @GET("search/videos")
    suspend fun searchVideos(
        @Query("search") search: String? = null,
        @Query("categoryOneOf") categoryOneOf: Int? = null,
        @Query("startDate") startDate: String? = null,
        @Query("languageOneOf") languageOneOf: String? = null,
        @Query("count") count: Int = 20,
        @Query("sort") sort: String = "-publishedAt",
        @Query("nsfw") nsfw: String = "false",
    ): PeerTubeVideoListResponse

    @GET
    suspend fun getVideoDetailsByUrl(
        @retrofit2.http.Url url: String,
    ): PeerTubeVideoDetailDto

    @GET
    suspend fun getVideoCaptionsByUrl(
        @retrofit2.http.Url url: String,
    ): PeerTubeCaptionsResponse
}

data class PeerTubeVideoListResponse(
    val total: Int = 0,
    val data: List<PeerTubeVideoSummaryDto> = emptyList(),
)

data class PeerTubeVideoSummaryDto(
    val id: Long? = null,
    val uuid: String? = null,
    val shortUUID: String? = null,
    val url: String? = null,
    val embedUrl: String? = null,
    val name: String? = null,
    val description: String? = null,
    val duration: Int? = null,
    val publishedAt: String? = null,
    val thumbnailPath: String? = null,
    val previewPath: String? = null,
    val nsfw: Boolean? = null,
    val isLive: Boolean? = null,
    val category: PeerTubeLabelDto? = null,
    val licence: PeerTubeLabelDto? = null,
    val language: PeerTubeLangDto? = null,
    val channel: PeerTubeChannelDto? = null,
    val account: PeerTubeChannelDto? = null,
)

data class PeerTubeLabelDto(
    val id: Int? = null,
    val label: String? = null,
)

data class PeerTubeLangDto(
    val id: String? = null,
    val label: String? = null,
)

data class PeerTubeChannelDto(
    val name: String? = null,
    val displayName: String? = null,
    val host: String? = null,
)

data class PeerTubeVideoDetailDto(
    val id: Long? = null,
    val uuid: String? = null,
    val name: String? = null,
    val description: String? = null,
    val duration: Int? = null,
    val publishedAt: String? = null,
    val previewPath: String? = null,
    val thumbnailPath: String? = null,
    val licence: PeerTubeLabelDto? = null,
    val language: PeerTubeLangDto? = null,
    val streamingPlaylists: List<PeerTubeStreamingPlaylistDto> = emptyList(),
    val files: List<PeerTubeFileDto> = emptyList(),
)

data class PeerTubeStreamingPlaylistDto(
    val id: Int? = null,
    val type: Int? = null,
    val playlistUrl: String? = null,
    val files: List<PeerTubeFileDto> = emptyList(),
)

data class PeerTubeFileDto(
    val fileUrl: String? = null,
    val fileDownloadUrl: String? = null,
    val resolution: PeerTubeLabelDto? = null,
    val size: Long? = null,
)

data class PeerTubeCaptionsResponse(
    val total: Int = 0,
    val data: List<PeerTubeCaptionDto> = emptyList(),
)

data class PeerTubeCaptionDto(
    val language: PeerTubeLangDto? = null,
    val captionPath: String? = null,
)

