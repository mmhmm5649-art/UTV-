package com.example

import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.provider.StreamPreflightValidator
import com.example.data.provider.StreamSourceScorer
import com.example.data.provider.StreamingEngine
import com.example.data.provider.TvMazeMetadataProvider
import com.example.data.provider.WikimediaCommonsProvider
import com.example.data.remote.WikimediaCommonsApi
import com.example.data.remote.WikimediaDerivativeDto
import com.example.data.remote.WikimediaMetadataFieldDto
import com.example.data.remote.WikimediaPageDto
import com.example.data.remote.WikimediaQueryContainer
import com.example.data.remote.WikimediaQueryResponse
import com.example.data.remote.WikimediaTimedTextDto
import com.example.data.remote.WikimediaVideoInfoDto
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import com.example.domain.provider.PlaybackLookupQuery
import com.example.domain.provider.ProviderDescriptor
import com.example.domain.provider.ProviderTrustTier
import com.example.domain.provider.StreamingSourceAdapter
import com.example.domain.provider.TitleMatchVerifier
import com.example.player.DeviceCodecProfile
import com.example.ui.state.QualityTarget
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingEngineUnitTest {

    @Test
    fun titleMatchVerifier_rejectsUnrelatedTitlesAndTrailers() {
        assertTrue(TitleMatchVerifier.isStrictTitleMatch("Tears of Steel", "Tears of Steel (2012)", 2012, 2012))
        assertTrue(TitleMatchVerifier.isStrictTitleMatch("Night of the Living Dead", "Night of the Living Dead", 1968, 1968))
        assertFalse(
            "Different movie must NEVER match during cross-provider lookup",
            TitleMatchVerifier.isStrictTitleMatch("Tears of Steel", "Big Buck Bunny"),
        )
        assertFalse(
            "Year mismatch > 2 years must reject remake/unrelated film",
            TitleMatchVerifier.isStrictTitleMatch("The Jungle Book", "The Jungle Book", 1942, 2016),
        )

        val ep2 = Episode(
            id = "ep2",
            seriesId = "s1",
            seasonNumber = 1,
            episodeNumber = 2,
            title = "The Mystery Train",
            overview = "",
        )
        assertTrue(TitleMatchVerifier.isStrictTitleMatch("Sherlock Holmes", "Sherlock Holmes S01E02 The Mystery Train", targetEpisode = ep2))
        assertFalse(TitleMatchVerifier.isStrictTitleMatch("Sherlock Holmes", "Sherlock Holmes S01E05 Different Episode", targetEpisode = ep2))

        assertTrue(TitleMatchVerifier.isTrailerOrNonFeature("Movie Official Trailer (HD).mp4"))
        assertTrue(TitleMatchVerifier.isTrailerOrNonFeature("Behind the Scenes Featurette.mp4"))
        assertTrue(TitleMatchVerifier.isTrailerOrNonFeature("film_teaser_1080p.mp4"))
        assertFalse(TitleMatchVerifier.isTrailerOrNonFeature("Night_of_the_Living_Dead_1968.mp4"))
    }

    @Test
    fun wikimediaCommonsProvider_enforcesOpenLicenceAndExcludesTrailersAndNonCommercial() = runBlocking {
        val fakeApi = object : WikimediaCommonsApi {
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
            ): WikimediaQueryResponse {
                return WikimediaQueryResponse(
                    query = WikimediaQueryContainer(
                        pages = listOf(
                            WikimediaPageDto(
                                pageid = 101L,
                                title = "File:Tears of Steel Official Trailer.webm",
                                videoinfo = listOf(
                                    WikimediaVideoInfoDto(
                                        url = "https://upload.wikimedia.org/wikipedia/commons/t/trailer.webm",
                                        duration = 95.0,
                                        mime = "video/webm",
                                        thumburl = "https://upload.wikimedia.org/thumb.jpg",
                                        extmetadata = mapOf("LicenseShortName" to WikimediaMetadataFieldDto("CC BY 3.0")),
                                    ),
                                ),
                            ),
                            WikimediaPageDto(
                                pageid = 102L,
                                title = "File:NonCommercialClip.mp4",
                                videoinfo = listOf(
                                    WikimediaVideoInfoDto(
                                        url = "https://upload.wikimedia.org/wikipedia/commons/n/nc.mp4",
                                        duration = 300.0,
                                        mime = "video/mp4",
                                        thumburl = "https://upload.wikimedia.org/thumb2.jpg",
                                        extmetadata = mapOf("LicenseShortName" to WikimediaMetadataFieldDto("CC BY-NC 4.0")),
                                    ),
                                ),
                            ),
                            WikimediaPageDto(
                                pageid = 103L,
                                title = "File:Big Buck Bunny 1080p.webm",
                                videoinfo = listOf(
                                    WikimediaVideoInfoDto(
                                        url = "https://upload.wikimedia.org/wikipedia/commons/b/Big_Buck_Bunny.webm",
                                        duration = 596.0,
                                        height = 1080,
                                        mime = "video/webm",
                                        thumburl = "https://upload.wikimedia.org/bbb_thumb.jpg",
                                        derivatives = listOf(
                                            WikimediaDerivativeDto(
                                                src = "https://upload.wikimedia.org/wikipedia/commons/transcoded/bbb.720p.vp9.webm",
                                                type = "video/webm",
                                                height = 720,
                                            ),
                                            WikimediaDerivativeDto(
                                                src = "https://upload.wikimedia.org/wikipedia/commons/transcoded/bbb.720p.mp4",
                                                type = "video/mp4",
                                                height = 720,
                                            ),
                                        ),
                                        timedtext = listOf(
                                            WikimediaTimedTextDto(
                                                src = "https://commons.wikimedia.org/TimedText:Big_Buck_Bunny.en.vtt",
                                                lang = "en",
                                                label = "English",
                                            ),
                                        ),
                                        extmetadata = mapOf(
                                            "LicenseShortName" to WikimediaMetadataFieldDto("CC BY 3.0"),
                                            "ObjectName" to WikimediaMetadataFieldDto("Big Buck Bunny"),
                                            "DateTimeOriginal" to WikimediaMetadataFieldDto("2008-05-30"),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
            }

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

        val provider = WikimediaCommonsProvider(fakeApi)
        val results = provider.search("Big Buck Bunny")
        assertEquals(1, results.size)
        assertEquals("Big Buck Bunny", results.first().title)
        assertEquals(WikimediaCommonsProvider.PROVIDER_ID, results.first().providerId)
        assertTrue(results.first().directStreams.any { it.format == StreamFormat.MP4 })
        assertTrue(results.first().directStreams.any { it.format == StreamFormat.WEBM })
        assertEquals(1, results.first().directStreams.first().subtitles.size)

        // Cross-provider lookup must succeed for Big Buck Bunny and return 0 for unrelated movie
        val bbbQuery = PlaybackLookupQuery(
            mediaItem = OpenCinemaProvider().getAuthorizedOpenCinemaItems().first { it.id == "open_big_buck_bunny" },
        )
        val crossMatches = provider.searchAuthorizedSources(bbbQuery)
        assertTrue(crossMatches.isNotEmpty())

        val unrelatedQuery = PlaybackLookupQuery(
            mediaItem = OpenCinemaProvider().getAuthorizedOpenCinemaItems().first { it.id == "open_sintel" },
        )
        assertTrue(provider.searchAuthorizedSources(unrelatedQuery).isEmpty())
    }

    @Test
    fun providerAdapterRegistry_supportsExtensionsAndEnableDisableToggles() = runBlocking {
        val openCinema = OpenCinemaProvider()
        val registry = ProviderAdapterRegistry(listOf(openCinema))
        assertEquals(1, registry.enabledAdapters().size)

        val customExtension = object : StreamingSourceAdapter {
            override val providerId: String = "custom_open_ext"
            override val providerName: String = "Custom Open Extension"
            override val descriptor: ProviderDescriptor = ProviderDescriptor(
                providerId = providerId,
                providerName = providerName,
                licenceName = "CC0 1.0 Public Domain",
                apiTermsSummary = "Unit-tested extension adapter",
                supportedFormats = setOf(StreamFormat.HLS),
                supportsCrossProviderLookup = true,
                isUserExtension = true,
                trustTier = ProviderTrustTier.REGISTERED_EXTENSION,
                priorityOrder = 25,
            )

            override fun canHandle(mediaItem: MediaItem): Boolean = false

            override suspend fun resolveStreams(mediaItem: MediaItem, episode: Episode?): List<StreamSource> = emptyList()

            override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
                return if (query.mediaItem.title == "Sintel") {
                    listOf(
                        StreamSource(
                            url = "https://extension.example.org/sintel/master.m3u8",
                            format = StreamFormat.HLS,
                            providerId = providerId,
                            providerName = providerName,
                            qualityLabel = "1080p Extension HLS",
                            licenceLabel = descriptor.licenceName,
                        ),
                    )
                } else {
                    emptyList()
                }
            }
        }

        registry.registerProvider(customExtension)
        assertEquals(2, registry.enabledAdapters().size)

        val engine = StreamingEngine(registry = registry, preflightValidator = null)
        val sintel = openCinema.getAuthorizedOpenCinemaItems().first { it.id == "open_sintel" }
        val resolvedWithExt = engine.resolveSources(sintel)
        assertTrue(resolvedWithExt.any { it.providerId == "custom_open_ext" })

        // Disable custom extension and verify it is excluded from resolution
        registry.setEnabled("custom_open_ext", false)
        assertFalse(registry.isEnabled("custom_open_ext"))
        val resolvedWithoutExt = engine.resolveSources(sintel)
        assertTrue(resolvedWithoutExt.none { it.providerId == "custom_open_ext" })

        // Metadata-only TVmaze item must always resolve empty even with active cross-lookup extensions
        val tvMazeItem = sintel.copy(
            id = "tvmaze_99",
            providerId = TvMazeMetadataProvider.PROVIDER_ID,
            hasDirectPlayableStream = false,
            directStreams = emptyList(),
        )
        assertTrue(engine.resolveSources(tvMazeItem).isEmpty())
    }

    @Test
    fun streamPreflightValidator_validatesManifestAndContainerSignaturesViaRangeGet() = runBlocking {
        assertTrue(StreamPreflightValidator.validatePlaylistSignature(StreamFormat.HLS, "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000\n720p.m3u8"))
        assertFalse(StreamPreflightValidator.validatePlaylistSignature(StreamFormat.HLS, "<html><body>404</body></html>"))
        assertTrue(StreamPreflightValidator.validatePlaylistSignature(StreamFormat.DASH, "<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\">"))
        assertFalse(StreamPreflightValidator.validatePlaylistSignature(StreamFormat.DASH, "{\"error\":\"not found\"}"))
        assertEquals(12_345_678L, StreamPreflightValidator.parseTotalContentLength("2", "bytes 0-1/12345678"))

        val validMp4HeaderBytes = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x02, 0x00,
        )
        assertTrue(StreamPreflightValidator.hasValidMp4ContainerSignature(validMp4HeaderBytes))
        assertFalse(StreamPreflightValidator.hasValidMp4ContainerSignature("not_an_mp4_container".toByteArray()))

        val validWebmHeaderBytes = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x02, 0x03, 0x04)
        assertTrue(StreamPreflightValidator.hasValidEbmlSignature(validWebmHeaderBytes))

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    // Verify that validator NEVER trusts HTTP HEAD alone and always performs Range GET
                    assertEquals("GET", req.method)
                    val path = req.url.encodedPath
                    when {
                        path.endsWith("/valid.m3u8") -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/vnd.apple.mpegurl")
                            .body("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg0.ts".toResponseBody("application/vnd.apple.mpegurl".toMediaType()))
                            .build()
                        path.endsWith("/broken.m3u8") -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/vnd.apple.mpegurl")
                            .body("<html><body>Blocked</body></html>".toResponseBody("application/vnd.apple.mpegurl".toMediaType()))
                            .build()
                        path.endsWith("/tiny.mp4") -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "video/mp4")
                            .header("Content-Length", "512")
                            .body(validMp4HeaderBytes.toResponseBody("video/mp4".toMediaType()))
                            .build()
                        path.endsWith("/corrupt.mp4") -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Type", "video/mp4")
                            .header("Content-Range", "bytes 0-4095/52428800")
                            .body("plain text masquerading as mp4".toResponseBody("video/mp4".toMediaType()))
                            .build()
                        else -> Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Type", "video/mp4")
                            .header("Content-Range", "bytes 0-4095/52428800")
                            .body(validMp4HeaderBytes.toResponseBody("video/mp4".toMediaType()))
                            .build()
                    }
                },
            )
            .build()

        val validator = StreamPreflightValidator(fakeClient)
        val brokenHls = StreamSource(
            url = "https://cdn.example.org/broken.m3u8",
            format = StreamFormat.HLS,
            providerId = "test",
            providerName = "Test",
        )
        val tinyMp4 = StreamSource(
            url = "https://cdn.example.org/tiny.mp4",
            format = StreamFormat.MP4,
            providerId = "test",
            providerName = "Test",
        )
        val corruptMp4 = StreamSource(
            url = "https://cdn.example.org/corrupt.mp4",
            format = StreamFormat.MP4,
            providerId = "test",
            providerName = "Test",
        )
        val validHls = StreamSource(
            url = "https://cdn2.example.org/valid.m3u8",
            format = StreamFormat.HLS,
            providerId = "test",
            providerName = "Test",
        )
        val validMp4 = StreamSource(
            url = "https://cdn3.example.org/feature.mp4",
            format = StreamFormat.MP4,
            providerId = "test",
            providerName = "Test",
        )

        val outcome = validator.validateAndPrioritize(listOf(brokenHls, tinyMp4, corruptMp4, validHls, validMp4))
        assertEquals(2, outcome.prioritizedSources.size)
        assertTrue(outcome.prioritizedSources.any { it.url == validHls.url })
        assertTrue(outcome.prioritizedSources.any { it.url == validMp4.url })
        assertEquals(3, outcome.rejectedReasons.size)
    }

    @Test
    fun streamSourceScorer_ranksVerifiedDistinctHostsAndDataSaverAppropriately() {
        val codec = DeviceCodecProfile(
            supportedVideoCodecs = setOf("h264", "vp9"),
            supportedAudioCodecs = setOf("aac", "opus"),
            maxVideoWidth = 1920,
            maxVideoHeight = 1080,
        )
        val hdMp4 = StreamSource(
            url = "https://cdn-a.example.org/movie_1080p.mp4",
            format = StreamFormat.MP4,
            providerId = "p1",
            providerName = "P1",
            qualityLabel = "1080p MP4",
            httpStatusCode = 200,
        )
        val sameHostBackup = StreamSource(
            url = "https://cdn-a.example.org/movie_720p.mp4",
            format = StreamFormat.MP4,
            providerId = "p1",
            providerName = "P1",
            qualityLabel = "720p MP4",
        )
        val mobileMp4 = StreamSource(
            url = "https://cdn-b.example.org/movie_480p.mp4",
            format = StreamFormat.MP4,
            providerId = "p1",
            providerName = "P1",
            qualityLabel = "480p MP4",
            httpStatusCode = 200,
        )
        val hlsAdaptive = StreamSource(
            url = "https://cdn-c.example.org/master.m3u8",
            format = StreamFormat.HLS,
            providerId = "p1",
            providerName = "P1",
            qualityLabel = "Adaptive HLS",
            httpStatusCode = 200,
        )

        val autoRanked = StreamSourceScorer.scoreAndRank(
            sources = listOf(mobileMp4, sameHostBackup, hdMp4, hlsAdaptive),
            owningProviderId = "p1",
            preferredQuality = QualityTarget.AUTO,
            codecProfile = codec,
        )
        assertEquals(hlsAdaptive.url, autoRanked[0].url)
        // Distinct hosts (cdn-c, cdn-a, cdn-b) must precede duplicate cdn-a host for resilient failover
        assertNotNull(autoRanked.firstOrNull { it.url == hdMp4.url })
        assertEquals(sameHostBackup.url, autoRanked.last().url)

        val saverRanked = StreamSourceScorer.scoreAndRank(
            sources = listOf(hdMp4, mobileMp4),
            owningProviderId = "p1",
            preferredQuality = QualityTarget.DATA_SAVER,
            codecProfile = codec,
        )
        assertEquals(mobileMp4.url, saverRanked.first().url)
    }
}
