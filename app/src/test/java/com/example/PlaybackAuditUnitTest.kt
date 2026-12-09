package com.example

import com.example.data.jellyfin.JellyfinApi
import com.example.data.jellyfin.JellyfinAuthRequestDto
import com.example.data.jellyfin.JellyfinAuthResponseDto
import com.example.data.jellyfin.JellyfinBaseItemDto
import com.example.data.jellyfin.JellyfinItemsResultDto
import com.example.data.jellyfin.JellyfinMediaSourceDto
import com.example.data.jellyfin.JellyfinMediaStreamDto
import com.example.data.jellyfin.JellyfinPlaybackInfoRequestDto
import com.example.data.jellyfin.JellyfinPlaybackInfoResponseDto
import com.example.data.jellyfin.JellyfinPlaybackProgressDto
import com.example.data.jellyfin.JellyfinPlaybackStartDto
import com.example.data.jellyfin.JellyfinPlaybackStopDto
import com.example.data.jellyfin.JellyfinPublicInfoDto
import com.example.data.jellyfin.JellyfinRepository
import com.example.data.jellyfin.JellyfinSession
import com.example.data.jellyfin.JellyfinSessionStore
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.NasaVideoProvider
import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.StreamPreflightValidator
import com.example.data.provider.StreamResolver
import com.example.data.provider.TvMazeMetadataProvider
import com.example.data.remote.ArchiveDocDto
import com.example.data.remote.ArchiveDocsContainer
import com.example.data.remote.ArchiveFileDto
import com.example.data.remote.ArchiveMetadataResponse
import com.example.data.remote.ArchiveSearchResponse
import com.example.data.remote.InternetArchiveApi
import com.example.data.remote.NasaAssetCollectionDto
import com.example.data.remote.NasaAssetHrefDto
import com.example.data.remote.NasaAssetResponse
import com.example.data.remote.NasaCollectionDto
import com.example.data.remote.NasaSearchResponse
import com.example.data.remote.NasaVideoApi
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.StreamFormat
import com.example.domain.provider.StreamUrlValidator
import com.example.player.DeviceCodecProfile
import com.example.player.PlaybackDiagnosticsSnapshot
import com.example.player.PlaybackFailoverTracker
import com.example.player.PlaybackLogRedactor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class PlaybackAuditUnitTest {

    @Test
    fun streamUrlValidator_sanitizesSpacesAndDetectsAllContainerFormats() {
        val rawNasaUrl = "https://images-assets.nasa.gov/video/NHQ_2024/Earth From Space~large.mp4"
        assertTrue(StreamUrlValidator.isValidPlayableUrl(rawNasaUrl))
        assertEquals(
            "https://images-assets.nasa.gov/video/NHQ_2024/Earth%20From%20Space~large.mp4",
            StreamUrlValidator.sanitizeUrl(rawNasaUrl),
        )

        assertEquals(StreamFormat.HLS, StreamUrlValidator.detectFormat("https://jf.example.com/Videos/1/master.m3u8?PlaySessionId=abc"))
        assertEquals(StreamFormat.DASH, StreamUrlValidator.detectFormat("https://cdn.example.com/stream.mpd"))
        assertEquals(StreamFormat.MKV, StreamUrlValidator.detectFormat("https://jf.example.com/Videos/1/stream.mkv?Static=true"))
        assertEquals(StreamFormat.WEBM, StreamUrlValidator.detectFormat("https://cdn.example.com/clip.webm"))
        assertEquals(StreamFormat.MPEG_TS, StreamUrlValidator.detectFormat("https://cdn.example.com/live.ts"))
        assertEquals(StreamFormat.MP4, StreamUrlValidator.detectFormat("https://cdn.example.com/movie.mp4"))
        // Unknown extension without container hint must sniff via AUTO (null mimeType), never force video/mp4
        assertEquals(StreamFormat.AUTO, StreamUrlValidator.detectFormat("https://jf.example.com/Videos/1/stream?MediaSourceId=1"))
        assertNull(StreamFormat.AUTO.mimeType)
        assertFalse(StreamUrlValidator.isValidPlayableUrl("http://insecure.example.com/video.mp4"))
    }

    @Test
    fun playbackFailoverTracker_neverRetriesBrokenSourcesInfinitely() {
        val tracker = PlaybackFailoverTracker(sourceCount = 3)
        assertEquals(0, tracker.activeIndex)

        // Source 0 fails -> moves to 1
        assertEquals(1, tracker.recordFailureAndSelectNext(0, "HTTP 404"))
        assertEquals(setOf(0), tracker.failedIndices)

        // Source 1 fails -> moves to 2
        assertEquals(2, tracker.recordFailureAndSelectNext(1, "Decoder error"))
        assertEquals(setOf(0, 1), tracker.failedIndices)

        // Source 2 fails -> all exhausted, returns null (no loop!)
        assertNull(tracker.recordFailureAndSelectNext(2, "Timeout"))
        assertEquals(setOf(0, 1, 2), tracker.failedIndices)
        assertFalse(tracker.hasUntriedAlternatives())

        // Manual retry of source 1 clears only source 1
        assertTrue(tracker.selectManually(1))
        assertEquals(1, tracker.activeIndex)
        assertEquals(setOf(0, 2), tracker.failedIndices)
    }

    @Test
    fun openCinemaProvider_tearsOfSteelDoesNotPointToBigBuckBunny() = runBlocking {
        val provider = OpenCinemaProvider()
        val items = provider.getAuthorizedOpenCinemaItems()
        assertEquals(5, items.size)

        val tearsOfSteel = items.first { it.id == "open_tears_of_steel" }
        val sources = provider.resolveStreams(tearsOfSteel, null)
        assertEquals(2, sources.size)
        assertTrue(
            "Tears of Steel must not fall back to Big Buck Bunny stream",
            sources.none { it.url.contains("bbb_30fps", ignoreCase = true) },
        )
        assertEquals(StreamFormat.HLS, sources[0].format)
        assertEquals(StreamFormat.DASH, sources[1].format)
    }

    @Test
    fun internetArchiveProvider_excludesRestrictedItemsAndKeepsH264IaDerivations() = runBlocking {
        var capturedQuery = ""
        val fakeApi = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse {
                capturedQuery = query
                return ArchiveSearchResponse(
                    response = ArchiveDocsContainer(
                        numFound = 1,
                        docs = listOf(ArchiveDocDto(identifier = "night_of_living_dead", title = "Night of the Living Dead")),
                    ),
                )
            }

            override suspend fun getItemMetadata(identifier: String): ArchiveMetadataResponse {
                return ArchiveMetadataResponse(
                    server = "ia800100.us.archive.org",
                    dir = "/12/items/$identifier",
                    files = listOf(
                        ArchiveFileDto(name = "thumb_preview.mp4", format = "MPEG4", size = "50000"),
                        ArchiveFileDto(name = "tiny_stub.mp4", format = "MPEG4", size = "120000"),
                        ArchiveFileDto(name = "movie.ia.mp4", format = "h.264 IA", size = "450000000", height = "720"),
                        ArchiveFileDto(name = "movie_legacy.m3u8", format = "HLS", size = "4000"),
                        ArchiveFileDto(name = "captions.vtt", format = "WebVTT", size = "12000"),
                    ),
                )
            }
        }

        val provider = InternetArchiveProvider(fakeApi)
        val movies = provider.fetchFeatureFilms()
        assertTrue("Query must filter out access-restricted items", capturedQuery.contains("NOT access-restricted-item:true"))
        assertEquals(1, movies.size)

        val streams = provider.resolveStreams(movies.first(), null)
        assertTrue("Expected resolved streams including .ia.mp4", streams.isNotEmpty())
        assertEquals(StreamFormat.MP4, streams.first().format)
        assertTrue(streams.first().url.startsWith("https://archive.org/download/night_of_living_dead/movie.ia.mp4"))
        assertTrue(streams.none { it.url.contains("thumb_preview") || it.url.contains("tiny_stub") })
        assertEquals(1, streams.first().subtitles.size)
        // HLS should still be present as fallback after MP4 + direct node mirror
        assertTrue(streams.any { it.format == StreamFormat.HLS })
    }

    @Test
    fun nasaVideoProvider_encodesSpacesAndPrefersWebH264OverOrigMaster() = runBlocking {
        val fakeNasaApi = object : NasaVideoApi {
            override suspend fun searchVideos(query: String, mediaType: String, page: Int): NasaSearchResponse {
                return NasaSearchResponse(collection = NasaCollectionDto())
            }

            override suspend fun getAssetManifest(nasaId: String): NasaAssetResponse {
                return NasaAssetResponse(
                    collection = NasaAssetCollectionDto(
                        items = listOf(
                            NasaAssetHrefDto("http://images-assets.nasa.gov/video/$nasaId/Mars Rover~orig.mp4"),
                            NasaAssetHrefDto("http://images-assets.nasa.gov/video/$nasaId/Mars Rover~medium.mp4"),
                            NasaAssetHrefDto("http://images-assets.nasa.gov/video/$nasaId/Mars Rover~large.mp4"),
                            NasaAssetHrefDto("http://images-assets.nasa.gov/video/$nasaId/Mars Rover.vtt"),
                        ),
                    ),
                )
            }
        }

        val provider = NasaVideoProvider(fakeNasaApi)
        val item = MediaItem(
            id = "nasa_mars_1",
            title = "Mars Rover",
            mediaType = MediaType.MOVIE,
            overview = "NASA documentary",
            releaseYear = 2024,
            durationMinutes = 10,
            rating = null,
            qualityLabel = "HD MP4",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Space"),
            posterArtwork = ArtworkSource.RemoteUrl("https://images-assets.nasa.gov/thumb.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://images-assets.nasa.gov/thumb.jpg"),
            providerId = NasaVideoProvider.PROVIDER_ID,
            providerName = provider.providerName,
            sourceIdentifier = "NHQ_MARS_01",
            licenceLabel = "NASA Public Domain",
        )

        val streams = provider.resolveStreams(item, null)
        assertEquals(3, streams.size)
        assertTrue("First NASA stream should be ~large.mp4 (1080p H.264)", streams[0].url.contains("~large.mp4"))
        assertTrue("Second NASA stream should be ~medium.mp4 (720p H.264)", streams[1].url.contains("~medium.mp4"))
        assertTrue("Last NASA stream should be ~orig.mp4 master fallback", streams[2].url.contains("~orig.mp4"))
        assertTrue("Spaces must be percent-encoded", streams[0].url.contains("Mars%20Rover~large.mp4"))
        assertEquals(1, streams[0].subtitles.size)
        assertTrue(streams[0].subtitles[0].url.startsWith("https://"))
    }

    @Test
    fun jellyfinRepository_respectsHardwareCodecsAndPreservesMkvAndHlsFormats() = runBlocking {
        var capturedRequest: JellyfinPlaybackInfoRequestDto? = null
        val constrainedCodecs = DeviceCodecProfile(
            supportedVideoCodecs = setOf("h264"),
            supportedAudioCodecs = setOf("aac", "mp3"),
            maxVideoWidth = 1920,
            maxVideoHeight = 1080,
        )

        val fakeStore = object : JellyfinSessionStore {
            private var saved: JellyfinSession? = JellyfinSession(
                serverUrl = "https://jf.home.example",
                serverId = "srv1",
                serverName = "Home Jellyfin",
                serverVersion = "10.9.11",
                userId = "u1",
                username = "usman",
                accessToken = "tok123",
                deviceId = "dev1",
            )
            override fun loadSession(): JellyfinSession? = saved
            override fun saveSession(session: JellyfinSession) { saved = session }
            override fun clearSession() { saved = null }
            override fun getOrCreateDeviceId(): String = "dev1"
        }

        val fakeApi = object : JellyfinApi {
            override suspend fun getPublicSystemInfo(): JellyfinPublicInfoDto = JellyfinPublicInfoDto("srv1", "Home Jellyfin", "10.9.11")
            override suspend fun authenticateByName(request: JellyfinAuthRequestDto): JellyfinAuthResponseDto = throw UnsupportedOperationException()
            override suspend fun logout(): Response<Unit> = Response.success(Unit)
            override suspend fun getUserViews(userId: String): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getItems(
                userId: String,
                parentId: String?,
                includeItemTypes: String?,
                recursive: Boolean,
                sortBy: String?,
                sortOrder: String?,
                searchTerm: String?,
                limit: Int,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getResumeItems(
                userId: String,
                limit: Int,
                mediaTypes: String,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getLatestItems(
                userId: String,
                parentId: String?,
                includeItemTypes: String,
                limit: Int,
                fields: String,
                enableUserData: Boolean,
            ): List<JellyfinBaseItemDto> = emptyList()
            override suspend fun getItemDetails(userId: String, itemId: String): JellyfinBaseItemDto = throw UnsupportedOperationException()
            override suspend fun getSeasons(seriesId: String, userId: String, fields: String): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getEpisodes(
                seriesId: String,
                userId: String,
                seasonId: String?,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getPlaybackInfo(itemId: String, userId: String, body: JellyfinPlaybackInfoRequestDto): JellyfinPlaybackInfoResponseDto {
                capturedRequest = body
                return JellyfinPlaybackInfoResponseDto(
                    playSessionId = "ps_1",
                    mediaSources = listOf(
                        JellyfinMediaSourceDto(
                            id = "ms_1",
                            container = "mkv",
                            supportsDirectPlay = true,
                            supportsDirectStream = true,
                            supportsTranscoding = true,
                            transcodingUrl = "/Videos/$itemId/master.m3u8?PlaySessionId=ps_1",
                            transcodingContainer = "mp4",
                            transcodingSubProtocol = "hls",
                            mediaStreams = listOf(
                                JellyfinMediaStreamDto(type = "Video", index = 0, codec = "h264", height = 1080),
                            ),
                        ),
                    ),
                )
            }
            override suspend fun reportPlaybackStart(body: JellyfinPlaybackStartDto): Response<Unit> = Response.success(Unit)
            override suspend fun reportPlaybackProgress(body: JellyfinPlaybackProgressDto): Response<Unit> = Response.success(Unit)
            override suspend fun reportPlaybackStopped(body: JellyfinPlaybackStopDto): Response<Unit> = Response.success(Unit)
        }

        val repo = JellyfinRepository(
            sessionStore = fakeStore,
            apiFactory = { _, _ -> fakeApi },
            deviceNameProvider = { "Test Android TV" },
            codecProfileProvider = { constrainedCodecs },
        )

        val item = MediaItem(
            id = "jf_item_99",
            title = "Home Movie",
            mediaType = MediaType.MOVIE,
            overview = "Test",
            releaseYear = 2025,
            durationMinutes = 90,
            rating = null,
            qualityLabel = "1080p",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Drama"),
            posterArtwork = ArtworkSource.RemoteUrl("https://jf.home.example/Items/item_99/Images/Primary"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://jf.home.example/Items/item_99/Images/Backdrop"),
            providerId = JellyfinRepository.PROVIDER_ID,
            providerName = "Home Jellyfin",
            sourceIdentifier = "item_99",
            licenceLabel = "Personal Jellyfin Server",
        )

        val resolved = repo.resolvePlayback(item).getOrThrow()
        val sentProfile = capturedRequest!!.deviceProfile
        // Must NOT advertise unsupported HEVC/AV1/DTS when device only supports H.264/AAC
        assertEquals("h264", sentProfile.directPlayProfiles.first().videoCodec)
        assertEquals("aac,mp3", sentProfile.directPlayProfiles.first().audioCodec)

        // Direct Play MKV must preserve MKV format (video/x-matroska), NOT video/mp4!
        assertEquals(2, resolved.sources.size)
        assertEquals(StreamFormat.MKV, resolved.sources[0].format)
        assertEquals("video/x-matroska", resolved.sources[0].format.mimeType)
        assertEquals(StreamFormat.HLS, resolved.sources[1].format)
        assertEquals("application/x-mpegURL", resolved.sources[1].format.mimeType)
        assertTrue(resolved.sources[0].httpHeaders["Authorization"]?.contains("tok123") == true)
    }

    @Test
    fun jellyfinUrlValidator_handlesSubpathReverseProxyWithoutDuplicationAndBlocksProtocolRelative() {
        val base = "https://home.example.com:8920/jellyfin"
        assertEquals(
            "https://home.example.com:8920/jellyfin/Videos/1/master.m3u8?PlaySessionId=abc",
            com.example.data.jellyfin.JellyfinUrlValidator.resolveServerRelativeUrl(
                base,
                "/jellyfin/Videos/1/master.m3u8?PlaySessionId=abc",
            ),
        )
        assertEquals(
            "https://home.example.com:8920/jellyfin/Videos/1/master.m3u8",
            com.example.data.jellyfin.JellyfinUrlValidator.resolveServerRelativeUrl(
                base,
                "/Videos/1/master.m3u8",
            ),
        )
        assertNull(
            com.example.data.jellyfin.JellyfinUrlValidator.resolveServerRelativeUrl(
                base,
                "//evil.example.net/steal.m3u8",
            ),
        )
    }

    @Test
    fun jellyfinRepository_filtersBitmapAndEmbeddedOnlySubtitlesWhilePreservingExternalVtt() = runBlocking {
        val fakeStore = object : JellyfinSessionStore {
            private var saved: JellyfinSession? = JellyfinSession(
                serverUrl = "https://jf.home.example/jellyfin",
                serverId = "srv1",
                serverName = "Home Jellyfin",
                serverVersion = "10.10.3",
                userId = "u1",
                username = "usman",
                accessToken = "tok123",
                deviceId = "dev1",
            )
            override fun loadSession(): JellyfinSession? = saved
            override fun saveSession(session: JellyfinSession) { saved = session }
            override fun clearSession() { saved = null }
            override fun getOrCreateDeviceId(): String = "dev1"
        }

        val fakeApi = object : JellyfinApi {
            override suspend fun getPublicSystemInfo(): JellyfinPublicInfoDto = JellyfinPublicInfoDto("srv1", "Home Jellyfin", "10.10.3")
            override suspend fun authenticateByName(request: JellyfinAuthRequestDto): JellyfinAuthResponseDto = throw UnsupportedOperationException()
            override suspend fun logout(): Response<Unit> = Response.success(Unit)
            override suspend fun getUserViews(userId: String): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getItems(
                userId: String,
                parentId: String?,
                includeItemTypes: String?,
                recursive: Boolean,
                sortBy: String?,
                sortOrder: String?,
                searchTerm: String?,
                limit: Int,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getResumeItems(
                userId: String,
                limit: Int,
                mediaTypes: String,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getLatestItems(
                userId: String,
                parentId: String?,
                includeItemTypes: String,
                limit: Int,
                fields: String,
                enableUserData: Boolean,
            ): List<JellyfinBaseItemDto> = emptyList()
            override suspend fun getItemDetails(userId: String, itemId: String): JellyfinBaseItemDto = throw UnsupportedOperationException()
            override suspend fun getSeasons(seriesId: String, userId: String, fields: String): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getEpisodes(
                seriesId: String,
                userId: String,
                seasonId: String?,
                fields: String,
                enableUserData: Boolean,
            ): JellyfinItemsResultDto = JellyfinItemsResultDto()
            override suspend fun getPlaybackInfo(itemId: String, userId: String, body: JellyfinPlaybackInfoRequestDto): JellyfinPlaybackInfoResponseDto {
                return JellyfinPlaybackInfoResponseDto(
                    playSessionId = "ps_sub",
                    mediaSources = listOf(
                        JellyfinMediaSourceDto(
                            id = "ms_sub",
                            container = "mkv",
                            supportsDirectPlay = true,
                            supportsTranscoding = true,
                            transcodingUrl = "/jellyfin/Videos/$itemId/master.m3u8?PlaySessionId=ps_sub",
                            transcodingSubProtocol = "hls",
                            mediaStreams = listOf(
                                JellyfinMediaStreamDto(index = 0, type = "Video", codec = "h264", height = 1080),
                                // Bitmap PGS subtitle (must be excluded from external .vtt sidecars)
                                JellyfinMediaStreamDto(index = 2, type = "Subtitle", codec = "pgssub", language = "eng", isExternal = true, deliveryMethod = "External"),
                                // Embedded MKV SRT without external delivery (decoded natively by ExoPlayer; must not duplicate)
                                JellyfinMediaStreamDto(index = 3, type = "Subtitle", codec = "subrip", language = "eng", isExternal = false, deliveryMethod = "Embed"),
                                // External WebVTT subtitle with subpath deliveryUrl (must be preserved cleanly)
                                JellyfinMediaStreamDto(
                                    index = 4,
                                    type = "Subtitle",
                                    codec = "vtt",
                                    language = "eng",
                                    displayTitle = "English (External)",
                                    isExternal = true,
                                    deliveryMethod = "External",
                                    deliveryUrl = "/jellyfin/Videos/$itemId/ms_sub/Subtitles/4/Stream.vtt",
                                ),
                            ),
                        ),
                    ),
                )
            }
            override suspend fun reportPlaybackStart(body: JellyfinPlaybackStartDto): Response<Unit> = Response.success(Unit)
            override suspend fun reportPlaybackProgress(body: JellyfinPlaybackProgressDto): Response<Unit> = Response.success(Unit)
            override suspend fun reportPlaybackStopped(body: JellyfinPlaybackStopDto): Response<Unit> = Response.success(Unit)
        }

        val repo = JellyfinRepository(
            sessionStore = fakeStore,
            apiFactory = { _, _ -> fakeApi },
            deviceNameProvider = { "Test Phone" },
        )
        val item = MediaItem(
            id = "jf_sub_1",
            title = "Subtitle Test",
            mediaType = MediaType.MOVIE,
            overview = "Test",
            releaseYear = 2025,
            durationMinutes = 90,
            rating = null,
            qualityLabel = "1080p",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = emptyList(),
            posterArtwork = ArtworkSource.RemoteUrl("https://jf.home.example/jellyfin/Items/sub_1/Images/Primary"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://jf.home.example/jellyfin/Items/sub_1/Images/Backdrop"),
            providerId = JellyfinRepository.PROVIDER_ID,
            providerName = "Home Jellyfin",
            sourceIdentifier = "sub_1",
            licenceLabel = "Personal Jellyfin Server",
        )

        val resolved = repo.resolvePlayback(item).getOrThrow()
        assertEquals(1, resolved.sources[0].subtitles.size)
        assertEquals(
            "https://jf.home.example/jellyfin/Videos/sub_1/ms_sub/Subtitles/4/Stream.vtt",
            resolved.sources[0].subtitles[0].url,
        )
        assertEquals(
            "https://jf.home.example/jellyfin/Videos/sub_1/master.m3u8?PlaySessionId=ps_sub",
            resolved.sources[1].url,
        )
    }

    @Test
    fun playbackLogRedactor_stripsCredentialsTokensAndAuthHeaders() {
        val rawUrl = "https://user:superSecretPass@jf.example.com:8920/Videos/99/master.m3u8?api_key=abc123&PlaySessionId=ps1&token=xyz999"
        val redacted = PlaybackLogRedactor.redactUrl(rawUrl)
        assertFalse("Password must be redacted", redacted.contains("superSecretPass"))
        assertFalse("API key must be redacted", redacted.contains("abc123"))
        assertFalse("Token must be redacted", redacted.contains("xyz999"))
        assertTrue("Non-secret PlaySessionId stays intact", redacted.contains("PlaySessionId=ps1"))
        assertTrue(redacted.contains("REDACTED@"))

        val headerLeak = "Authorization: MediaBrowser Client=\"UTV\", Token=\"secretTok123\"\nX-Emby-Token: anotherSecret"
        val redactedText = PlaybackLogRedactor.redactFreeText(headerLeak)
        assertFalse(redactedText.contains("secretTok123"))
        assertFalse(redactedText.contains("anotherSecret"))

        val report = PlaybackDiagnosticsSnapshot(
            contentTitle = "Sintel",
            providerName = "Open Cinema",
            providerId = OpenCinemaProvider.PROVIDER_ID,
            selectedSourceLabel = "Open Cinema • 1080p",
            selectedFormat = "HLS",
            redactedUrl = rawUrl,
            httpStatusCode = 200,
            responseContentType = "application/vnd.apple.mpegurl",
            exoPlayerState = "READY",
            videoWidth = 1920,
            videoHeight = 1080,
            aspectRatioLabel = PlaybackDiagnosticsSnapshot.formatAspectRatio(1920, 1080),
            firstFrameRenderMs = 420L,
            surfaceType = "TextureView (Phone)",
            recentEvents = listOf("Authorization: Bearer topSecretValue"),
        ).formatExportableReport("Android Phone")
        assertFalse(report.contains("superSecretPass"))
        assertFalse(report.contains("topSecretValue"))
        assertTrue(report.contains("1920x1080 (16:9)"))
        assertEquals("9:16", PlaybackDiagnosticsSnapshot.formatAspectRatio(1080, 1920))
        assertEquals("4:3", PlaybackDiagnosticsSnapshot.formatAspectRatio(1440, 1080))
    }

    @Test
    fun streamPreflightValidator_detectsNonMediaHtmlAndRefinesFormat() {
        assertTrue(StreamPreflightValidator.isNonMediaContentType("text/html; charset=utf-8"))
        assertTrue(StreamPreflightValidator.isNonMediaContentType("image/jpeg"))
        assertTrue(StreamPreflightValidator.isNonMediaContentType("application/json"))
        assertFalse(StreamPreflightValidator.isNonMediaContentType("video/mp4"))
        assertFalse(StreamPreflightValidator.isNonMediaContentType("application/vnd.apple.mpegurl"))
        assertFalse(StreamPreflightValidator.isNonMediaContentType("application/dash+xml"))

        assertEquals(StreamFormat.HLS, StreamPreflightValidator.refineFormatFromContentType(StreamFormat.AUTO, "application/vnd.apple.mpegurl", "https://cdn.example.com/live"))
        assertEquals(StreamFormat.DASH, StreamPreflightValidator.refineFormatFromContentType(StreamFormat.AUTO, "application/dash+xml", "https://cdn.example.com/live"))
        assertEquals(StreamFormat.MKV, StreamPreflightValidator.refineFormatFromContentType(StreamFormat.AUTO, "video/x-matroska", "https://cdn.example.com/movie"))
        assertEquals(StreamFormat.MP4, StreamPreflightValidator.refineFormatFromContentType(StreamFormat.AUTO, "video/mp4", "https://cdn.example.com/movie"))
    }

    @Test
    fun internetArchiveProvider_excludesDarkAndPrivateFilesAndStreamResolverBlocksTvMaze() = runBlocking {
        val fakeApi = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse = ArchiveSearchResponse()

            override suspend fun getItemMetadata(identifier: String): ArchiveMetadataResponse {
                return if (identifier == "dark_item") {
                    ArchiveMetadataResponse(
                        isDark = true,
                        files = listOf(ArchiveFileDto(name = "movie.mp4", format = "MPEG4", size = "200000000")),
                    )
                } else {
                    ArchiveMetadataResponse(
                        server = "ia800100.us.archive.org",
                        dir = "/1/items/$identifier",
                        files = listOf(
                            ArchiveFileDto(name = "private_file.mp4", format = "MPEG4", size = "200000000", private = "true"),
                            ArchiveFileDto(name = "public_file.mp4", format = "MPEG4", size = "250000000", height = "720"),
                        ),
                    )
                }
            }
        }
        val provider = InternetArchiveProvider(fakeApi)
        val darkItem = MediaItem(
            id = "ia_dark",
            title = "Dark Archive",
            mediaType = MediaType.MOVIE,
            overview = "",
            releaseYear = 1950,
            durationMinutes = 80,
            rating = null,
            qualityLabel = "Archive",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = emptyList(),
            posterArtwork = ArtworkSource.RemoteUrl("https://archive.org/services/img/dark_item"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://archive.org/services/img/dark_item"),
            providerId = InternetArchiveProvider.PROVIDER_ID,
            providerName = provider.providerName,
            sourceIdentifier = "dark_item",
            licenceLabel = "Public Domain",
        )
        assertTrue("Dark Internet Archive items must return 0 streams", provider.resolveStreams(darkItem, null).isEmpty())

        val mixedItem = darkItem.copy(id = "ia_mixed", sourceIdentifier = "mixed_item")
        val resolved = provider.resolveStreams(mixedItem, null)
        assertTrue(resolved.isNotEmpty())
        assertTrue("Private files must be excluded", resolved.none { it.url.contains("private_file.mp4") })

        val tvMazeItem = darkItem.copy(
            id = "tvmaze_1",
            providerId = TvMazeMetadataProvider.PROVIDER_ID,
            hasDirectPlayableStream = false,
        )
        val resolver = StreamResolver(listOf(OpenCinemaProvider(), provider))
        assertTrue("Metadata-only TVmaze items must never resolve fake/fuzzy streams", resolver.resolvePlayableStreams(tvMazeItem, null).isEmpty())
    }
}
