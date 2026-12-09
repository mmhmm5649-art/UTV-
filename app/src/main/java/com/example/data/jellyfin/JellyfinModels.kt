package com.example.data.jellyfin

import androidx.compose.runtime.Immutable
import com.squareup.moshi.Json

// ─────────────────────────────────────────────────────────────────────────────
// Domain Models for UTV Jellyfin Integration
// ─────────────────────────────────────────────────────────────────────────────

@Immutable
data class JellyfinPublicServerInfo(
    val serverId: String,
    val serverName: String,
    val version: String,
    val baseUrl: String,
)

@Immutable
data class JellyfinSession(
    val serverUrl: String,
    val serverId: String,
    val serverName: String,
    val serverVersion: String,
    val userId: String,
    val username: String,
    val accessToken: String,
    val deviceId: String,
)

@Immutable
data class JellyfinLibrary(
    val id: String,
    val name: String,
    val collectionType: String?,
)

@Immutable
data class JellyfinPlaybackContext(
    val itemId: String,
    val mediaSourceId: String,
    val playSessionId: String,
    val playMethod: String, // DirectPlay, DirectStream, Transcode
)

@Immutable
sealed interface JellyfinConnectionState {
    data object Disconnected : JellyfinConnectionState
    data class Connected(val session: JellyfinSession) : JellyfinConnectionState
    data class SessionExpired(val message: String, val lastServerUrl: String = "") : JellyfinConnectionState
}

@Immutable
data class JellyfinDashboardBundle(
    val libraries: List<JellyfinLibrary>,
    val continueWatching: List<com.example.domain.model.ContinueWatchingEntry>,
    val recentlyAdded: List<com.example.domain.model.MediaItem>,
    val movies: List<com.example.domain.model.MediaItem>,
    val tvShows: List<com.example.domain.model.MediaItem>,
)

sealed class JellyfinApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidUrl(message: String) : JellyfinApiException(message)
    class Unauthorized(message: String) : JellyfinApiException(message)
    class Forbidden(message: String) : JellyfinApiException(message)
    class NetworkError(message: String, cause: Throwable? = null) : JellyfinApiException(message, cause)
    class ServerError(message: String) : JellyfinApiException(message)
}

// ─────────────────────────────────────────────────────────────────────────────
// Official Jellyfin REST API DTOs (Moshi)
// ─────────────────────────────────────────────────────────────────────────────

data class JellyfinPublicInfoDto(
    @Json(name = "Id") val id: String? = null,
    @Json(name = "ServerName") val serverName: String? = null,
    @Json(name = "Version") val version: String? = null,
    @Json(name = "ProductName") val productName: String? = null,
)

data class JellyfinAuthRequestDto(
    @Json(name = "Username") val username: String,
    @Json(name = "Pw") val password: String,
)

data class JellyfinAuthResponseDto(
    @Json(name = "User") val user: JellyfinUserDto? = null,
    @Json(name = "AccessToken") val accessToken: String? = null,
    @Json(name = "ServerId") val serverId: String? = null,
)

data class JellyfinUserDto(
    @Json(name = "Id") val id: String? = null,
    @Json(name = "Name") val name: String? = null,
)

data class JellyfinItemsResultDto(
    @Json(name = "Items") val items: List<JellyfinBaseItemDto> = emptyList(),
    @Json(name = "TotalRecordCount") val totalRecordCount: Int = 0,
)

