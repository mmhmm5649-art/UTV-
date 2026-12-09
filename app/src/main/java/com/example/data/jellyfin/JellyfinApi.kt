package com.example.data.jellyfin

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Official Jellyfin 10.8–10.10+ REST API contract (Retrofit + Moshi).
 * Authentication uses the standard `Authorization: MediaBrowser ...` header attached by OkHttp interceptor.
 */
interface JellyfinApi {

    @GET("System/Info/Public")
    suspend fun getPublicSystemInfo(): JellyfinPublicInfoDto

    @POST("Users/AuthenticateByName")
    suspend fun authenticateByName(
        @Body request: JellyfinAuthRequestDto,
    ): JellyfinAuthResponseDto

    @POST("Sessions/Logout")
    suspend fun logout(): Response<Unit>

    @GET("Users/{userId}/Views")
    suspend fun getUserViews(
        @Path("userId") userId: String,
    ): JellyfinItemsResultDto

    @GET("Users/{userId}/Items")
    suspend fun getItems(
        @Path("userId") userId: String,
        @Query("ParentId") parentId: String? = null,
        @Query("IncludeItemTypes") includeItemTypes: String? = null,
        @Query("Recursive") recursive: Boolean = true,
        @Query("SortBy") sortBy: String? = "SortName",
        @Query("SortOrder") sortOrder: String? = "Ascending",
        @Query("SearchTerm") searchTerm: String? = null,
        @Query("Limit") limit: Int = 40,
        @Query("Fields") fields: String = DEFAULT_ITEM_FIELDS,
        @Query("EnableUserData") enableUserData: Boolean = true,
    ): JellyfinItemsResultDto

    @GET("Users/{userId}/Items/Resume")
    suspend fun getResumeItems(
        @Path("userId") userId: String,
        @Query("Limit") limit: Int = 20,
        @Query("MediaTypes") mediaTypes: String = "Video",
        @Query("Fields") fields: String = DEFAULT_ITEM_FIELDS,
        @Query("EnableUserData") enableUserData: Boolean = true,
    ): JellyfinItemsResultDto

    @GET("Users/{userId}/Items/Latest")
    suspend fun getLatestItems(
        @Path("userId") userId: String,
        @Query("ParentId") parentId: String? = null,
        @Query("IncludeItemTypes") includeItemTypes: String = "Movie,Series",
        @Query("Limit") limit: Int = 20,
        @Query("Fields") fields: String = DEFAULT_ITEM_FIELDS,
        @Query("EnableUserData") enableUserData: Boolean = true,
    ): List<JellyfinBaseItemDto>

    @GET("Users/{userId}/Items/{itemId}")
    suspend fun getItemDetails(
        @Path("userId") userId: String,
        @Path("itemId") itemId: String,
    ): JellyfinBaseItemDto

    @GET("Shows/{seriesId}/Seasons")
    suspend fun getSeasons(
        @Path("seriesId") seriesId: String,
        @Query("UserId") userId: String,
        @Query("Fields") fields: String = "Overview,PrimaryImageAspectRatio",
    ): JellyfinItemsResultDto

    @GET("Shows/{seriesId}/Episodes")
    suspend fun getEpisodes(
        @Path("seriesId") seriesId: String,
        @Query("UserId") userId: String,
        @Query("SeasonId") seasonId: String? = null,
        @Query("Fields") fields: String = "Overview,RunTimeTicks,MediaSources,PremiereDate",
        @Query("EnableUserData") enableUserData: Boolean = true,
    ): JellyfinItemsResultDto

    @POST("Items/{itemId}/PlaybackInfo")
    suspend fun getPlaybackInfo(
        @Path("itemId") itemId: String,
        @Query("UserId") userId: String,
        @Body body: JellyfinPlaybackInfoRequestDto,
    ): JellyfinPlaybackInfoResponseDto

    @POST("Sessions/Playing")
    suspend fun reportPlaybackStart(
        @Body body: JellyfinPlaybackStartDto,
    ): Response<Unit>

    @POST("Sessions/Playing/Progress")
    suspend fun reportPlaybackProgress(
        @Body body: JellyfinPlaybackProgressDto,
    ): Response<Unit>

    @POST("Sessions/Playing/Stopped")
    suspend fun reportPlaybackStopped(
        @Body body: JellyfinPlaybackStopDto,
    ): Response<Unit>

    companion object {
        const val DEFAULT_ITEM_FIELDS =
            "Overview,Genres,People,RunTimeTicks,OfficialRating,CommunityRating,ProductionYear,MediaSources,PremiereDate"
    }
}
