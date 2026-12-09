package com.example

import com.example.data.jellyfin.JellyfinApi
import com.example.data.jellyfin.JellyfinApiException
import com.example.data.jellyfin.JellyfinAuthRequestDto
import com.example.data.jellyfin.JellyfinAuthResponseDto
import com.example.data.jellyfin.JellyfinBaseItemDto
import com.example.data.jellyfin.JellyfinItemsResultDto
import com.example.data.jellyfin.JellyfinMediaSourceDto
import com.example.data.jellyfin.JellyfinMediaStreamDto
import com.example.data.jellyfin.JellyfinPersonDto
import com.example.data.jellyfin.JellyfinPlaybackInfoRequestDto
import com.example.data.jellyfin.JellyfinPlaybackInfoResponseDto
import com.example.data.jellyfin.JellyfinPlaybackProgressDto
import com.example.data.jellyfin.JellyfinPlaybackStartDto
import com.example.data.jellyfin.JellyfinPlaybackStopDto
import com.example.data.jellyfin.JellyfinPublicInfoDto
import com.example.data.jellyfin.JellyfinRepository
import com.example.data.jellyfin.JellyfinSession
import com.example.data.jellyfin.JellyfinSessionStore
import com.example.data.jellyfin.JellyfinUrlValidator
import com.example.data.jellyfin.JellyfinUserDataDto
import com.example.data.jellyfin.JellyfinUserDto
import com.example.domain.model.MediaType
import com.example.domain.model.StreamFormat
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class JellyfinIntegrationUnitTest {

    @Test
    fun urlValidator_enforcesHttpsNormalizesAndPreventsInjection() {
        assertEquals(
            "https://media.example.com",
            JellyfinUrlValidator.normalizeAndValidateServerUrl("media.example.com/").getOrThrow(),
        )
        assertEquals(
            "https://media.example.com:8920/jellyfin",
            JellyfinUrlValidator.normalizeAndValidateServerUrl("https://media.example.com:8920/jellyfin/").getOrThrow(),
        )

        // Rejects insecure HTTP, embedded credentials, query strings, and non-HTTPS schemes
        assertTrue(JellyfinUrlValidator.normalizeAndValidateServerUrl("http://media.example.com").isFailure)
        assertTrue(JellyfinUrlValidator.normalizeAndValidateServerUrl("ftp://media.example.com").isFailure)
        assertTrue(JellyfinUrlValidator.normalizeAndValidateServerUrl("https://user:pass@media.example.com").isFailure)
        assertTrue(JellyfinUrlValidator.normalizeAndValidateServerUrl("https://media.example.com?token=1").isFailure)
        assertTrue(JellyfinUrlValidator.normalizeAndValidateServerUrl("").isFailure)

        // Official Authorization: MediaBrowser header strips quotes & newlines
        val header = JellyfinUrlValidator.buildAuthorizationHeader(
            deviceName = "Shield \"TV\"\r\nInjected",
            deviceId = "dev-123",
            accessToken = "tok-abc",
        )
        assertTrue(header.startsWith("MediaBrowser Client=\"UTV\""))
        assertTrue(header.contains("Token=\"tok-abc\""))
        assertFalse(header.contains("\r"))
        assertFalse(header.contains("\n"))

        // Relative URL resolver allows same-origin HTTPS and blocks cross-origin/HTTP
        assertEquals(
            "https://media.example.com/videos/123/master.m3u8?PlaySessionId=abc",
            JellyfinUrlValidator.resolveServerRelativeUrl(
                "https://media.example.com",
                "/videos/123/master.m3u8?PlaySessionId=abc",
            ),
        )
        assertNull(
            JellyfinUrlValidator.resolveServerRelativeUrl(
                "https://media.example.com",
                "https://evil.example.net/steal.m3u8",
            ),
        )
        assertNull(
            JellyfinUrlValidator.resolveServerRelativeUrl(
                "https://media.example.com",
                "http://media.example.com/videos/123/master.m3u8",
            ),
        )
    }

    @Test
    fun repository_fullLifecycleAuthLibrariesPlaybackAndReporting() = runBlocking {
        val store = InMemoryJellyfinSessionStore()
        val fakeApi = FakeJellyfinApi()
        var lastAuthHeader = ""
        val repo = JellyfinRepository(
            sessionStore = store,
            apiFactory = { _, authHeader ->
                lastAuthHeader = authHeader
                fakeApi
            },
            deviceNameProvider = { "Test Android TV" },
        )

        // 1. Validate Server Connection
        val info = repo.testServerConnection("jellyfin.example.org").getOrThrow()
        assertEquals("Home Cinema Jellyfin", info.serverName)
        assertEquals("10.10.3", info.version)
        assertEquals("https://jellyfin.example.org", info.baseUrl)

        // 2. Authenticate User
        val session = repo.signIn("jellyfin.example.org", "usman", "secret-pw").getOrThrow()
        assertEquals("user-42", session.userId)
        assertEquals("jf-token-xyz", session.accessToken)
        assertNotNull(store.loadSession())

        // 3. Load Dashboard (Libraries, Continue Watching, Recently Added, Movies, TV Shows)
        val dashboard = repo.loadDashboard().getOrThrow()
        assertTrue(lastAuthHeader.contains("Token=\"jf-token-xyz\""))
        assertEquals(2, dashboard.libraries.size)
        assertEquals(1, dashboard.continueWatching.size)
        assertEquals(300_000L, dashboard.continueWatching.first().positionMs)
        assertEquals(1, dashboard.movies.size)
        assertEquals(1, dashboard.tvShows.size)
        assertEquals("Sci-Fi Feature", dashboard.movies.first().title)

        // 4. Fetch TV Series Seasons & Episodes
        val seriesDetails = repo.fetchItemDetails(dashboard.tvShows.first()).getOrThrow()
        assertEquals(MediaType.TV_SERIES, seriesDetails.mediaType)
        assertEquals(1, seriesDetails.seasons.size)
        assertEquals(2, seriesDetails.seasons.first().episodes.size)
        assertEquals("S01E01", seriesDetails.seasons.first().episodes.first().episodeCode)

        // 5. Resolve PlaybackInfo (Direct Play + HLS Transcode fallback + VTT Subtitles + Auth Header)
        val moviePlayback = repo.resolvePlayback(dashboard.movies.first()).getOrThrow()
        assertEquals(2, moviePlayback.sources.size)
        assertEquals("Direct Play", moviePlayback.sources[0].playMethodLabel)
        assertEquals(StreamFormat.MP4, moviePlayback.sources[0].format)
        assertEquals("Transcode", moviePlayback.sources[1].playMethodLabel)
        assertEquals(StreamFormat.HLS, moviePlayback.sources[1].format)
        assertEquals(1, moviePlayback.sources[0].subtitles.size)
        assertTrue(moviePlayback.sources[0].httpHeaders["Authorization"]?.contains("Token=\"jf-token-xyz\"") == true)

        // 6. Playback Start / Progress / Stopped reporting in Jellyfin ticks
        repo.reportPlaybackStart(moviePlayback.context, 300_000L)
        repo.reportPlaybackProgress(moviePlayback.context, 360_000L, isPaused = true)
        repo.reportPlaybackStopped(moviePlayback.context, 420_000L)
        assertEquals(3_000_000_000L, fakeApi.lastStart?.positionTicks)
        assertEquals(3_600_000_000L, fakeApi.lastProgress?.positionTicks)
        assertEquals(true, fakeApi.lastProgress?.isPaused)
        assertEquals(4_200_000_000L, fakeApi.lastStop?.positionTicks)

        // 7. Search Library
        val searchResults = repo.searchLibrary("Sci-Fi").getOrThrow()
        assertEquals(1, searchResults.size)

        // 8. Disconnect revokes server session and wipes local store
        repo.disconnect()
        assertTrue(fakeApi.loggedOut)
        assertNull(store.loadSession())
        assertFalse(repo.isConnected())
    }

    @Test
    fun repository_maps401ToUnauthorizedSessionExpired() = runBlocking {
        val store = InMemoryJellyfinSessionStore()
        val fakeApi = FakeJellyfinApi().apply { throwUnauthorizedOnItems = true }
        val repo = JellyfinRepository(
            sessionStore = store,
            apiFactory = { _, _ -> fakeApi },
            deviceNameProvider = { "Test Phone" },
        )
        repo.signIn("https://jellyfin.example.org", "usman", "pw").getOrThrow()

        val result = repo.loadDashboard()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is JellyfinApiException.Unauthorized)
    }

    private class InMemoryJellyfinSessionStore : JellyfinSessionStore {
        private var session: JellyfinSession? = null
        override fun getOrCreateDeviceId(): String = "test-device-id"
        override fun loadSession(): JellyfinSession? = session
        override fun saveSession(session: JellyfinSession) { this.session = session }
        override fun clearSession() { session = null }
    }

    private class FakeJellyfinApi : JellyfinApi {
        var loggedOut = false
        var throwUnauthorizedOnItems = false
        var lastStart: JellyfinPlaybackStartDto? = null
        var lastProgress: JellyfinPlaybackProgressDto? = null
        var lastStop: JellyfinPlaybackStopDto? = null

        override suspend fun getPublicSystemInfo(): JellyfinPublicInfoDto = JellyfinPublicInfoDto(
            id = "srv-1",
            serverName = "Home Cinema Jellyfin",
            version = "10.10.3",
        )

        override suspend fun authenticateByName(request: JellyfinAuthRequestDto): JellyfinAuthResponseDto =
            JellyfinAuthResponseDto(
                user = JellyfinUserDto(id = "user-42", name = request.username),
                accessToken = "jf-token-xyz",
                serverId = "srv-1",
            )

        override suspend fun logout(): Response<Unit> {
            loggedOut = true
            return Response.success(Unit)
        }

        override suspend fun getUserViews(userId: String): JellyfinItemsResultDto {
            if (throwUnauthorizedOnItems) throw http401()
            return JellyfinItemsResultDto(
                items = listOf(
                    JellyfinBaseItemDto(id = "lib-movies", name = "Movies", collectionType = "movies"),
                    JellyfinBaseItemDto(id = "lib-tv", name = "TV Shows", collectionType = "tvshows"),
                ),
            )
        }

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
        ): JellyfinItemsResultDto {
            if (throwUnauthorizedOnItems) throw http401()
            val movie = sampleMovieDto()
            val series = sampleSeriesDto()
            val list = when {
                !searchTerm.isNullOrBlank() -> listOf(movie).filter { it.name!!.contains(searchTerm, true) }
                includeItemTypes == "Movie" -> listOf(movie)
                includeItemTypes == "Series" -> listOf(series)
                else -> listOf(movie, series)
            }
            return JellyfinItemsResultDto(items = list, totalRecordCount = list.size)
        }

        override suspend fun getResumeItems(
            userId: String,
            limit: Int,
            mediaTypes: String,
            fields: String,
            enableUserData: Boolean,
        ): JellyfinItemsResultDto = JellyfinItemsResultDto(
            items = listOf(
                sampleMovieDto().copy(
                    userData = JellyfinUserDataDto(playbackPositionTicks = 3_000_000_000L),
                ),
            ),
        )

        override suspend fun getLatestItems(
            userId: String,
            parentId: String?,
            includeItemTypes: String,
            limit: Int,
            fields: String,
            enableUserData: Boolean,
        ): List<JellyfinBaseItemDto> = listOf(sampleMovieDto())

        override suspend fun getItemDetails(userId: String, itemId: String): JellyfinBaseItemDto =
            if (itemId == "series-1") sampleSeriesDto() else sampleMovieDto()

        override suspend fun getSeasons(seriesId: String, userId: String, fields: String): JellyfinItemsResultDto =
            JellyfinItemsResultDto(
                items = listOf(JellyfinBaseItemDto(id = "season-1", name = "Season 1", indexNumber = 1)),
            )

        override suspend fun getEpisodes(
            seriesId: String,
            userId: String,
            seasonId: String?,
            fields: String,
            enableUserData: Boolean,
        ): JellyfinItemsResultDto = JellyfinItemsResultDto(
            items = listOf(
                JellyfinBaseItemDto(
                    id = "ep-1",
                    name = "Pilot",
                    type = "Episode",
                    parentIndexNumber = 1,
                    indexNumber = 1,
                    runTimeTicks = 27_000_000_000L,
                    userData = JellyfinUserDataDto(playbackPositionTicks = 5_000_000_000L),
                ),
                JellyfinBaseItemDto(
                    id = "ep-2",
                    name = "Second Orbit",
                    type = "Episode",
                    parentIndexNumber = 1,
                    indexNumber = 2,
                    runTimeTicks = 28_000_000_000L,
                ),
            ),
        )

        override suspend fun getPlaybackInfo(
            itemId: String,
            userId: String,
            body: JellyfinPlaybackInfoRequestDto,
        ): JellyfinPlaybackInfoResponseDto = JellyfinPlaybackInfoResponseDto(
            playSessionId = "ps-999",
            mediaSources = listOf(
                JellyfinMediaSourceDto(
                    id = "ms-1",
                    container = "mp4",
                    supportsDirectPlay = true,
                    supportsTranscoding = true,
                    transcodingUrl = "/videos/$itemId/master.m3u8?PlaySessionId=ps-999",
                    transcodingContainer = "hls",
                    mediaStreams = listOf(
                        JellyfinMediaStreamDto(index = 0, type = "Video", height = 1080, codec = "h264"),
                        JellyfinMediaStreamDto(
                            index = 2,
                            type = "Subtitle",
                            codec = "vtt",
                            language = "eng",
                            displayTitle = "English",
                            isExternal = true,
                            deliveryUrl = "/Videos/$itemId/ms-1/Subtitles/2/Stream.vtt",
                        ),
                    ),
                ),
            ),
        )

        override suspend fun reportPlaybackStart(body: JellyfinPlaybackStartDto): Response<Unit> {
            lastStart = body
            return Response.success(Unit)
        }

        override suspend fun reportPlaybackProgress(body: JellyfinPlaybackProgressDto): Response<Unit> {
            lastProgress = body
            return Response.success(Unit)
        }

        override suspend fun reportPlaybackStopped(body: JellyfinPlaybackStopDto): Response<Unit> {
            lastStop = body
            return Response.success(Unit)
        }

        private fun sampleMovieDto() = JellyfinBaseItemDto(
            id = "movie-1",
            name = "Sci-Fi Feature",
            type = "Movie",
            overview = "A space exploration drama.",
            productionYear = 2024,
            runTimeTicks = 72_000_000_000L,
            communityRating = 8.4,
            genres = listOf("Sci-Fi"),
            people = listOf(JellyfinPersonDto(name = "Alex Doe", type = "Actor")),
        )

        private fun sampleSeriesDto() = JellyfinBaseItemDto(
            id = "series-1",
            name = "Orbital Chronicles",
            type = "Series",
            overview = "A serialized sci-fi anthology.",
            productionYear = 2023,
            genres = listOf("Sci-Fi", "Drama"),
        )

        private fun http401(): HttpException = HttpException(
            Response.error<Any>(401, "Unauthorized".toResponseBody("text/plain".toMediaType())),
        )
    }
}