data class JellyfinBaseItemDto(
    @Json(name = "Id") val id: String,
    @Json(name = "Name") val name: String? = null,
    @Json(name = "Type") val type: String? = null,
    @Json(name = "CollectionType") val collectionType: String? = null,
    @Json(name = "Overview") val overview: String? = null,
    @Json(name = "ProductionYear") val productionYear: Int? = null,
    @Json(name = "RunTimeTicks") val runTimeTicks: Long? = null,
    @Json(name = "CommunityRating") val communityRating: Double? = null,
    @Json(name = "OfficialRating") val officialRating: String? = null,
    @Json(name = "Genres") val genres: List<String> = emptyList(),
    @Json(name = "SeriesId") val seriesId: String? = null,
    @Json(name = "SeriesName") val seriesName: String? = null,
    @Json(name = "SeasonId") val seasonId: String? = null,
    @Json(name = "IndexNumber") val indexNumber: Int? = null,
    @Json(name = "ParentIndexNumber") val parentIndexNumber: Int? = null,
    @Json(name = "PremiereDate") val premiereDate: String? = null,
    @Json(name = "ImageTags") val imageTags: Map<String, String>? = null,
    @Json(name = "BackdropImageTags") val backdropImageTags: List<String>? = null,
    @Json(name = "ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @Json(name = "ParentBackdropImageTags") val parentBackdropImageTags: List<String>? = null,
    @Json(name = "SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @Json(name = "UserData") val userData: JellyfinUserDataDto? = null,
    @Json(name = "People") val people: List<JellyfinPersonDto>? = null,
    @Json(name = "MediaSources") val mediaSources: List<JellyfinMediaSourceDto>? = null,
)

data class JellyfinUserDataDto(
    @Json(name = "PlaybackPositionTicks") val playbackPositionTicks: Long? = null,
    @Json(name = "Played") val played: Boolean? = null,
    @Json(name = "PlayedPercentage") val playedPercentage: Double? = null,
    @Json(name = "IsFavorite") val isFavorite: Boolean? = null,
)

data class JellyfinPersonDto(
    @Json(name = "Name") val name: String? = null,
    @Json(name = "Type") val type: String? = null,
)

// PlaybackInfo Request & Response DTOs
data class JellyfinPlaybackInfoRequestDto(
    @Json(name = "UserId") val userId: String,
    @Json(name = "MaxStreamingBitrate") val maxStreamingBitrate: Long = 80_000_000L,
    @Json(name = "AutoOpenLiveStream") val autoOpenLiveStream: Boolean = true,
    @Json(name = "DeviceProfile") val deviceProfile: JellyfinDeviceProfileDto,
)

data class JellyfinDeviceProfileDto(
    @Json(name = "Name") val name: String = "UTV Android Media3",
    @Json(name = "MaxStreamingBitrate") val maxStreamingBitrate: Long = 80_000_000L,
    @Json(name = "MaxStaticBitrate") val maxStaticBitrate: Long = 100_000_000L,
    @Json(name = "DirectPlayProfiles") val directPlayProfiles: List<JellyfinDirectPlayProfileDto>,
    @Json(name = "TranscodingProfiles") val transcodingProfiles: List<JellyfinTranscodingProfileDto>,
    @Json(name = "SubtitleProfiles") val subtitleProfiles: List<JellyfinSubtitleProfileDto>,
)

data class JellyfinDirectPlayProfileDto(
    @Json(name = "Container") val container: String,
    @Json(name = "Type") val type: String = "Video",
    @Json(name = "VideoCodec") val videoCodec: String,
    @Json(name = "AudioCodec") val audioCodec: String,
)

data class JellyfinTranscodingProfileDto(
    @Json(name = "Container") val container: String,
    @Json(name = "Type") val type: String = "Video",
    @Json(name = "VideoCodec") val videoCodec: String,
    @Json(name = "AudioCodec") val audioCodec: String,
    @Json(name = "Protocol") val protocol: String,
    @Json(name = "Context") val context: String = "Streaming",
    @Json(name = "MaxAudioChannels") val maxAudioChannels: String = "6",
    @Json(name = "SegmentLength") val segmentLength: Int = 6,
    @Json(name = "MinSegments") val minSegments: Int = 1,
    @Json(name = "BreakOnNonKeyFrames") val breakOnNonKeyFrames: Boolean = true,
)

data class JellyfinSubtitleProfileDto(
    @Json(name = "Format") val format: String,
    @Json(name = "Method") val method: String, // External, Embed, Encode, Hls
)

data class JellyfinPlaybackInfoResponseDto(
    @Json(name = "MediaSources") val mediaSources: List<JellyfinMediaSourceDto> = emptyList(),
    @Json(name = "PlaySessionId") val playSessionId: String? = null,
    @Json(name = "ErrorCode") val errorCode: String? = null,
)

data class JellyfinMediaSourceDto(
    @Json(name = "Id") val id: String? = null,
    @Json(name = "Name") val name: String? = null,
    @Json(name = "Container") val container: String? = null,
    @Json(name = "Protocol") val protocol: String? = null,
    @Json(name = "RunTimeTicks") val runTimeTicks: Long? = null,
    @Json(name = "Bitrate") val bitrate: Int? = null,
    @Json(name = "SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @Json(name = "SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @Json(name = "SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @Json(name = "DirectStreamUrl") val directStreamUrl: String? = null,
    @Json(name = "TranscodingUrl") val transcodingUrl: String? = null,
    @Json(name = "TranscodingSubProtocol") val transcodingSubProtocol: String? = null,
    @Json(name = "TranscodingContainer") val transcodingContainer: String? = null,
    @Json(name = "ETag") val eTag: String? = null,
    @Json(name = "MediaStreams") val mediaStreams: List<JellyfinMediaStreamDto> = emptyList(),
)

data class JellyfinMediaStreamDto(
    @Json(name = "Index") val index: Int = 0,
    @Json(name = "Type") val type: String? = null, // Video, Audio, Subtitle
    @Json(name = "Codec") val codec: String? = null,
    @Json(name = "Language") val language: String? = null,
    @Json(name = "DisplayTitle") val displayTitle: String? = null,
    @Json(name = "Title") val title: String? = null,
    @Json(name = "Width") val width: Int? = null,
    @Json(name = "Height") val height: Int? = null,
    @Json(name = "IsDefault") val isDefault: Boolean = false,
    @Json(name = "IsExternal") val isExternal: Boolean = false,
    @Json(name = "SupportsExternalStream") val supportsExternalStream: Boolean = false,
    @Json(name = "DeliveryMethod") val deliveryMethod: String? = null,
    @Json(name = "DeliveryUrl") val deliveryUrl: String? = null,
)

// Playback Session Progress Reporting DTOs
data class JellyfinPlaybackStartDto(
    @Json(name = "ItemId") val itemId: String,
    @Json(name = "MediaSourceId") val mediaSourceId: String,
    @Json(name = "PlaySessionId") val playSessionId: String,
    @Json(name = "PlayMethod") val playMethod: String,
    @Json(name = "PositionTicks") val positionTicks: Long,
    @Json(name = "CanSeek") val canSeek: Boolean = true,
    @Json(name = "IsPaused") val isPaused: Boolean = false,
)

data class JellyfinPlaybackProgressDto(
    @Json(name = "ItemId") val itemId: String,
    @Json(name = "MediaSourceId") val mediaSourceId: String,
    @Json(name = "PlaySessionId") val playSessionId: String,
    @Json(name = "PlayMethod") val playMethod: String,
    @Json(name = "PositionTicks") val positionTicks: Long,
    @Json(name = "CanSeek") val canSeek: Boolean = true,
    @Json(name = "IsPaused") val isPaused: Boolean = false,
    @Json(name = "EventName") val eventName: String = "timeupdate",
)

data class JellyfinPlaybackStopDto(
    @Json(name = "ItemId") val itemId: String,
    @Json(name = "MediaSourceId") val mediaSourceId: String,
    @Json(name = "PlaySessionId") val playSessionId: String,
    @Json(name = "PositionTicks") val positionTicks: Long,
)
