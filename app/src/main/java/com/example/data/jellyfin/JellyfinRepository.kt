package com.example.data.jellyfin

import android.os.Build
import com.example.data.remote.UtvNetworkClient
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.Episode
import com.example.domain.model.ExternalSubtitle
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.Season
import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import com.example.domain.provider.StreamUrlValidator
import com.example.player.DeviceCodecProfile
import com.example.player.HardwareCodecCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class JellyfinResolvedPlayback(
    val sources: List<StreamSource>,
    val context: JellyfinPlaybackContext,
    val resumePositionMs: Long,
)

/**
 * Complete Jellyfin client repository powering both Android TV and Android Phone interfaces.
 *
 * Implements the official Jellyfin REST API:
 * - Server reachability check via GET /System/Info/Public
 * - Authentication via POST /Users/AuthenticateByName (never persists user password)
 * - Authenticated libraries, movies, TV shows, Continue Watching, Recently Added, and search
 * - Full TV seasons & episodes with server-side watch progress ticks
 * - Native Media3 playback via POST /Items/{id}/PlaybackInfo (Direct Play, Direct Stream, HLS Transcode)
 * - Playback session reporting (/Sessions/Playing, /Sessions/Playing/Progress, /Sessions/Playing/Stopped)
 */
class JellyfinRepository(
    private val sessionStore: JellyfinSessionStore,
    private val apiFactory: (baseUrl: String, authHeader: String) -> JellyfinApi = ::defaultApiFactory,
    private val deviceNameProvider: () -> String = ::defaultDeviceName,
    private val codecProfileProvider: () -> DeviceCodecProfile = HardwareCodecCapabilities::detect,
) {
    @Volatile
    private var activeSession: JellyfinSession? = sessionStore.loadSession()

    @Volatile
    private var cachedApi: JellyfinApi? = null

    @Volatile
    private var cachedApiKey: String? = null

    fun currentSession(): JellyfinSession? = activeSession

    fun isConnected(): Boolean = activeSession != null

    /**
     * Validates server URL (HTTPS) and probes GET /System/Info/Public before sign-in.
     */
    suspend fun testServerConnection(rawServerUrl: String): Result<JellyfinPublicServerInfo> = withContext(Dispatchers.IO) {
        val validatedUrl = JellyfinUrlValidator.normalizeAndValidateServerUrl(rawServerUrl)
            .getOrElse { return@withContext Result.failure(it) }

        val authHeader = JellyfinUrlValidator.buildAuthorizationHeader(
            deviceName = deviceNameProvider(),
            deviceId = sessionStore.getOrCreateDeviceId(),
            accessToken = null,
        )
        val api = apiFactory(validatedUrl, authHeader)

        runJellyfinCall {
            val info = api.getPublicSystemInfo()
            JellyfinPublicServerInfo(
                serverId = info.id.orEmpty(),
                serverName = info.serverName?.ifBlank { "Jellyfin Server" } ?: "Jellyfin Server",
                version = info.version.orEmpty(),
                baseUrl = validatedUrl,
            )
        }
    }

    /**
     * Authenticates a Jellyfin user via POST /Users/AuthenticateByName and stores the resulting
     * AccessToken inside encrypted Android Keystore storage. User password is never stored.
     */
    suspend fun signIn(
        rawServerUrl: String,
        username: String,
        password: String,
    ): Result<JellyfinSession> = withContext(Dispatchers.IO) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank()) {
            return@withContext Result.failure(JellyfinApiException.Unauthorized("Enter your Jellyfin username."))
        }
        val validatedUrl = JellyfinUrlValidator.normalizeAndValidateServerUrl(rawServerUrl)
            .getOrElse { return@withContext Result.failure(it) }

        val deviceId = sessionStore.getOrCreateDeviceId()
        val unauthHeader = JellyfinUrlValidator.buildAuthorizationHeader(
            deviceName = deviceNameProvider(),
            deviceId = deviceId,
            accessToken = null,
        )
        val unauthApi = apiFactory(validatedUrl, unauthHeader)

        runJellyfinCall {
            val publicInfo = runCatching { unauthApi.getPublicSystemInfo() }.getOrNull()
            val authResponse = unauthApi.authenticateByName(
                JellyfinAuthRequestDto(
                    username = cleanUser,
                    password = password,
                ),
            )
            val token = authResponse.accessToken?.takeIf { it.isNotBlank() }
                ?: throw JellyfinApiException.Unauthorized("Authentication failed: server did not return an access token.")
            val userId = authResponse.user?.id?.takeIf { it.isNotBlank() }
                ?: throw JellyfinApiException.Unauthorized("Authentication failed: server did not return a user ID.")

            val session = JellyfinSession(
                serverUrl = validatedUrl,
                serverId = authResponse.serverId ?: publicInfo?.id.orEmpty(),
                serverName = publicInfo?.serverName?.ifBlank { "Jellyfin Server" } ?: "Jellyfin Server",
                serverVersion = publicInfo?.version.orEmpty(),
                userId = userId,
                username = authResponse.user.name?.ifBlank { cleanUser } ?: cleanUser,
                accessToken = token,
                deviceId = deviceId,
            )
            sessionStore.saveSession(session)
            activeSession = session
            cachedApi = null
            cachedApiKey = null
            session
        }
    }

    /**
     * Revokes the Jellyfin session best-effort on the server and clears encrypted storage locally.
     */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        val session = activeSession
        if (session != null) {
            runCatching { getAuthenticatedApi(session).logout() }
        }
        sessionStore.clearSession()
        activeSession = null
        cachedApi = null
        cachedApiKey = null
    }

    /**
     * Loads the full Jellyfin dashboard concurrently:
     * - Available user libraries (/Users/{userId}/Views)
     * - Continue Watching (/Users/{userId}/Items/Resume)
     * - Recently Added (/Users/{userId}/Items/Latest)
     * - Movies & TV Shows (/Users/{userId}/Items)
     */
    suspend fun loadDashboard(parentLibraryId: String? = null): Result<JellyfinDashboardBundle> = withContext(Dispatchers.IO) {
        val session = activeSession
            ?: return@withContext Result.failure(JellyfinApiException.Unauthorized("No Jellyfin server is connected."))
        val api = getAuthenticatedApi(session)
        val headers = authHeadersFor(session)

        runJellyfinCall {
            coroutineScope {
                val viewsDeferred = async { api.getUserViews(session.userId) }
                val resumeDeferred = async { api.getResumeItems(session.userId, limit = 18) }
                val latestDeferred = async {
                    api.getLatestItems(
                        userId = session.userId,
                        parentId = parentLibraryId,
                        limit = 20,
                    )
                }
                val moviesDeferred = async {
                    api.getItems(
                        userId = session.userId,
                        parentId = parentLibraryId,
                        includeItemTypes = "Movie",
                        sortBy = "DateCreated,SortName",
                        sortOrder = "Descending",
                        limit = 40,
                    )
                }
                val showsDeferred = async {
                    api.getItems(
                        userId = session.userId,
                        parentId = parentLibraryId,
                        includeItemTypes = "Series",
                        sortBy = "SortName",
                        sortOrder = "Ascending",
                        limit = 40,
                    )
                }

                val libraries = viewsDeferred.await().items
                    .filter { dto ->
                        val cType = dto.collectionType?.lowercase()
                        cType == null || cType in setOf("movies", "tvshows", "mixed", "homevideos", "boxsets")
                    }
                    .map { dto ->
                        JellyfinLibrary(
                            id = dto.id,
                            name = dto.name ?: "Library",
                            collectionType = dto.collectionType,
                        )
                    }

                val continueWatching = resumeDeferred.await().items.map { dto ->
                    dto.toContinueWatchingEntry(session, headers)
                }
                val recentlyAdded = latestDeferred.await()
                    .filter { it.type.equals("Movie", true) || it.type.equals("Series", true) }
                    .map { it.toMediaItem(session, headers) }
                val movies = moviesDeferred.await().items.map { it.toMediaItem(session, headers) }
                val tvShows = showsDeferred.await().items.map { it.toMediaItem(session, headers) }

                JellyfinDashboardBundle(
                    libraries = libraries,
                    continueWatching = continueWatching,
                    recentlyAdded = recentlyAdded,
                    movies = movies,
                    tvShows = tvShows,
                )
            }
        }
    }

    /**
     * Searches the connected Jellyfin server for movies and TV shows.
     */
    suspend fun searchLibrary(query: String): Result<List<MediaItem>> = withContext(Dispatchers.IO) {
        val session = activeSession
            ?: return@withContext Result.failure(JellyfinApiException.Unauthorized("No Jellyfin server is connected."))
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext Result.success(emptyList())
        val api = getAuthenticatedApi(session)
        val headers = authHeadersFor(session)

        runJellyfinCall {
            val response = api.getItems(
                userId = session.userId,
                includeItemTypes = "Movie,Series",
                searchTerm = trimmed,
                limit = 36,
            )
            response.items.map { it.toMediaItem(session, headers) }
        }
    }

    /**
     * Fetches rich metadata (cast, director, genres, resume ticks) and—for TV shows—
     * all seasons and episodes with Jellyfin server watch progress.
     */
    suspend fun fetchItemDetails(item: MediaItem): Result<MediaItem> = withContext(Dispatchers.IO) {
        val session = activeSession
            ?: return@withContext Result.failure(JellyfinApiException.Unauthorized("No Jellyfin server is connected."))
        val api = getAuthenticatedApi(session)
        val headers = authHeadersFor(session)
        val jellyfinId = item.sourceIdentifier

        runJellyfinCall {
            val detailsDto = api.getItemDetails(session.userId, jellyfinId)
            val baseEnriched = detailsDto.toMediaItem(session, headers)

            if (baseEnriched.mediaType == MediaType.TV_SERIES) {
                val seasonsResponse = api.getSeasons(seriesId = jellyfinId, userId = session.userId)
                val episodesResponse = api.getEpisodes(seriesId = jellyfinId, userId = session.userId)
                val episodesBySeason = episodesResponse.items.groupBy { it.parentIndexNumber ?: 1 }

                val seasons = if (seasonsResponse.items.isNotEmpty()) {
                    seasonsResponse.items.mapNotNull { seasonDto ->
                        val sNum = seasonDto.indexNumber ?: return@mapNotNull null
                        val eps = episodesBySeason[sNum].orEmpty()
                            .sortedBy { it.indexNumber ?: Int.MAX_VALUE }
                            .map { it.toEpisode(seriesMediaId = baseEnriched.id, session = session, headers = headers) }
                        if (eps.isEmpty()) return@mapNotNull null
                        Season(
                            seasonNumber = sNum,
                            title = seasonDto.name?.ifBlank { "Season $sNum" } ?: "Season $sNum",
                            episodes = eps,
                        )
                    }.sortedBy { it.seasonNumber }
                } else {
                    episodesBySeason.entries
                        .sortedBy { it.key }
                        .map { (sNum, epDtos) ->
                            Season(
                                seasonNumber = sNum,
                                title = "Season $sNum",
                                episodes = epDtos
                                    .sortedBy { it.indexNumber ?: Int.MAX_VALUE }
                                    .map { it.toEpisode(seriesMediaId = baseEnriched.id, session = session, headers = headers) },
                            )
                        }
                }
                baseEnriched.copy(seasons = seasons)
            } else {
                baseEnriched
            }
        }
    }

    /**
     * Fetches official Jellyfin PlaybackInfo with an Android Media3 DeviceProfile.
     * Prefers Direct Play when supported, falls back to Direct Stream or Jellyfin-authorized
     * HLS transcoding (`TranscodingUrl`), and attaches authenticated external VTT/SRT subtitles.
     */
    suspend fun resolvePlayback(
        mediaItem: MediaItem,
        episode: Episode? = null,
        maxStreamingBitrate: Long = 80_000_000L,
    ): Result<JellyfinResolvedPlayback> = withContext(Dispatchers.IO) {
        val session = activeSession
            ?: return@withContext Result.failure(JellyfinApiException.Unauthorized("No Jellyfin server is connected."))
        val api = getAuthenticatedApi(session)
        val headers = authHeadersFor(session)
        val targetItemId = episode?.sourceIdentifier?.ifBlank { null } ?: mediaItem.sourceIdentifier

        runJellyfinCall {
            val request = JellyfinPlaybackInfoRequestDto(
                userId = session.userId,
                maxStreamingBitrate = maxStreamingBitrate,
                deviceProfile = buildMedia3DeviceProfile(maxStreamingBitrate),
            )
            val playbackInfo = api.getPlaybackInfo(
                itemId = targetItemId,
                userId = session.userId,
                body = request,
            )

            if (!playbackInfo.errorCode.isNullOrBlank() && playbackInfo.mediaSources.isEmpty()) {
                throw JellyfinApiException.ServerError("Jellyfin declined playback (${playbackInfo.errorCode}).")
            }

            val playSessionId = playbackInfo.playSessionId?.ifBlank { null } ?: "utv-${System.currentTimeMillis()}"
            val mediaSource = playbackInfo.mediaSources.firstOrNull()
                ?: throw JellyfinApiException.ServerError("No playable media sources were returned by Jellyfin.")
            val mediaSourceId = mediaSource.id?.ifBlank { null } ?: targetItemId

            val subtitles = extractExternalSubtitles(
                baseUrl = session.serverUrl,
                itemId = targetItemId,
                mediaSource = mediaSource,
            )

            val sources = mutableListOf<StreamSource>()
            var primaryMethod = "DirectPlay"

            // 1. Direct Play (original untouched stream when device profile supports container & codecs)
            if (mediaSource.supportsDirectPlay) {
                val container = mediaSource.container?.substringBefore(',')?.ifBlank { "mp4" } ?: "mp4"
                val directUrl = if (!mediaSource.directStreamUrl.isNullOrBlank()) {
                    JellyfinUrlValidator.resolveServerRelativeUrl(session.serverUrl, mediaSource.directStreamUrl)
                } else {
                    val tagParam = mediaSource.eTag?.let { "&Tag=$it" } ?: ""
                    "${session.serverUrl}/Videos/$targetItemId/stream.$container?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId$tagParam"
                }
                if (directUrl != null) {
                    sources += StreamSource(
                        url = directUrl,
                        format = inferStreamFormat(directUrl, container),
                        providerId = PROVIDER_ID,
                        providerName = session.serverName,
                        qualityLabel = buildQualityLabel(mediaSource, "Direct Play"),
                        licenceLabel = "Personal Jellyfin Server",
                        subtitles = subtitles,
                        httpHeaders = headers,
                        playMethodLabel = "Direct Play",
                    )
                    primaryMethod = "DirectPlay"
                }
            }

            // 2. Direct Stream / Jellyfin-authorized HLS or DASH Transcoding
            val transcodeUrl = mediaSource.transcodingUrl
                ?.let { JellyfinUrlValidator.resolveServerRelativeUrl(session.serverUrl, it) }

            if (transcodeUrl != null && (mediaSource.supportsDirectStream || mediaSource.supportsTranscoding)) {
                val methodLabel = if (mediaSource.supportsDirectStream && !mediaSource.supportsDirectPlay) {
                    "Direct Stream"
                } else {
                    "Transcode"
                }
                if (sources.isEmpty()) {
                    primaryMethod = if (methodLabel == "Direct Stream") "DirectStream" else "Transcode"
                }
                sources += StreamSource(
                    url = transcodeUrl,
                    format = inferStreamFormat(
                        url = transcodeUrl,
                        containerHint = mediaSource.transcodingSubProtocol ?: mediaSource.transcodingContainer,
                    ),
                    providerId = PROVIDER_ID,
                    providerName = session.serverName,
                    qualityLabel = buildQualityLabel(mediaSource, methodLabel),
                    licenceLabel = "Personal Jellyfin Server",
                    subtitles = subtitles,
                    httpHeaders = headers,
                    playMethodLabel = methodLabel,
                )
            } else if (sources.isEmpty() && mediaSource.supportsDirectStream) {
                val fallbackDirectStream =
                    "${session.serverUrl}/Videos/$targetItemId/stream?MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                sources += StreamSource(
                    url = fallbackDirectStream,
                    format = inferStreamFormat(fallbackDirectStream, mediaSource.container),
                    providerId = PROVIDER_ID,
                    providerName = session.serverName,
                    qualityLabel = buildQualityLabel(mediaSource, "Direct Stream"),
                    licenceLabel = "Personal Jellyfin Server",
                    subtitles = subtitles,
                    httpHeaders = headers,
                    playMethodLabel = "Direct Stream",
                )
                primaryMethod = "DirectStream"
            }

            if (sources.isEmpty()) {
                throw JellyfinApiException.ServerError(
                    "Jellyfin did not authorize Direct Play, Direct Stream, or Transcoding for this item. Check user playback permissions.",
                )
            }

            val resumeMs = episode?.resumePositionMs?.takeIf { it > 0L }
                ?: mediaItem.resumePositionMs.takeIf { it > 0L }
                ?: 0L

            JellyfinResolvedPlayback(
                sources = sources,
                context = JellyfinPlaybackContext(
                    itemId = targetItemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    playMethod = primaryMethod,
                ),
                resumePositionMs = resumeMs,
            )
        }
    }

    suspend fun reportPlaybackStart(context: JellyfinPlaybackContext, positionMs: Long) = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        runCatching {
            getAuthenticatedApi(session).reportPlaybackStart(
                JellyfinPlaybackStartDto(
                    itemId = context.itemId,
                    mediaSourceId = context.mediaSourceId,
                    playSessionId = context.playSessionId,
                    playMethod = context.playMethod,
                    positionTicks = JellyfinUrlValidator.millisToTicks(positionMs),
                ),
            )
        }
    }

    suspend fun reportPlaybackProgress(
        context: JellyfinPlaybackContext,
        positionMs: Long,
        isPaused: Boolean,
        eventName: String = "timeupdate",
    ) = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        runCatching {
            getAuthenticatedApi(session).reportPlaybackProgress(
                JellyfinPlaybackProgressDto(
                    itemId = context.itemId,
                    mediaSourceId = context.mediaSourceId,
                    playSessionId = context.playSessionId,
                    playMethod = context.playMethod,
                    positionTicks = JellyfinUrlValidator.millisToTicks(positionMs),
                    isPaused = isPaused,
                    eventName = eventName,
                ),
            )
        }
    }

    suspend fun reportPlaybackStopped(context: JellyfinPlaybackContext, positionMs: Long) = withContext(Dispatchers.IO) {
        val session = activeSession ?: return@withContext
        runCatching {
            getAuthenticatedApi(session).reportPlaybackStopped(
                JellyfinPlaybackStopDto(
                    itemId = context.itemId,
                    mediaSourceId = context.mediaSourceId,
                    playSessionId = context.playSessionId,
                    positionTicks = JellyfinUrlValidator.millisToTicks(positionMs),
                ),
            )
        }
    }

    fun authHeadersFor(session: JellyfinSession): Map<String, String> = mapOf(
        "Authorization" to JellyfinUrlValidator.buildAuthorizationHeader(
            deviceName = deviceNameProvider(),
            deviceId = session.deviceId,
            accessToken = session.accessToken,
        ),
    )

    private fun getAuthenticatedApi(session: JellyfinSession): JellyfinApi {
        val key = "${session.serverUrl}|${session.userId}|${session.accessToken.hashCode()}"
        val existing = cachedApi
        if (existing != null && cachedApiKey == key) return existing

        val authHeader = JellyfinUrlValidator.buildAuthorizationHeader(
            deviceName = deviceNameProvider(),
            deviceId = session.deviceId,
            accessToken = session.accessToken,
        )
        return apiFactory(session.serverUrl, authHeader).also {
            cachedApi = it
            cachedApiKey = key
        }
    }

    private fun extractExternalSubtitles(
        baseUrl: String,
        itemId: String,
        mediaSource: JellyfinMediaSourceDto,
    ): List<ExternalSubtitle> {
        val msId = mediaSource.id ?: itemId
        val bitmapCodecs = setOf(
            "pgssub",
            "hdmv_pgs_subtitle",
            "dvdsub",
            "dvd_subtitle",
            "dvbsub",
            "dvb_subtitle",
            "vobsub",
            "xsub",
        )
        return mediaSource.mediaStreams
            .filter { it.type.equals("Subtitle", ignoreCase = true) }
            .filter { stream ->
                val codec = stream.codec?.lowercase().orEmpty()
                val isBitmap = codec in bitmapCodecs
                val deliveredExternally = stream.isExternal ||
                    stream.deliveryMethod.equals("External", ignoreCase = true) ||
                    !stream.deliveryUrl.isNullOrBlank()
                !isBitmap && deliveredExternally
            }
            .mapNotNull { stream ->
                val url = if (!stream.deliveryUrl.isNullOrBlank()) {
                    JellyfinUrlValidator.resolveServerRelativeUrl(baseUrl, stream.deliveryUrl)
                } else {
                    "${baseUrl.trimEnd('/')}/Videos/$itemId/$msId/Subtitles/${stream.index}/Stream.vtt"
                } ?: return@mapNotNull null

                val mime = if (url.contains(".srt", ignoreCase = true)) {
                    "application/x-subrip"
                } else {
                    "text/vtt"
                }
                ExternalSubtitle(
                    url = url,
                    languageCode = stream.language?.ifBlank { "und" } ?: "und",
                    label = stream.displayTitle?.ifBlank { null }
                        ?: stream.title?.ifBlank { null }
                        ?: stream.language?.uppercase()
                        ?: "Subtitle ${stream.index}",
                    mimeType = mime,
                )
            }
    }

    private fun JellyfinBaseItemDto.toMediaItem(
        session: JellyfinSession,
        headers: Map<String, String>,
    ): MediaItem {
        val isSeries = type.equals("Series", ignoreCase = true)
        val primaryTag = imageTags?.get("Primary")
        val posterUrl = JellyfinUrlValidator.buildPrimaryImageUrl(session.serverUrl, id, primaryTag, maxWidth = 480)

        val backdropUrl = when {
            !backdropImageTags.isNullOrEmpty() ->
                JellyfinUrlValidator.buildBackdropImageUrl(session.serverUrl, id, backdropImageTags.first(), maxWidth = 1280)
            !parentBackdropItemId.isNullOrBlank() && !parentBackdropImageTags.isNullOrEmpty() ->
                JellyfinUrlValidator.buildBackdropImageUrl(session.serverUrl, parentBackdropItemId, parentBackdropImageTags.first(), maxWidth = 1280)
            else -> posterUrl
        }

        val allStreams = mediaSources?.firstOrNull()?.mediaStreams.orEmpty()
        val videoStream = allStreams.firstOrNull { it.type.equals("Video", true) }
        val qualityLabel = when {
            (videoStream?.height ?: 0) >= 2100 -> "4K"
            (videoStream?.height ?: 0) >= 1000 -> "1080p"
            (videoStream?.height ?: 0) >= 700 -> "720p"
            else -> "HD"
        }

        val audioLangs = allStreams
            .filter { it.type.equals("Audio", true) }
            .mapNotNull { stream ->
                com.example.player.PlaybackLanguageManager.normalizeToIso639_2(stream.language)
                    ?: stream.language?.takeIf { it.isNotBlank() }
            }
            .distinct()
        val subtitleLangs = allStreams
            .filter { it.type.equals("Subtitle", true) }
            .mapNotNull { stream ->
                com.example.player.PlaybackLanguageManager.normalizeToIso639_2(stream.language)
                    ?: stream.language?.takeIf { it.isNotBlank() }
            }
            .distinct()

        val inferredPrimaryLang = audioLangs
            .firstNotNullOfOrNull { com.example.player.PlaybackLanguageManager.fromRawLanguageCode(it) }
            ?: AudioLanguage.ENGLISH
        val dubbedLangSet = audioLangs
            .drop(1)
            .mapNotNull { com.example.player.PlaybackLanguageManager.fromRawLanguageCode(it) }
            .toSet()

        val director = people?.firstOrNull { it.type.equals("Director", true) }?.name
        val cast = people.orEmpty()
            .filter { it.type.equals("Actor", true) }
            .mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
            .take(8)

        val resumeMs = JellyfinUrlValidator.ticksToMillis(userData?.playbackPositionTicks)

        return MediaItem(
            id = "jf_$id",
            title = name?.ifBlank { "Untitled" } ?: "Untitled",
            mediaType = if (isSeries) MediaType.TV_SERIES else MediaType.MOVIE,
            overview = overview?.trim().orEmpty().ifBlank { "Available on ${session.serverName}." },
            releaseYear = productionYear ?: premiereDate?.take(4)?.toIntOrNull(),
            durationMinutes = JellyfinUrlValidator.ticksToMinutes(runTimeTicks),
            rating = communityRating?.let { "%.1f".format(it) } ?: officialRating,
            qualityLabel = qualityLabel,
            primaryLanguage = inferredPrimaryLang,
            genres = genres,
            cast = cast,
            directorOrCreator = director,
            posterArtwork = ArtworkSource.RemoteUrl(url = posterUrl, headers = headers),
            backdropArtwork = ArtworkSource.RemoteUrl(url = backdropUrl, headers = headers),
            providerId = PROVIDER_ID,
            providerName = session.serverName,
            sourceIdentifier = id,
            licenceLabel = "Connected Jellyfin Server",
            hasDirectPlayableStream = true,
            resumePositionMs = resumeMs,
            isDubbed = dubbedLangSet.isNotEmpty(),
            dubbedLanguages = dubbedLangSet,
            availableAudioLanguages = audioLangs,
            availableSubtitleLanguages = subtitleLangs,
            releaseDateIso = premiereDate?.take(10),
        )
    }

    private fun JellyfinBaseItemDto.toEpisode(
        seriesMediaId: String,
        session: JellyfinSession,
        headers: Map<String, String>,
    ): Episode {
        val seasonNum = parentIndexNumber ?: 1
        val epNum = indexNumber ?: 1
        val posMs = JellyfinUrlValidator.ticksToMillis(userData?.playbackPositionTicks)
        val durMs = JellyfinUrlValidator.ticksToMillis(runTimeTicks)
        val progress = when {
            userData?.played == true -> 1.0f
            durMs > 0L && posMs > 0L -> (posMs.toFloat() / durMs.toFloat()).coerceIn(0.02f, 0.99f)
            (userData?.playedPercentage ?: 0.0) > 0.0 -> ((userData?.playedPercentage ?: 0.0) / 100.0).toFloat().coerceIn(0.02f, 0.99f)
            else -> null
        }

        val thumbTag = imageTags?.get("Primary")
        val thumbUrl = JellyfinUrlValidator.buildPrimaryImageUrl(session.serverUrl, id, thumbTag, maxWidth = 540)

        return Episode(
            id = "jf_ep_$id",
            seriesId = seriesMediaId,
            seasonNumber = seasonNum,
            episodeNumber = epNum,
            title = name?.ifBlank { "Episode $epNum" } ?: "Episode $epNum",
            overview = overview?.trim().orEmpty(),
            runtimeMinutes = JellyfinUrlValidator.ticksToMinutes(runTimeTicks),
            airDate = premiereDate?.take(10),
            thumbnail = ArtworkSource.RemoteUrl(url = thumbUrl, headers = headers),
            providerId = PROVIDER_ID,
            sourceIdentifier = id,
            watchProgress = progress,
            resumePositionMs = posMs,
        )
    }

    private fun JellyfinBaseItemDto.toContinueWatchingEntry(
        session: JellyfinSession,
        headers: Map<String, String>,
    ): ContinueWatchingEntry {
        val isEpisode = type.equals("Episode", ignoreCase = true)
        val mediaId = if (isEpisode && !seriesId.isNullOrBlank()) "jf_$seriesId" else "jf_$id"
        val displayTitle = if (isEpisode && !seriesName.isNullOrBlank()) seriesName else (name ?: "Untitled")
        val primaryTag = imageTags?.get("Primary")
        val artUrl = when {
            !backdropImageTags.isNullOrEmpty() ->
                JellyfinUrlValidator.buildBackdropImageUrl(session.serverUrl, id, backdropImageTags.first(), maxWidth = 640)
            !parentBackdropItemId.isNullOrBlank() && !parentBackdropImageTags.isNullOrEmpty() ->
                JellyfinUrlValidator.buildBackdropImageUrl(session.serverUrl, parentBackdropItemId, parentBackdropImageTags.first(), maxWidth = 640)
            else ->
                JellyfinUrlValidator.buildPrimaryImageUrl(session.serverUrl, id, primaryTag, maxWidth = 640)
        }

        val posMs = JellyfinUrlValidator.ticksToMillis(userData?.playbackPositionTicks)
        val durMs = JellyfinUrlValidator.ticksToMillis(runTimeTicks)

        return ContinueWatchingEntry(
            contentKey = if (isEpisode) "jf_ep_$id" else "jf_$id",
            mediaId = mediaId,
            mediaType = if (isEpisode) MediaType.TV_SERIES else MediaType.MOVIE,
            title = displayTitle,
            subtitle = if (isEpisode) (name ?: "Episode") else (productionYear?.toString() ?: session.serverName),
            artworkUrl = artUrl,
            artworkHeaders = headers,
            seasonNumber = if (isEpisode) (parentIndexNumber ?: 1) else null,
            episodeNumber = if (isEpisode) (indexNumber ?: 1) else null,
            episodeTitle = if (isEpisode) name else null,
            positionMs = posMs,
            durationMs = durMs,
            providerId = PROVIDER_ID,
            sourceIdentifier = id, // Exact Jellyfin item/episode ID for PlaybackInfo
            streamUrl = null,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private fun buildMedia3DeviceProfile(maxBitrate: Long): JellyfinDeviceProfileDto {
        val caps = codecProfileProvider()
        val mp4Video = caps.jellyfinVideoCodecList(listOf("h264", "hevc", "h265", "vp9", "av1"))
        val mp4Audio = caps.jellyfinAudioCodecList(listOf("aac", "mp3", "ac3", "eac3", "opus", "flac"))
        val mkvVideo = caps.jellyfinVideoCodecList(listOf("h264", "hevc", "h265", "vp8", "vp9", "av1"))
        val mkvAudio = caps.jellyfinAudioCodecList(listOf("aac", "mp3", "ac3", "eac3", "opus", "vorbis", "flac", "dts"))
        val tsVideo = caps.jellyfinVideoCodecList(listOf("h264", "hevc", "mpeg2video"))
        val tsAudio = caps.jellyfinAudioCodecList(listOf("aac", "mp3", "ac3", "eac3"))
        val hlsVideo = caps.jellyfinVideoCodecList(listOf("h264", "hevc"))

        return JellyfinDeviceProfileDto(
            maxStreamingBitrate = maxBitrate,
            directPlayProfiles = listOf(
                JellyfinDirectPlayProfileDto(
                    container = "mp4,m4v,mov",
                    videoCodec = mp4Video,
                    audioCodec = mp4Audio,
                ),
                JellyfinDirectPlayProfileDto(
                    container = "mkv,webm",
                    videoCodec = mkvVideo,
                    audioCodec = mkvAudio,
                ),
                JellyfinDirectPlayProfileDto(
                    container = "ts,mpegts",
                    videoCodec = tsVideo,
                    audioCodec = tsAudio,
                ),
            ),
            transcodingProfiles = listOf(
                JellyfinTranscodingProfileDto(
                    container = "mp4",
                    videoCodec = hlsVideo,
                    audioCodec = "aac,mp3",
                    protocol = "hls",
                ),
                JellyfinTranscodingProfileDto(
                    container = "ts",
                    videoCodec = "h264",
                    audioCodec = "aac,mp3",
                    protocol = "hls",
                ),
            ),
            subtitleProfiles = listOf(
                JellyfinSubtitleProfileDto(format = "vtt", method = "External"),
                JellyfinSubtitleProfileDto(format = "srt", method = "External"),
                JellyfinSubtitleProfileDto(format = "ass", method = "Embed"),
                JellyfinSubtitleProfileDto(format = "ssa", method = "Embed"),
                JellyfinSubtitleProfileDto(format = "subrip", method = "Embed"),
                JellyfinSubtitleProfileDto(format = "pgssub", method = "Embed"),
            ),
        )
    }

    private fun inferStreamFormat(url: String, containerHint: String?): StreamFormat {
        val primaryHint = containerHint?.substringBefore(',')?.trim()
        return StreamUrlValidator.detectFormat(url, primaryHint)
    }

    private fun buildQualityLabel(source: JellyfinMediaSourceDto, playMethod: String): String {
        val height = source.mediaStreams.firstOrNull { it.type.equals("Video", true) }?.height ?: 0
        val res = when {
            height >= 2100 -> "4K"
            height >= 1000 -> "1080p"
            height >= 700 -> "720p"
            height > 0 -> "${height}p"
            else -> "HD"
        }
        return "$res • $playMethod"
    }

    private suspend fun <T> runJellyfinCall(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: JellyfinApiException) {
            Result.failure(e)
        } catch (e: HttpException) {
            val mapped = when (e.code()) {
                401 -> JellyfinApiException.Unauthorized("Invalid credentials or expired Jellyfin session. Please sign in again.")
                403 -> JellyfinApiException.Forbidden("Your Jellyfin account does not have permission for this action.")
                404 -> JellyfinApiException.ServerError("Jellyfin endpoint not found. Verify the server URL and base path.")
                else -> JellyfinApiException.ServerError("Jellyfin server returned HTTP ${e.code()}.")
            }
            Result.failure(mapped)
        } catch (e: SSLException) {
            Result.failure(
                JellyfinApiException.NetworkError(
                    "TLS/HTTPS certificate verification failed. Ensure your Jellyfin server uses a valid HTTPS certificate.",
                    e,
                ),
            )
        } catch (e: UnknownHostException) {
            Result.failure(JellyfinApiException.NetworkError("Server host could not be resolved. Check the URL and network connection.", e))
        } catch (e: SocketTimeoutException) {
            Result.failure(JellyfinApiException.NetworkError("Connection timed out waiting for the Jellyfin server.", e))
        } catch (e: IOException) {
            Result.failure(JellyfinApiException.NetworkError("Could not reach the Jellyfin server. Check connectivity and try again.", e))
        } catch (e: Exception) {
            Result.failure(JellyfinApiException.ServerError(e.localizedMessage ?: "Unexpected Jellyfin client error."))
        }
    }

    companion object {
        const val PROVIDER_ID = "jellyfin"

        private fun defaultDeviceName(): String {
            val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            return "$manufacturer $model".trim().ifBlank { "Android Device" }
        }

        private fun defaultApiFactory(baseUrl: String, authHeader: String): JellyfinApi {
            val authInterceptor = Interceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Authorization", authHeader)
                    .header("Accept", "application/json")
                    .build()
                chain.proceed(req)
            }
            // Note: No HTTP body/header logging interceptor is attached so credentials & tokens are never logged.
            val client = UtvNetworkClient.okHttpClient.newBuilder()
                .addInterceptor(authInterceptor)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build()

            val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            return Retrofit.Builder()
                .baseUrl(normalizedBase)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(UtvNetworkClient.moshi))
                .build()
                .create(JellyfinApi::class.java)
        }
    }
}
