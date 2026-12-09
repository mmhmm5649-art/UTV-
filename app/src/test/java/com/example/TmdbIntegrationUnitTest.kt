package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedCatalogItemEntity
import com.example.data.local.UtvDatabase
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.ModernOpenCinemaProvider
import com.example.data.provider.NasaVideoProvider
import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.provider.StreamingEngine
import com.example.data.provider.TvMazeMetadataProvider
import com.example.data.provider.WikimediaCommonsProvider
import com.example.data.remote.ArchiveDocsContainer
import com.example.data.remote.ArchiveMetadataResponse
import com.example.data.remote.ArchiveSearchResponse
import com.example.data.remote.InternetArchiveApi
import com.example.data.remote.NasaAssetResponse
import com.example.data.remote.NasaCollectionDto
import com.example.data.remote.NasaSearchResponse
import com.example.data.remote.NasaVideoApi
import com.example.data.remote.PeerTubeApi
import com.example.data.remote.PeerTubeCaptionsResponse
import com.example.data.remote.PeerTubeVideoDetailDto
import com.example.data.remote.PeerTubeVideoListResponse
import com.example.data.remote.TvMazeApi
import com.example.data.remote.TvMazeEpisodeDto
import com.example.data.remote.TvMazeSearchResultDto
import com.example.data.remote.TvMazeShowDto
import com.example.data.remote.TvMazeWebScheduleDto
import com.example.data.remote.WikimediaCommonsApi
import com.example.data.remote.WikimediaQueryResponse
import com.example.data.repository.RealCatalogRepository
import com.example.data.tmdb.TmdbApi
import com.example.data.tmdb.TmdbAuthInterceptor
import com.example.data.tmdb.TmdbAuthMode
import com.example.data.tmdb.TmdbCastMemberDto
import com.example.data.tmdb.TmdbCatalogProvider
import com.example.data.tmdb.TmdbCreatorDto
import com.example.data.tmdb.TmdbCreditsDto
import com.example.data.tmdb.TmdbCredentials
import com.example.data.tmdb.TmdbCrewMemberDto
import com.example.data.tmdb.TmdbEpisodeDto
import com.example.data.tmdb.TmdbGenreDto
import com.example.data.tmdb.TmdbGenreListResponse
import com.example.data.tmdb.TmdbImageUrlBuilder
import com.example.data.tmdb.TmdbMovieDetailDto
import com.example.data.tmdb.TmdbMovieDto
import com.example.data.tmdb.TmdbMultiSearchDto
import com.example.data.tmdb.TmdbPagedResponse
import com.example.data.tmdb.TmdbReleaseDateEntryDto
import com.example.data.tmdb.TmdbReleaseDatesCountryDto
import com.example.data.tmdb.TmdbReleaseDatesEnvelopeDto
import com.example.data.tmdb.TmdbSeasonDetailDto
import com.example.data.tmdb.TmdbSeasonSummaryDto
import com.example.data.tmdb.TmdbTvDetailDto
import com.example.data.tmdb.TmdbTvDto
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TmdbIntegrationUnitTest {

    private lateinit var database: UtvDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, UtvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun tmdbAuthentication_prefersV4BearerToken_fallsBackToV3ApiKey_andRedactsSecrets() {
        // 1. Both v4 token and v3 key configured -> prefers v4 Bearer token, never sends api_key query param
        val bothCreds = TmdbCredentials(
            readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.v4TestTokenPayload.signature123",
            apiKeyV3 = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
        )
        assertEquals(TmdbAuthMode.V4_BEARER, bothCreds.authMode)
        assertTrue(bothCreds.isConfigured)

        var capturedRequestV4: Request? = null
        val v4Interceptor = TmdbAuthInterceptor { bothCreds }
        v4Interceptor.intercept(
            fakeChain("https://api.themoviedb.org/3/trending/movie/week?language=en-IN") { req ->
                capturedRequestV4 = req
            },
        )
        assertNotNull(capturedRequestV4)
        assertEquals(
            "Bearer eyJhbGciOiJIUzI1NiJ9.v4TestTokenPayload.signature123",
            capturedRequestV4!!.header("Authorization"),
        )
        assertNull("v4 Bearer auth must NOT send api_key query parameter", capturedRequestV4!!.url.queryParameter("api_key"))

        // 2. v4 token is placeholder/blank, v3 API key is configured -> falls back to v3 api_key query param
        val v3OnlyCreds = TmdbCredentials(
            readAccessTokenV4 = TmdbCredentials.PLACEHOLDER_V4_TOKEN,
            apiKeyV3 = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
        )
        assertEquals(TmdbAuthMode.V3_API_KEY, v3OnlyCreds.authMode)
        assertTrue(v3OnlyCreds.isConfigured)

        var capturedRequestV3: Request? = null
        val v3Interceptor = TmdbAuthInterceptor { v3OnlyCreds }
        v3Interceptor.intercept(
            fakeChain("https://api.themoviedb.org/3/movie/popular?region=IN") { req ->
                capturedRequestV3 = req
            },
        )
        assertNotNull(capturedRequestV3)
        assertNull("v3 API key auth must NOT send Authorization header", capturedRequestV3!!.header("Authorization"))
        assertEquals("a1b2c3d4e5f60718293a4b5c6d7e8f90", capturedRequestV3!!.url.queryParameter("api_key"))

        // 3. Unconfigured placeholders -> UNCONFIGURED mode
        val placeholderCreds = TmdbCredentials(
            readAccessTokenV4 = TmdbCredentials.PLACEHOLDER_V4_TOKEN,
            apiKeyV3 = TmdbCredentials.PLACEHOLDER_V3_KEY,
        )
        assertEquals(TmdbAuthMode.UNCONFIGURED, placeholderCreds.authMode)
        assertFalse(placeholderCreds.isConfigured)

        // 4. Secret redaction ensures tokens and keys never leak in logs or error strings
        val rawLog = "HTTP 401 for https://api.themoviedb.org/3/movie/550?api_key=a1b2c3d4e5f60718293a4b5c6d7e8f90 Header Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.v4TestTokenPayload.signature123"
        val redacted = bothCreds.redact(rawLog)
        assertFalse(redacted.contains("a1b2c3d4e5f60718293a4b5c6d7e8f90"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9.v4TestTokenPayload.signature123"))
        assertTrue(redacted.contains("REDACTED"))
    }

    @Test
    fun tmdbImageUrlBuilder_constructsOfficialPosterBackdropAndStillUrls() {
        assertEquals(
            "https://image.tmdb.org/t/p/w500/kalki2898ad_poster.jpg",
            TmdbImageUrlBuilder.buildPosterUrl("/kalki2898ad_poster.jpg", TmdbImageUrlBuilder.PosterSize.W500),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w1280/kalki2898ad_backdrop.jpg",
            TmdbImageUrlBuilder.buildBackdropUrl("/kalki2898ad_backdrop.jpg", TmdbImageUrlBuilder.BackdropSize.W1280),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w300/episode_still_01.jpg",
            TmdbImageUrlBuilder.buildStillUrl("/episode_still_01.jpg", TmdbImageUrlBuilder.StillSize.W300),
        )
        assertNull(TmdbImageUrlBuilder.buildPosterUrl(null))
        assertNull(TmdbImageUrlBuilder.buildBackdropUrl("   "))
    }

    @Test
    fun tmdbCatalogProvider_discoversMoviesSeriesRegionalLanguagesDetailsSeasonsAndPagination() = runBlocking {
        val fakeApi = FakeTmdbApi()
        val provider = TmdbCatalogProvider(
            api = fakeApi,
            credentialsProvider = {
                TmdbCredentials(
                    readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.validV4BearerToken.test",
                    apiKeyV3 = "",
                )
            },
        )

        // 1. Trending Movies
        val trending = provider.fetchTrendingMovies(page = 1)
        assertEquals(2, trending.size)
        val devara = trending.first { it.title == "Devara: Part 1" }
        assertEquals(AudioLanguage.TELUGU, devara.primaryLanguage)
        assertEquals(2024, devara.releaseYear)
        assertEquals(PlaybackAvailabilityStatus.METADATA_ONLY, devara.resolvedAvailability)
        assertFalse("TMDB-only item must not claim direct playable stream", devara.hasDirectPlayableStream)
        assertEquals(
            "https://image.tmdb.org/t/p/w500/devara_poster.jpg",
            (devara.posterArtwork as ArtworkSource.RemoteUrl).url,
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w1280/devara_backdrop.jpg",
            (devara.backdropArtwork as ArtworkSource.RemoteUrl).url,
        )

        // 2. Telugu, Hindi & English regional discovery
        val teluguMovies = provider.fetchRegionalMovies("te", page = 1)
        assertTrue(teluguMovies.all { it.primaryLanguage == AudioLanguage.TELUGU })

        val hindiMovies = provider.fetchRegionalMovies("hi", page = 1)
        assertTrue(hindiMovies.all { it.primaryLanguage == AudioLanguage.HINDI })

        val englishMovies = provider.fetchRegionalMovies("en", page = 1)
        assertTrue(englishMovies.all { it.primaryLanguage == AudioLanguage.ENGLISH })

        // 3. Honest Dubbed Discovery: never fabricates verified dubbed audio tracks from TMDB metadata alone
        val teluguDubbedDiscovery = provider.fetchDubbedDiscoveryMovies(AudioLanguage.TELUGU, page = 1)
        assertEquals(1, teluguDubbedDiscovery.size)
        assertFalse(
            "TMDB metadata alone must NOT mark isDubbed = true or fabricate Telugu audio tracks",
            teluguDubbedDiscovery.first().isDubbed,
        )
        assertFalse(teluguDubbedDiscovery.first().hasVerifiedTeluguAudio)

        // 4. Movie Details Enrichment (runtime, cast, director, India certification)
        val enrichedMovie = provider.enrichMovieDetails(devara)
        assertEquals(172, enrichedMovie.durationMinutes)
        assertEquals("Koratala Siva", enrichedMovie.directorOrCreator)
        assertTrue(enrichedMovie.cast.contains("N. T. Rama Rao Jr."))
        assertTrue(enrichedMovie.rating!!.contains("IN UA"))

        // 5. TV Series & Season/Episode enrichment with episode stills
        val trendingTv = provider.fetchTrendingWebSeries(page = 1)
        assertEquals(1, trendingTv.size)
        val farzi = trendingTv.first()
        assertEquals(MediaType.TV_SERIES, farzi.mediaType)
        assertEquals(AudioLanguage.HINDI, farzi.primaryLanguage)
        assertEquals(PlaybackAvailabilityStatus.METADATA_ONLY, farzi.resolvedAvailability)

        val enrichedTv = provider.enrichTvDetails(farzi)
        assertEquals("Raj Nidimoru, Krishna D.K.", enrichedTv.directorOrCreator)
        assertEquals(1, enrichedTv.seasons.size)
        assertEquals(2, enrichedTv.seasons.first().episodes.size)
        val ep1 = enrichedTv.seasons.first().episodes.first()
        assertEquals("Artist", ep1.title)
        assertEquals(
            "https://image.tmdb.org/t/p/w500/farzi_s01e01.jpg",
            (ep1.thumbnail as ArtworkSource.RemoteUrl).url,
        )
        assertTrue("TMDB episodes must not contain fake stream URLs", ep1.directStreams.isEmpty())

        // 6. Search & Pagination (page 1 vs page 2)
        val searchPage1 = provider.searchPaginated(query = "Cinema", page = 1)
        val searchPage2 = provider.searchPaginated(query = "Cinema", page = 2)
        assertEquals(2, searchPage1.size)
        assertEquals(1, searchPage2.size)
        assertEquals("Page 2 Discovery Film", searchPage2.first().title)
    }

    @Test
    fun realCatalogRepository_blendsTmdbDiscoveryWithPlayableOpenCinema_andCachesInRoom() = runBlocking {
        val fakeTmdbApi = FakeTmdbApi()
        val tmdbProvider = TmdbCatalogProvider(
            api = fakeTmdbApi,
            credentialsProvider = {
                TmdbCredentials(
                    readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.validV4BearerToken.test",
                    apiKeyV3 = "",
                )
            },
        )
        val repo = createTestRepository(tmdbProvider = tmdbProvider)

        val bundle = repo.loadHomeCatalog(forceRefresh = true)
        val railIds = bundle.rails.map { it.id }.toSet()

        // Verify all required TMDB homepage rails are populated alongside Open Cinema
        assertTrue(railIds.contains("open_cinema_cc"))
        assertTrue(railIds.contains("trending_movies"))
        assertTrue(railIds.contains("latest_releases"))
        assertTrue(railIds.contains("popular_movies"))
        assertTrue(railIds.contains("telugu_movies"))
        assertTrue(railIds.contains("hindi_movies"))
        assertTrue(railIds.contains("english_movies"))
        assertTrue(railIds.contains("telugu_dubbed_discovery"))
        assertTrue(railIds.contains("hindi_dubbed_discovery"))
        assertTrue(railIds.contains("trending_web_series"))
        assertTrue(railIds.contains("popular_web_series"))
        assertTrue(railIds.contains("upcoming_movies"))

        // Verify cross-matching: "Tears of Steel" (2012) in TMDB trending is matched to OpenCinemaProvider's
        // verified playable HLS/MP4 stream, whereas "Devara: Part 1" (2024) stays strictly METADATA_ONLY (UNPLAYABLE)
        val trendingRail = bundle.rails.first { it.id == "trending_movies" }
        val matchedTears = trendingRail.items.first { it.title == "Tears of Steel" }
        val unmatchedDevara = trendingRail.items.first { it.title == "Devara: Part 1" }

        assertEquals(PlaybackAvailabilityStatus.DIRECT_PLAYABLE, matchedTears.resolvedAvailability)
        assertTrue(matchedTears.hasDirectPlayableStream)
        assertTrue(matchedTears.directStreams.isNotEmpty())

        assertEquals(PlaybackAvailabilityStatus.METADATA_ONLY, unmatchedDevara.resolvedAvailability)
        assertFalse(unmatchedDevara.hasDirectPlayableStream)
        assertTrue(unmatchedDevara.directStreams.isEmpty())

        // Verify StreamingEngine refuses to fabricate streams for unmatched TMDB items
        val engine = StreamingEngine(
            registry = ProviderAdapterRegistry(listOf(OpenCinemaProvider())),
            preflightValidator = null,
        )
        assertTrue(engine.resolveSources(unmatchedDevara).isEmpty())
        assertTrue(engine.resolveSources(matchedTears).isNotEmpty())

        // Verify Room CatalogCacheDao persisted the TMDB rails without duplicates
        val cachedTrending = database.catalogCacheDao().getCategoryItems("tmdb_trending_movies")
        assertEquals(2, cachedTrending.size)

        // Re-upserting the same category does not create duplicate rows
        database.catalogCacheDao().upsertAll(
            cachedTrending.mapIndexed { idx, entity ->
                CachedCatalogItemEntity.fromMediaItem("tmdb_trending_movies", entity.toMediaItem(), idx)
            },
        )
        assertEquals(2, database.catalogCacheDao().getCategoryItems("tmdb_trending_movies").size)

        // Verify Featured Hero carousel prioritizes playable Open Cinema items and TMDB rails display verified-backdrop TMDB items
        assertTrue(
            "Featured hero carousel must retain directly playable Open Cinema hero items",
            bundle.featured.all { it.hasDirectPlayableStream },
        )
        assertTrue(
            "TMDB trending rail must include verified-backdrop TMDB releases",
            trendingRail.items.any { it.title == "Devara: Part 1" },
        )
    }

    @Test
    fun tmdbAuthInterceptor_automaticallyFailsOverFromV4BearerToV3ApiKeyOnHttp401() {
        val creds = TmdbCredentials(
            readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.expiredOrInvalidV4Token.signature",
            apiKeyV3 = "9f8e7d6c5b4a3f2e1d0c9b8a7f6e5d4c",
        )
        val interceptor = TmdbAuthInterceptor { creds }
        val recordedRequests = mutableListOf<Request>()

        val chain = object : Interceptor.Chain {
            private val initial = Request.Builder()
                .url("https://api.themoviedb.org/3/trending/movie/week?language=en-IN")
                .build()

            override fun request(): Request = initial

            override fun proceed(request: Request): Response {
                recordedRequests.add(request)
                val code = if (recordedRequests.size == 1) 401 else 200
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Unauthorized")
                    .body("{\"page\":1,\"results\":[]}".toResponseBody("application/json".toMediaType()))
                    .build()
            }

            override fun connection() = null
            override fun call() = throw UnsupportedOperationException()
            override fun connectTimeoutMillis(): Int = 10_000
            override fun withConnectTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
            override fun readTimeoutMillis(): Int = 10_000
            override fun withReadTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
            override fun writeTimeoutMillis(): Int = 10_000
            override fun withWriteTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
        }

        val response = interceptor.intercept(chain)
        assertEquals(200, response.code)
        assertEquals(2, recordedRequests.size)

        // First attempt used V4 Bearer
        assertNotNull(recordedRequests[0].header("Authorization"))
        assertNull(recordedRequests[0].url.queryParameter("api_key"))

        // Second attempt automatically failed over to V3 api_key
        assertNull(recordedRequests[1].header("Authorization"))
        assertEquals("9f8e7d6c5b4a3f2e1d0c9b8a7f6e5d4c", recordedRequests[1].url.queryParameter("api_key"))

        val diag = interceptor.lastDiagnostic
        assertNotNull(diag)
        assertEquals(TmdbAuthMode.V4_BEARER, diag!!.authModeAttempted)
        assertEquals(TmdbAuthMode.V3_API_KEY, diag.authModeSucceeded)
        assertTrue(diag.usedV3FallbackOn401)
        assertEquals(200, diag.httpStatusCode)
        assertFalse(diag.redactedEndpoint.contains("9f8e7d6c5b4a3f2e1d0c9b8a7f6e5d4c"))
    }

    @Test
    fun tmdbRetrofitMoshiPipeline_parsesRealJsonResponses_andNeverFabricatesDataOnFailure() = runBlocking {
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()

        var simulateFailure = false
        val mockHttpInterceptor = Interceptor { chain ->
            val req = chain.request()
            if (simulateFailure) {
                return@Interceptor Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Service Unavailable")
                    .body("{\"status_code\":9,\"status_message\":\"Service Offline\"}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            val path = req.url.encodedPath
            val lang = req.url.queryParameter("with_original_language")
            val jsonBody = when {
                path.endsWith("/trending/movie/week") -> """
                    {
                      "page": 1,
                      "total_pages": 5,
                      "total_results": 100,
                      "results": [
                        {
                          "id": 1051896,
                          "title": "Kalki 2898 AD",
                          "original_title": "Kalki 2898 AD",
                          "overview": "A modern-day avatar of Vishnu descends to Earth to protect the world from evil forces.",
                          "poster_path": "/kalki2898ad_poster.jpg",
                          "backdrop_path": "/kalki2898ad_backdrop.jpg",
                          "release_date": "2024-06-27",
                          "original_language": "te",
                          "genre_ids": [878, 28, 12],
                          "vote_average": 7.7,
                          "vote_count": 410,
                          "popularity": 325.4
                        },
                        {
                          "id": 693134,
                          "title": "Dune: Part Two",
                          "original_title": "Dune: Part Two",
                          "overview": "Paul Atreides unites with Chani and the Fremen while on a warpath of revenge.",
                          "poster_path": "/dune2_poster.jpg",
                          "backdrop_path": "/dune2_backdrop.jpg",
                          "release_date": "2024-03-01",
                          "original_language": "en",
                          "genre_ids": [878, 12],
                          "vote_average": 8.3,
                          "vote_count": 5100,
                          "popularity": 490.2
                        }
                      ]
                    }
                """.trimIndent()
                path.endsWith("/discover/movie") && lang == "te" -> """
                    {
                      "page": 1,
                      "total_pages": 3,
                      "total_results": 60,
                      "results": [
                        {
                          "id": 857598,
                          "title": "Pushpa 2: The Rule",
                          "overview": "Pushpa Raj expands his red sandalwood syndicate across international borders.",
                          "poster_path": "/pushpa2_poster.jpg",
                          "backdrop_path": "/pushpa2_backdrop.jpg",
                          "release_date": "2024-12-05",
                          "original_language": "te",
                          "genre_ids": [28, 80, 18],
                          "vote_average": 8.0
                        }
                      ]
                    }
                """.trimIndent()
                path.endsWith("/discover/movie") && lang == "hi" -> """
                    {
                      "page": 1,
                      "total_pages": 3,
                      "total_results": 60,
                      "results": [
                        {
                          "id": 1139817,
                          "title": "Stree 2",
                          "overview": "The town of Chanderi faces a new headless terror known as Sarkata.",
                          "poster_path": "/stree2_poster.jpg",
                          "backdrop_path": "/stree2_backdrop.jpg",
                          "release_date": "2024-08-15",
                          "original_language": "hi",
                          "genre_ids": [27, 35],
                          "vote_average": 7.6
                        }
                      ]
                    }
                """.trimIndent()
                path.endsWith("/discover/movie") && lang == "en" -> """
                    {
                      "page": 1,
                      "total_pages": 3,
                      "total_results": 60,
                      "results": [
                        {
                          "id": 872585,
                          "title": "Oppenheimer",
                          "overview": "The story of J. Robert Oppenheimer and the atomic bomb.",
                          "poster_path": "/oppenheimer_poster.jpg",
                          "backdrop_path": "/oppenheimer_backdrop.jpg",
                          "release_date": "2023-07-21",
                          "original_language": "en",
                          "genre_ids": [18, 36],
                          "vote_average": 8.1
                        }
                      ]
                    }
                """.trimIndent()
                else -> """{"page":1,"total_pages":1,"total_results":0,"results":[]}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(jsonBody.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val testCreds = TmdbCredentials(
            readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.livePipelineVerificationToken.sig",
            apiKeyV3 = "1234567890abcdef1234567890abcdef",
        )
        val authInterceptor = TmdbAuthInterceptor { testCreds }
        val okHttp = okhttp3.OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(mockHttpInterceptor)
            .build()
        val retrofitApi = retrofit2.Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(okHttp)
            .addConverterFactory(retrofit2.converter.moshi.MoshiConverterFactory.create(moshi))
            .build()
            .create(TmdbApi::class.java)

        val provider = TmdbCatalogProvider(api = retrofitApi, credentialsProvider = { testCreds })

        // 1. Verify HTTP 200 parsing across Trending, Telugu, Hindi, and English discovery
        val trending = provider.fetchTrendingMovies(page = 1)
        assertEquals(200, authInterceptor.lastDiagnostic?.httpStatusCode)
        assertEquals(2, trending.size)
        assertEquals("Kalki 2898 AD", trending[0].title)
        assertEquals("Dune: Part Two", trending[1].title)

        val telugu = provider.fetchRegionalMovies("te", page = 1)
        assertEquals("Pushpa 2: The Rule", telugu.single().title)
        assertEquals(AudioLanguage.TELUGU, telugu.single().primaryLanguage)
        assertFalse(telugu.single().isDubbed)

        val hindi = provider.fetchRegionalMovies("hi", page = 1)
        assertEquals("Stree 2", hindi.single().title)
        assertEquals(AudioLanguage.HINDI, hindi.single().primaryLanguage)
        assertFalse(hindi.single().isDubbed)

        val english = provider.fetchRegionalMovies("en", page = 1)
        assertEquals("Oppenheimer", english.single().title)
        assertEquals(AudioLanguage.ENGLISH, english.single().primaryLanguage)
        assertFalse(english.single().isDubbed)

        // 2. Verify NO placeholder or fabricated movie data is returned when requests fail (HTTP 503)
        simulateFailure = true
        assertTrue("Trending movies must be empty on HTTP failure, never fabricated", provider.fetchTrendingMovies().isEmpty())
        assertTrue("Popular movies must be empty on HTTP failure, never fabricated", provider.fetchPopularMovies().isEmpty())
        assertTrue("Upcoming movies must be empty on HTTP failure, never fabricated", provider.fetchUpcomingMovies().isEmpty())
        assertTrue("Regional movies must be empty on HTTP failure, never fabricated", provider.fetchRegionalMovies("te").isEmpty())
        assertTrue("Web series must be empty on HTTP failure, never fabricated", provider.fetchTrendingWebSeries().isEmpty())
        assertTrue("Search must be empty on HTTP failure, never fabricated", provider.searchPaginated("Kalki", 1).isEmpty())
    }

    @Test
    fun buildConfigTmdbCredentialWiring_verifiesBuildConfigFieldsAndCredentialResolutionModes() {
        // 1. Verify BuildConfig fields exist and are non-null Strings generated by the Secrets Gradle Plugin
        val buildConfigV4 = BuildConfig.TMDB_READ_ACCESS_TOKEN
        val buildConfigV3 = BuildConfig.TMDB_API_KEY
        assertNotNull("BuildConfig.TMDB_READ_ACCESS_TOKEN field must be generated", buildConfigV4)
        assertNotNull("BuildConfig.TMDB_API_KEY field must be generated", buildConfigV3)

        // 2. Verify runtime TmdbCredentials() resolution matches the active BuildConfig/env state deterministically
        val resolvedCreds = TmdbCredentials()
        val expectedMode = when {
            resolvedCreds.hasValidV4Token -> TmdbAuthMode.V4_BEARER
            resolvedCreds.hasValidV3ApiKey -> TmdbAuthMode.V3_API_KEY
            else -> TmdbAuthMode.UNCONFIGURED
        }
        assertEquals(expectedMode, resolvedCreds.authMode)
        assertEquals(expectedMode != TmdbAuthMode.UNCONFIGURED, resolvedCreds.isConfigured)

        // 3. Deterministically test all credential combinations using fake test credentials (never requires real secrets or internet)
        val dualFakeCreds = TmdbCredentials(
            readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.unitTestFakeV4Payload.signature",
            apiKeyV3 = "abcdef0123456789abcdef0123456789",
        )
        assertTrue(dualFakeCreds.hasValidV4Token)
        assertTrue(dualFakeCreds.hasValidV3ApiKey)
        assertEquals(TmdbAuthMode.V4_BEARER, dualFakeCreds.authMode)
        assertTrue(dualFakeCreds.isConfigured)

        val v3OnlyFakeCreds = TmdbCredentials(
            readAccessTokenV4 = TmdbCredentials.PLACEHOLDER_V4_TOKEN,
            apiKeyV3 = "abcdef0123456789abcdef0123456789",
        )
        assertFalse(v3OnlyFakeCreds.hasValidV4Token)
        assertTrue(v3OnlyFakeCreds.hasValidV3ApiKey)
        assertEquals(TmdbAuthMode.V3_API_KEY, v3OnlyFakeCreds.authMode)
        assertTrue(v3OnlyFakeCreds.isConfigured)

        val placeholderCreds = TmdbCredentials(
            readAccessTokenV4 = TmdbCredentials.PLACEHOLDER_V4_TOKEN,
            apiKeyV3 = TmdbCredentials.PLACEHOLDER_V3_KEY,
        )
        assertFalse(placeholderCreds.hasValidV4Token)
        assertFalse(placeholderCreds.hasValidV3ApiKey)
        assertEquals(TmdbAuthMode.UNCONFIGURED, placeholderCreds.authMode)
        assertFalse(placeholderCreds.isConfigured)

        // 4. Verify secret redaction never leaks raw tokens or API keys
        val redactedMsg = dualFakeCreds.redact(
            "Failed: Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.unitTestFakeV4Payload.signature url?api_key=abcdef0123456789abcdef0123456789",
        )
        assertFalse(redactedMsg.contains("unitTestFakeV4Payload"))
        assertFalse(redactedMsg.contains("abcdef0123456789abcdef0123456789"))
    }

    @Test
    fun missingCredentialsAndNetworkFailures_gracefullyReturnEmptyWithoutCrashingOrLeakingSecrets(): Unit = runBlocking {
        // 1. Missing / placeholder credentials (UNCONFIGURED): must short-circuit locally without hitting the network
        var networkCalledWhenUnconfigured = false
        val unconfiguredCreds = TmdbCredentials(
            readAccessTokenV4 = "",
            apiKeyV3 = TmdbCredentials.PLACEHOLDER_V3_KEY,
        )
        val unconfiguredAuthInterceptor = TmdbAuthInterceptor { unconfiguredCreds }
        val unconfiguredClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(unconfiguredAuthInterceptor)
            .addInterceptor { chain ->
                networkCalledWhenUnconfigured = true
                chain.proceed(chain.request())
            }
            .build()
        val unconfiguredApi = retrofit2.Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(unconfiguredClient)
            .addConverterFactory(
                retrofit2.converter.moshi.MoshiConverterFactory.create(com.example.data.remote.UtvNetworkClient.moshi),
            )
            .build()
            .create(TmdbApi::class.java)
        val unconfiguredProvider = TmdbCatalogProvider(
            api = unconfiguredApi,
            credentialsProvider = { unconfiguredCreds },
        )

        assertFalse(unconfiguredProvider.isConfigured)
        assertTrue(unconfiguredProvider.fetchTrendingMovies().isEmpty())
        assertTrue(unconfiguredProvider.fetchPopularMovies().isEmpty())
        assertTrue(unconfiguredProvider.fetchUpcomingMovies().isEmpty())
        assertTrue(unconfiguredProvider.fetchRegionalMovies("te").isEmpty())
        assertTrue(unconfiguredProvider.fetchTrendingWebSeries().isEmpty())
        assertTrue(unconfiguredProvider.searchPaginated("Kalki", 1).isEmpty())
        assertFalse("Network must never be called when TMDB credentials are unconfigured", networkCalledWhenUnconfigured)

        // 2. Network IOExceptions (timeout / DNS unreachable) & HTTP 429 rate-limit: must return empty lists gracefully
        var simulateRateLimit429 = false
        val validFakeCreds = TmdbCredentials(
            readAccessTokenV4 = "eyJhbGciOiJIUzI1NiJ9.fakeNetworkFailureToken.sig",
            apiKeyV3 = "",
        )
        val failingNetworkClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(TmdbAuthInterceptor { validFakeCreds })
            .addInterceptor { chain ->
                if (simulateRateLimit429) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .body("""{"status_code":25,"status_message":"Your request count is over the allowed limit."}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    throw java.net.SocketTimeoutException("Simulated network timeout")
                }
            }
            .build()
        val failingApi = retrofit2.Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(failingNetworkClient)
            .addConverterFactory(
                retrofit2.converter.moshi.MoshiConverterFactory.create(com.example.data.remote.UtvNetworkClient.moshi),
            )
            .build()
            .create(TmdbApi::class.java)
        val failingProvider = TmdbCatalogProvider(
            api = failingApi,
            credentialsProvider = { validFakeCreds },
        )

        // IOException / SocketTimeoutException must return empty lists without throwing
        assertTrue(failingProvider.fetchTrendingMovies().isEmpty())
        assertTrue(failingProvider.fetchRegionalMovies("hi").isEmpty())
        assertTrue(failingProvider.searchPaginated("Dune", 1).isEmpty())

        // HTTP 429 rate-limit must return empty lists without throwing
        simulateRateLimit429 = true
        assertTrue(failingProvider.fetchTrendingMovies().isEmpty())
        assertTrue(failingProvider.fetchPopularMovies().isEmpty())
        assertTrue(failingProvider.fetchTrendingWebSeries().isEmpty())
    }

    @Test
    fun liveTmdbEndpointConnectivity_optInIntegrationTest(): Unit = runBlocking {
        val isExplicitlyEnabled =
            System.getProperty("utv.runLiveTmdbTest")?.equals("true", ignoreCase = true) == true ||
                System.getenv("UTV_RUN_LIVE_TMDB_TEST")?.equals("true", ignoreCase = true) == true
        val liveCreds = TmdbCredentials()

        if (!isExplicitlyEnabled || !liveCreds.isConfigured) {
            println(
                "SKIPPED_OPT_IN_LIVE_TMDB_TEST: explicitlyEnabled=$isExplicitlyEnabled, " +
                    "credentialsConfigured=${liveCreds.isConfigured}, authMode=${liveCreds.authMode}",
            )
            return@runBlocking
        }

        val liveInterceptor = TmdbAuthInterceptor { liveCreds }
        val boundedClient = com.example.data.remote.UtvNetworkClient.okHttpClient.newBuilder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(liveInterceptor)
            .build()
        val liveApi = retrofit2.Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/3/")
            .client(boundedClient)
            .addConverterFactory(
                retrofit2.converter.moshi.MoshiConverterFactory.create(com.example.data.remote.UtvNetworkClient.moshi),
            )
            .build()
            .create(TmdbApi::class.java)

        val catalogProvider = TmdbCatalogProvider(api = liveApi, credentialsProvider = { liveCreds })

        val liveTrending = runCatching { catalogProvider.fetchTrendingMovies(page = 1) }.getOrDefault(emptyList())
        val diagTrending = liveInterceptor.lastDiagnostic
        if (diagTrending == null || diagTrending.httpStatusCode in listOf(429, 500, 502, 503, 504)) {
            println(
                "LIVE_TMDB_NETWORK_UNAVAILABLE_OR_RATE_LIMITED: " +
                    "httpStatus=${diagTrending?.httpStatusCode ?: "IO_ERROR"}, authMode=${liveCreds.authMode}",
            )
            return@runBlocking
        }

        assertEquals("Live TMDB trending request must return HTTP 200", 200, diagTrending.httpStatusCode)
        assertTrue("Live TMDB trending movies must return non-empty real movies", liveTrending.isNotEmpty())

        val liveTelugu = catalogProvider.fetchRegionalMovies(iso639_1 = "te", page = 1)
        val liveHindi = catalogProvider.fetchRegionalMovies(iso639_1 = "hi", page = 1)
        val liveEnglish = catalogProvider.fetchRegionalMovies(iso639_1 = "en", page = 1)
        val liveTv = catalogProvider.fetchTrendingWebSeries(page = 1)

        val samplePoster = (liveTrending.first().posterArtwork as? ArtworkSource.RemoteUrl)?.url.orEmpty()
        val sampleBackdrop = (liveTrending.first().backdropArtwork as? ArtworkSource.RemoteUrl)?.url.orEmpty()
        assertTrue(samplePoster.startsWith("https://image.tmdb.org/t/p/w500/"))
        assertTrue(sampleBackdrop.startsWith("https://image.tmdb.org/t/p/w1280/"))

        println(
            "LIVE_TMDB_VERIFICATION_REPORT: " +
                "authModeAttempted=${diagTrending.authModeAttempted}, " +
                "authModeSucceeded=${diagTrending.authModeSucceeded}, " +
                "usedV3FallbackOn401=${diagTrending.usedV3FallbackOn401}, " +
                "httpStatus=${diagTrending.httpStatusCode}, " +
                "v4Configured=${liveCreds.hasValidV4Token}, " +
                "v3Configured=${liveCreds.hasValidV3ApiKey}, " +
                "trendingSample=${liveTrending.take(3).map { "${it.title} (${it.releaseYear})" }}, " +
                "teluguSample=${liveTelugu.take(3).map { "${it.title} (${it.releaseYear})" }}, " +
                "hindiSample=${liveHindi.take(3).map { "${it.title} (${it.releaseYear})" }}, " +
                "englishSample=${liveEnglish.take(3).map { "${it.title} (${it.releaseYear})" }}, " +
                "tvSample=${liveTv.take(3).map { "${it.title} (${it.releaseYear})" }}",
        )
    }

    private fun createTestRepository(tmdbProvider: TmdbCatalogProvider): RealCatalogRepository {
        val fakeIa = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse = ArchiveSearchResponse(ArchiveDocsContainer())

            override suspend fun getItemMetadata(identifier: String): ArchiveMetadataResponse = ArchiveMetadataResponse()
        }
        val fakeNasa = object : NasaVideoApi {
            override suspend fun searchVideos(query: String, mediaType: String, page: Int): NasaSearchResponse =
                NasaSearchResponse(NasaCollectionDto())

            override suspend fun getAssetManifest(nasaId: String): NasaAssetResponse = NasaAssetResponse()
        }
        val fakeWm = object : WikimediaCommonsApi {
            override suspend fun searchVideos(
                action: String,
                generator: String,
                namespace: Int,
                search: String,
                limit: Int,
                prop: String,
                viprop: String,
                metadataFilter: String,
                format: String,
                formatVersion: Int,
            ): WikimediaQueryResponse = WikimediaQueryResponse()

            override suspend fun getVideoByTitle(
                action: String,
                titles: String,
                prop: String,
                viprop: String,
                metadataFilter: String,
                format: String,
                formatVersion: Int,
            ): WikimediaQueryResponse = WikimediaQueryResponse()
        }
        val fakePt = object : PeerTubeApi {
            override suspend fun getVideos(
                count: Int,
                sort: String,
                categoryOneOf: Int?,
                startDate: String?,
                languageOneOf: String?,
                nsfw: String,
            ): PeerTubeVideoListResponse = PeerTubeVideoListResponse()

            override suspend fun searchVideos(
                search: String?,
                categoryOneOf: Int?,
                startDate: String?,
                languageOneOf: String?,
                count: Int,
                sort: String,
                nsfw: String,
            ): PeerTubeVideoListResponse = PeerTubeVideoListResponse()

            override suspend fun getVideoDetailsByUrl(url: String): PeerTubeVideoDetailDto = PeerTubeVideoDetailDto()
            override suspend fun getVideoCaptionsByUrl(url: String): PeerTubeCaptionsResponse = PeerTubeCaptionsResponse()
        }
        val fakeTvMaze = object : TvMazeApi {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> = emptyList()
            override suspend fun searchShows(query: String): List<TvMazeSearchResultDto> = emptyList()
            override suspend fun getShowWithEmbeds(showId: Int, embeds: List<String>): TvMazeShowDto = TvMazeShowDto(id = showId)
            override suspend fun getShowEpisodes(showId: Int): List<TvMazeEpisodeDto> = emptyList()
            override suspend fun getWebSchedule(country: String?): List<TvMazeWebScheduleDto> = emptyList()
        }

        return RealCatalogRepository(
            archiveProvider = InternetArchiveProvider(fakeIa),
            nasaProvider = NasaVideoProvider(fakeNasa),
            openCinemaProvider = OpenCinemaProvider(),
            wikimediaProvider = WikimediaCommonsProvider(fakeWm),
            modernOpenCinemaProvider = ModernOpenCinemaProvider(fakePt, fakePt),
            preflightValidator = null,
            tvMazeProvider = TvMazeMetadataProvider(fakeTvMaze),
            tmdbProvider = tmdbProvider,
            catalogCacheDao = database.catalogCacheDao(),
        )
    }

    private fun fakeChain(url: String, onProceed: (Request) -> Unit): Interceptor.Chain {
        val initialRequest = Request.Builder().url(url).build()
        return object : Interceptor.Chain {
            override fun request(): Request = initialRequest
            override fun proceed(request: Request): Response {
                onProceed(request)
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            override fun connection() = null
            override fun call() = throw UnsupportedOperationException()
            override fun connectTimeoutMillis(): Int = 10_000
            override fun withConnectTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
            override fun readTimeoutMillis(): Int = 10_000
            override fun withReadTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
            override fun writeTimeoutMillis(): Int = 10_000
            override fun withWriteTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit) = this
        }
    }

    private class FakeTmdbApi : TmdbApi {
        private val devaraDto = TmdbMovieDto(
            id = 901,
            title = "Devara: Part 1",
            overview = "An epic coastal action drama set along the Red Sea.",
            posterPath = "/devara_poster.jpg",
            backdropPath = "/devara_backdrop.jpg",
            releaseDate = "2024-09-27",
            originalLanguage = "te",
            genreIds = listOf(28, 18),
            voteAverage = 7.9,
        )

        private val tearsOfSteelDto = TmdbMovieDto(
            id = 902,
            title = "Tears of Steel",
            overview = "Blender Foundation open sci-fi film in Amsterdam.",
            posterPath = "/tears_poster.jpg",
            backdropPath = "/tears_backdrop.jpg",
            releaseDate = "2012-09-26",
            originalLanguage = "en",
            genreIds = listOf(878, 28),
            voteAverage = 7.6,
        )

        private val jawanDto = TmdbMovieDto(
            id = 903,
            title = "Jawan",
            overview = "A high-octane Hindi action thriller.",
            posterPath = "/jawan_poster.jpg",
            backdropPath = "/jawan_backdrop.jpg",
            releaseDate = "2023-09-07",
            originalLanguage = "hi",
            genreIds = listOf(28, 53),
            voteAverage = 7.5,
        )

        private val farziTvDto = TmdbTvDto(
            id = 1501,
            name = "Farzi",
            overview = "An artist gets pulled into the murky high stakes of a con job.",
            posterPath = "/farzi_poster.jpg",
            backdropPath = "/farzi_backdrop.jpg",
            firstAirDate = "2023-02-10",
            originalLanguage = "hi",
            genreIds = listOf(80, 18),
            voteAverage = 8.4,
        )

        override suspend fun getTrendingMovies(timeWindow: String, language: String, page: Int): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(page = page, results = listOf(devaraDto, tearsOfSteelDto), totalPages = 2, totalResults = 2)

        override suspend fun getPopularMovies(region: String, language: String, page: Int): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(page = page, results = listOf(devaraDto, jawanDto), totalPages = 2, totalResults = 2)

        override suspend fun getNowPlayingMovies(region: String, language: String, page: Int): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(page = page, results = listOf(devaraDto), totalPages = 1, totalResults = 1)

        override suspend fun getUpcomingMovies(region: String, language: String, page: Int): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(
                page = page,
                results = listOf(
                    devaraDto.copy(id = 999, title = "Spirit", releaseDate = "2026-10-15"),
                ),
            )

        override suspend fun getTopRatedMovies(region: String, language: String, page: Int): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(page = page, results = listOf(devaraDto, jawanDto))

        override suspend fun discoverMovies(
            region: String,
            originalLanguage: String?,
            withoutOriginalLanguage: String?,
            withGenres: String?,
            primaryReleaseYear: Int?,
            releaseDateLte: String?,
            releaseDateGte: String?,
            sortBy: String,
            minVoteCount: Int?,
            includeAdult: Boolean,
            includeVideo: Boolean,
            language: String,
            page: Int,
        ): TmdbPagedResponse<TmdbMovieDto> {
            val items = when {
                originalLanguage == "te" -> listOf(devaraDto)
                originalLanguage == "hi" -> listOf(jawanDto)
                originalLanguage == "en" -> listOf(tearsOfSteelDto)
                withoutOriginalLanguage == "te" -> listOf(jawanDto)
                withoutOriginalLanguage == "hi" -> listOf(devaraDto)
                else -> listOf(devaraDto, jawanDto)
            }
            return TmdbPagedResponse(page = page, results = items, totalPages = 2, totalResults = items.size)
        }

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String, language: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(
                id = movieId,
                title = "Devara: Part 1",
                overview = "An epic coastal action drama set along the Red Sea.",
                runtime = 172,
                posterPath = "/devara_poster.jpg",
                backdropPath = "/devara_backdrop.jpg",
                releaseDate = "2024-09-27",
                originalLanguage = "te",
                voteAverage = 7.9,
                genres = listOf(TmdbGenreDto(28, "Action"), TmdbGenreDto(18, "Drama")),
                credits = TmdbCreditsDto(
                    cast = listOf(
                        TmdbCastMemberDto(id = 1, name = "N. T. Rama Rao Jr.", character = "Devara", order = 0),
                        TmdbCastMemberDto(id = 2, name = "Saif Ali Khan", character = "Bhaira", order = 1),
                    ),
                    crew = listOf(
                        TmdbCrewMemberDto(id = 10, name = "Koratala Siva", job = "Director", department = "Directing"),
                    ),
                ),
                releaseDates = TmdbReleaseDatesEnvelopeDto(
                    results = listOf(
                        TmdbReleaseDatesCountryDto(
                            countryCode = "IN",
                            releaseDates = listOf(TmdbReleaseDateEntryDto(certification = "UA", releaseDate = "2024-09-27")),
                        ),
                    ),
                ),
            )

        override suspend fun getTrendingTv(timeWindow: String, language: String, page: Int): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getPopularTv(language: String, page: Int): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getAiringTodayTv(language: String, page: Int): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getOnTheAirTv(language: String, page: Int): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getTopRatedTv(language: String, page: Int): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun discoverTv(
            originCountry: String?,
            originalLanguage: String?,
            withGenres: String?,
            firstAirYear: Int?,
            firstAirDateGte: String?,
            sortBy: String,
            includeAdult: Boolean,
            language: String,
            page: Int,
        ): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getTvDetails(seriesId: Int, appendToResponse: String, language: String): TmdbTvDetailDto =
            TmdbTvDetailDto(
                id = seriesId,
                name = "Farzi",
                overview = "An artist gets pulled into the murky high stakes of a con job.",
                posterPath = "/farzi_poster.jpg",
                backdropPath = "/farzi_backdrop.jpg",
                firstAirDate = "2023-02-10",
                originalLanguage = "hi",
                episodeRunTime = listOf(55),
                voteAverage = 8.4,
                genres = listOf(TmdbGenreDto(80, "Crime"), TmdbGenreDto(18, "Drama")),
                createdBy = listOf(TmdbCreatorDto(1, "Raj Nidimoru"), TmdbCreatorDto(2, "Krishna D.K.")),
                seasons = listOf(
                    TmdbSeasonSummaryDto(id = 101, seasonNumber = 1, name = "Season 1", episodeCount = 2),
                ),
                credits = TmdbCreditsDto(
                    cast = listOf(
                        TmdbCastMemberDto(id = 11, name = "Shahid Kapoor", character = "Sunny", order = 0),
                        TmdbCastMemberDto(id = 12, name = "Vijay Sethupathi", character = "Michael", order = 1),
                    ),
                ),
            )

        override suspend fun getTvSeasonDetails(seriesId: Int, seasonNumber: Int, language: String): TmdbSeasonDetailDto =
            TmdbSeasonDetailDto(
                id = 101,
                seasonNumber = seasonNumber,
                name = "Season $seasonNumber",
                episodes = listOf(
                    TmdbEpisodeDto(
                        id = 1001,
                        episodeNumber = 1,
                        seasonNumber = seasonNumber,
                        name = "Artist",
                        overview = "Sunny struggles to keep his grandfather's printing press afloat.",
                        stillPath = "/farzi_s01e01.jpg",
                        airDate = "2023-02-10",
                        runtime = 56,
                    ),
                    TmdbEpisodeDto(
                        id = 1002,
                        episodeNumber = 2,
                        seasonNumber = seasonNumber,
                        name = "Laakh",
                        overview = "Sunny and Firoz test their first prototype.",
                        stillPath = "/farzi_s01e02.jpg",
                        airDate = "2023-02-10",
                        runtime = 54,
                    ),
                ),
            )

        override suspend fun searchMulti(query: String, includeAdult: Boolean, language: String, page: Int): TmdbPagedResponse<TmdbMultiSearchDto> {
            val items = if (page == 1) {
                listOf(
                    TmdbMultiSearchDto(
                        id = 901,
                        mediaType = "movie",
                        title = "Devara: Part 1",
                        posterPath = "/devara_poster.jpg",
                        backdropPath = "/devara_backdrop.jpg",
                        releaseDate = "2024-09-27",
                        originalLanguage = "te",
                        genreIds = listOf(28),
                        voteAverage = 7.9,
                    ),
                    TmdbMultiSearchDto(
                        id = 1501,
                        mediaType = "tv",
                        name = "Farzi",
                        posterPath = "/farzi_poster.jpg",
                        backdropPath = "/farzi_backdrop.jpg",
                        firstAirDate = "2023-02-10",
                        originalLanguage = "hi",
                        genreIds = listOf(80),
                        voteAverage = 8.4,
                    ),
                )
            } else {
                listOf(
                    TmdbMultiSearchDto(
                        id = 950,
                        mediaType = "movie",
                        title = "Page 2 Discovery Film",
                        posterPath = "/page2_poster.jpg",
                        backdropPath = "/page2_backdrop.jpg",
                        releaseDate = "2025-01-12",
                        originalLanguage = "te",
                        genreIds = listOf(18),
                        voteAverage = 7.2,
                    ),
                )
            }
            return TmdbPagedResponse(page = page, results = items, totalPages = 2, totalResults = 3)
        }

        override suspend fun searchMovies(
            query: String,
            primaryReleaseYear: Int?,
            includeAdult: Boolean,
            region: String,
            language: String,
            page: Int,
        ): TmdbPagedResponse<TmdbMovieDto> =
            TmdbPagedResponse(page = page, results = listOf(devaraDto))

        override suspend fun searchTv(
            query: String,
            firstAirDateYear: Int?,
            includeAdult: Boolean,
            language: String,
            page: Int,
        ): TmdbPagedResponse<TmdbTvDto> =
            TmdbPagedResponse(page = page, results = listOf(farziTvDto))

        override suspend fun getMovieGenres(language: String): TmdbGenreListResponse =
            TmdbGenreListResponse(listOf(TmdbGenreDto(28, "Action"), TmdbGenreDto(878, "Sci-Fi")))

        override suspend fun getTvGenres(language: String): TmdbGenreListResponse =
            TmdbGenreListResponse(listOf(TmdbGenreDto(18, "Drama"), TmdbGenreDto(80, "Crime")))
    }
}
