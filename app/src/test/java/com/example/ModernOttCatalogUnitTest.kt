package com.example

import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.ModernOpenCinemaProvider
import com.example.data.provider.NasaVideoProvider
import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.provider.StreamingEngine
import com.example.data.provider.TvMazeMetadataProvider
import com.example.data.provider.WikimediaCommonsProvider
import com.example.data.remote.ArchiveDocDto
import com.example.data.remote.ArchiveDocsContainer
import com.example.data.remote.ArchiveMetadataResponse
import com.example.data.remote.ArchiveSearchResponse
import com.example.data.remote.InternetArchiveApi
import com.example.data.remote.NasaAssetResponse
import com.example.data.remote.NasaCollectionDto
import com.example.data.remote.NasaSearchResponse
import com.example.data.remote.NasaVideoApi
import com.example.data.remote.PeerTubeApi
import com.example.data.remote.PeerTubeCaptionDto
import com.example.data.remote.PeerTubeCaptionsResponse
import com.example.data.remote.PeerTubeChannelDto
import com.example.data.remote.PeerTubeFileDto
import com.example.data.remote.PeerTubeLabelDto
import com.example.data.remote.PeerTubeLangDto
import com.example.data.remote.PeerTubeStreamingPlaylistDto
import com.example.data.remote.PeerTubeVideoDetailDto
import com.example.data.remote.PeerTubeVideoListResponse
import com.example.data.remote.PeerTubeVideoSummaryDto
import com.example.data.remote.TvMazeApi
import com.example.data.remote.TvMazeEpisodeDto
import com.example.data.remote.TvMazeImageDto
import com.example.data.remote.TvMazeScheduleEmbeddedDto
import com.example.data.remote.TvMazeSearchResultDto
import com.example.data.remote.TvMazeShowDto
import com.example.data.remote.TvMazeWebScheduleDto
import com.example.data.remote.WikimediaCommonsApi
import com.example.data.remote.WikimediaQueryResponse
import com.example.data.repository.RealCatalogRepository
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.StreamFormat
import com.example.domain.provider.ContentClassificationValidator
import com.example.domain.provider.TitleMatchVerifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernOttCatalogUnitTest {

    @Test
    fun inAppStreamingOnly_streamingEngineBlocksNonDirectPlayableItems() = runBlocking {
        val openCinema = OpenCinemaProvider()
        val registry = ProviderAdapterRegistry(listOf(openCinema))
        val engine = StreamingEngine(registry = registry, preflightValidator = null)

        val playable = openCinema.getAuthorizedOpenCinemaItems().first()
        assertEquals(PlaybackAvailabilityStatus.DIRECT_PLAYABLE, playable.resolvedAvailability)
        assertEquals("PLAYABLE IN UTV", playable.resolvedAvailability.badgeLabel)
        assertTrue(engine.resolveSources(playable).isNotEmpty())

        val metaOnly = playable.copy(
            id = "tvmaze_999",
            hasDirectPlayableStream = false,
            directStreams = emptyList(),
            availabilityStatus = PlaybackAvailabilityStatus.METADATA_ONLY,
        )
        assertEquals(PlaybackAvailabilityStatus.METADATA_ONLY, metaOnly.resolvedAvailability)
        assertEquals("UNPLAYABLE", metaOnly.resolvedAvailability.badgeLabel)
        assertTrue("StreamingEngine must NEVER fabricate streams for metadata-only items", engine.resolveSources(metaOnly).isEmpty())

        val unavailableItem = playable.copy(
            id = "unavail_1",
            availabilityStatus = PlaybackAvailabilityStatus.UNAVAILABLE,
        )
        assertEquals(PlaybackAvailabilityStatus.UNAVAILABLE, unavailableItem.resolvedAvailability)
        assertTrue(engine.resolveSources(unavailableItem).isEmpty())
    }

    @Test
    fun contentClassificationValidator_enforcesInAppPlayableMovieSeriesClassicsAndHeroRules() {
        val dummyArt = ArtworkSource.LocalDrawable(android.R.drawable.ic_media_play)

        // 1. Direct playable modern movie with verified backdrop -> valid Modern Movie & Featured Hero
        val playableFilm = MediaItem(
            id = "open_feature_1",
            title = "Cosmos Laundromat",
            mediaType = MediaType.MOVIE,
            overview = "A Blender Studio open science-fiction animated movie.",
            releaseYear = 2015,
            durationMinutes = 12,
            rating = "8.3",
            qualityLabel = "1080p HLS",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Sci-Fi", "Animation"),
            posterArtwork = dummyArt,
            backdropArtwork = dummyArt,
            providerId = OpenCinemaProvider.PROVIDER_ID,
            providerName = "Open Cinema (CC BY)",
            sourceIdentifier = "cosmos_laundromat",
            licenceLabel = "Creative Commons Attribution 4.0",
            hasDirectPlayableStream = true,
            availabilityStatus = PlaybackAvailabilityStatus.DIRECT_PLAYABLE,
            contentClassification = ContentClassification.FEATURE_FILM,
            hasVerifiedBackdrop = true,
        )
        assertTrue(ContentClassificationValidator.isEligibleForMovieCatalog(playableFilm))
        assertTrue(ContentClassificationValidator.isEligibleForModernMovieCatalog(playableFilm))
        assertFalse(ContentClassificationValidator.isClassicOrArchival(playableFilm))
        assertFalse(ContentClassificationValidator.isEligibleForTvSeriesCatalog(playableFilm))
        assertTrue(ContentClassificationValidator.isEligibleForFeaturedHero(playableFilm))

        // 2. Vintage cartoon with recent upload date (e.g. Popeye 1937) -> flagged as Classic, blocked from Modern Movies & Hero
        val vintageCartoon = playableFilm.copy(
            id = "pt_popeye_1937",
            title = "Popeye the Sailor Meets Sindbad the Sailor (1937)",
            releaseYear = 2024, // upload date on PeerTube, but title has (1937)
        )
        assertEquals(1937, ContentClassificationValidator.extractEmbeddedTitleYear(vintageCartoon.title))
        assertTrue(ContentClassificationValidator.isClassicOrArchival(vintageCartoon))
        assertFalse(ContentClassificationValidator.isEligibleForModernMovieCatalog(vintageCartoon))
        assertFalse(ContentClassificationValidator.isEligibleForFeaturedHero(vintageCartoon))

        // 3. Classic TV series (Mahabharat / Lone Ranger) -> flagged as Classic
        val classicTv = playableFilm.copy(
            id = "ia_mahabharat",
            title = "Mahabharat Episode 01",
            mediaType = MediaType.TV_SERIES,
            providerId = InternetArchiveProvider.PROVIDER_ID,
            contentClassification = ContentClassification.TV_SERIES,
            isArchivalClassic = true,
        )
        assertTrue(ContentClassificationValidator.isClassicOrArchival(classicTv))
        assertFalse(ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(classicTv))
        assertFalse(ContentClassificationValidator.isEligibleForFeaturedHero(classicTv))

        // 4. Livestream (e.g., Blender Today LIVE #294) -> blocked everywhere
        assertTrue(
            ContentClassificationValidator.isLivestreamOrNonMovieVideo(
                title = "PAINT features + Bye 2026 - Blender Today LIVE #294",
                description = "Weekly community livestream Q&A",
                categoryLabel = "Education",
                isLive = true,
            ),
        )
        val disguisedLivestream = playableFilm.copy(
            id = "pt_blender_live",
            title = "PAINT features + Bye 2026 - Blender Today LIVE #294",
        )
        assertFalse(ContentClassificationValidator.isEligibleForMovieCatalog(disguisedLivestream))
        assertFalse(ContentClassificationValidator.isEligibleForFeaturedHero(disguisedLivestream))

        // 5. Tutorial / devlog -> blocked everywhere
        assertTrue(
            ContentClassificationValidator.isLivestreamOrNonMovieVideo(
                title = "Geometry Nodes Rigging Tutorial - Lesson 4",
                description = "How to rig characters step by step",
                categoryLabel = "How To",
            ),
        )
    }

    @Test
    fun modernOpenCinemaProvider_filtersLivestreamsTutorialsRipsClassicsAndUnknownLicences() = runBlocking {
        val fakeApi = object : PeerTubeApi {
            override suspend fun getVideos(
                count: Int,
                sort: String,
                categoryOneOf: Int?,
                startDate: String?,
                languageOneOf: String?,
                nsfw: String,
            ): PeerTubeVideoListResponse = PeerTubeVideoListResponse(
                total = 6,
                data = listOf(
                    PeerTubeVideoSummaryDto(
                        id = 1L,
                        uuid = "singularity-2026",
                        name = "SINGULARITY - Blender Open Movie",
                        duration = 740,
                        publishedAt = "2026-05-15T10:00:00Z",
                        thumbnailPath = "/static/thumbs/singularity.jpg",
                        licence = PeerTubeLabelDto(id = 1, label = "Attribution"),
                        channel = PeerTubeChannelDto(displayName = "Blender Studio", host = "video.blender.org"),
                    ),
                    PeerTubeVideoSummaryDto(
                        id = 2L,
                        uuid = "blender-today-live-294",
                        name = "PAINT features + Bye 2026 - Blender Today LIVE #294",
                        duration = 3600,
                        isLive = false,
                        publishedAt = "2026-06-05T10:00:00Z",
                        licence = PeerTubeLabelDto(id = 1, label = "Attribution"),
                        channel = PeerTubeChannelDto(displayName = "Blender", host = "video.blender.org"),
                    ),
                    PeerTubeVideoSummaryDto(
                        id = 3L,
                        uuid = "popeye-1937",
                        name = "Popeye the Sailor (1937) Restored Cartoon",
                        duration = 980,
                        publishedAt = "2026-04-10T10:00:00Z",
                        licence = PeerTubeLabelDto(id = 7, label = "Public Domain Dedication"),
                        channel = PeerTubeChannelDto(displayName = "Classic Toons", host = "tube.example.org"),
                    ),
                    PeerTubeVideoSummaryDto(
                        id = 4L,
                        uuid = "rigging-tutorial-1",
                        name = "Geometry Nodes Walkthrough Tutorial",
                        duration = 1200,
                        publishedAt = "2026-06-04T10:00:00Z",
                        licence = PeerTubeLabelDto(id = 1, label = "Attribution"),
                        channel = PeerTubeChannelDto(displayName = "Blender Studio", host = "video.blender.org"),
                    ),
                    PeerTubeVideoSummaryDto(
                        id = 5L,
                        uuid = "rip-upload-1",
                        name = "New Release 2026 1080p HDRip x264 ESub",
                        duration = 7200,
                        publishedAt = "2026-06-01T10:00:00Z",
                        licence = PeerTubeLabelDto(id = 1, label = "Attribution"),
                        channel = PeerTubeChannelDto(displayName = "Unofficial", host = "tube.example.org"),
                    ),
                    PeerTubeVideoSummaryDto(
                        id = 6L,
                        uuid = "unknown-lic-1",
                        name = "Commercial Show Upload",
                        duration = 1500,
                        publishedAt = "2026-06-02T10:00:00Z",
                        licence = PeerTubeLabelDto(id = 0, label = "Unknown"),
                        channel = PeerTubeChannelDto(displayName = "Random", host = "tube.example.org"),
                    ),
                ),
            )

            override suspend fun searchVideos(
                search: String?,
                categoryOneOf: Int?,
                startDate: String?,
                languageOneOf: String?,
                count: Int,
                sort: String,
                nsfw: String,
            ): PeerTubeVideoListResponse = PeerTubeVideoListResponse()

            override suspend fun getVideoDetailsByUrl(url: String): PeerTubeVideoDetailDto = PeerTubeVideoDetailDto(
                id = 1L,
                uuid = "singularity-2026",
                name = "SINGULARITY - Blender Open Movie",
                duration = 740,
                licence = PeerTubeLabelDto(id = 1, label = "Attribution"),
                streamingPlaylists = listOf(
                    PeerTubeStreamingPlaylistDto(
                        type = 1,
                        playlistUrl = "https://video.blender.org/static/streaming-playlists/hls/singularity/master.m3u8",
                    ),
                ),
                files = listOf(
                    PeerTubeFileDto(
                        fileUrl = "https://video.blender.org/static/web-videos/singularity-1080p.mp4",
                        resolution = PeerTubeLabelDto(id = 1080, label = "1080p"),
                    ),
                ),
            )

            override suspend fun getVideoCaptionsByUrl(url: String): PeerTubeCaptionsResponse = PeerTubeCaptionsResponse(
                total = 1,
                data = listOf(
                    PeerTubeCaptionDto(
                        language = PeerTubeLangDto(id = "en", label = "English"),
                        captionPath = "/lazy-static/captions/singularity-en.vtt",
                    ),
                ),
            )
        }

        val provider = ModernOpenCinemaProvider(blenderApi = fakeApi, sepiaApi = fakeApi)
        val films = provider.fetchModernOpenFilms(limit = 10)
        // Popeye (1937) must be excluded from fetchModernOpenFilms so vintage cartoons never pollute modern rails
        assertEquals(1, films.size)
        assertEquals("SINGULARITY - Blender Open Movie", films.first().title)
        assertEquals(ContentClassification.PUBLIC_DOMAIN_SHORT, films.first().contentClassification)
        assertFalse(films.first().isCommercialRelease)
        assertEquals(PlaybackAvailabilityStatus.DIRECT_PLAYABLE, films.first().resolvedAvailability)

        val streams = provider.resolveStreams(films.first(), null)
        assertEquals(2, streams.size)
        assertEquals(StreamFormat.HLS, streams[0].format)
        assertEquals(StreamFormat.MP4, streams[1].format)
        assertEquals("https://video.blender.org/lazy-static/captions/singularity-en.vtt", streams[0].subtitles.first().url)
    }

    @Test
    fun internetArchiveProvider_filtersCommercialRipsAndKeepsVintageReleaseYearHonest() = runBlocking {
        assertTrue(TitleMatchVerifier.isLikelyCommercialRip("Pushpa 2 1080p HDRip x264 ESub"))
        assertTrue(TitleMatchVerifier.isLikelyCommercialRip("Movie Title WEB-DL 1.4 GB HEVC"))
        assertFalse(TitleMatchVerifier.isLikelyCommercialRip("Night of the Living Dead (1968 Public Domain)"))

        val fakeIa = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse = ArchiveSearchResponse(
                response = ArchiveDocsContainer(
                    numFound = 2,
                    docs = listOf(
                        ArchiveDocDto(
                            identifier = "unofficial_rip_1",
                            title = "Blockbuster Movie 2025 BluRay HDRip x264",
                            year = "2025",
                            publicdate = "2026-01-01T00:00:00Z",
                        ),
                        ArchiveDocDto(
                            identifier = "classic_noir_1948",
                            title = "Detour Classic Noir",
                            year = "1945",
                            language = "eng",
                            publicdate = "2026-02-15T00:00:00Z",
                        ),
                    ),
                ),
            )

            override suspend fun getItemMetadata(identifier: String): ArchiveMetadataResponse = ArchiveMetadataResponse()
        }

        val iaProvider = InternetArchiveProvider(fakeIa)
        val movies = iaProvider.fetchFeatureFilms()
        assertEquals(1, movies.size)
        assertEquals(1945, movies.first().releaseYear)
        assertEquals(ContentClassification.ARCHIVAL_CLASSIC, movies.first().contentClassification)
        assertTrue(movies.first().isArchivalClassic)
    }

    @Test
    fun realCatalogRepository_separatesClassicsIntoDedicatedSectionAndKeepsHomeStrictlyModern() = runBlocking {
        val fakeIa = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse = ArchiveSearchResponse(
                ArchiveDocsContainer(
                    2,
                    listOf(
                        ArchiveDocDto(identifier = "ia_1939", title = "Vintage Archive 1939", year = "1939"),
                        ArchiveDocDto(identifier = "mahabharat_ep1", title = "Mahabharat Episode 1", year = "1988"),
                    ),
                ),
            )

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
            override suspend fun getWebSchedule(country: String?): List<TvMazeWebScheduleDto> = listOf(
                TvMazeWebScheduleDto(
                    id = 1001,
                    name = "Episode 1",
                    airdate = "2026-03-01",
                    embedded = TvMazeScheduleEmbeddedDto(
                        show = TvMazeShowDto(
                            id = 501,
                            name = "Cyber Frontier 2026",
                            language = "English",
                            premiered = "2026-03-01",
                            genres = listOf("Sci-Fi", "Drama"),
                            image = TvMazeImageDto(
                                medium = "https://static.tvmaze.com/uploads/images/medium_portrait/501.jpg",
                                original = "https://static.tvmaze.com/uploads/images/original_untouched/501.jpg",
                            ),
                            summary = "<p>A modern 2026 sci-fi web series.</p>",
                        ),
                    ),
                ),
            )
        }

        val repo = RealCatalogRepository(
            archiveProvider = InternetArchiveProvider(fakeIa),
            nasaProvider = NasaVideoProvider(fakeNasa),
            openCinemaProvider = OpenCinemaProvider(),
            wikimediaProvider = WikimediaCommonsProvider(fakeWm),
            modernOpenCinemaProvider = ModernOpenCinemaProvider(fakePt, fakePt),
            tvMazeProvider = TvMazeMetadataProvider(fakeTvMaze),
            preflightValidator = null,
        )

        val bundle = repo.loadHomeCatalog(forceRefresh = true)
        assertTrue(bundle.featured.isNotEmpty())
        assertTrue(
            "Featured Hero must contain ONLY directly playable modern movies and ZERO classics",
            bundle.featured.all {
                it.hasDirectPlayableStream &&
                    it.resolvedAvailability == PlaybackAvailabilityStatus.DIRECT_PLAYABLE &&
                    it.mediaType == MediaType.MOVIE &&
                    !ContentClassificationValidator.isClassicOrArchival(it)
            },
        )
        assertTrue(
            "Modern Home rails must NEVER contain Internet Archive or classic items",
            bundle.rails.flatMap { it.items }.none { ContentClassificationValidator.isClassicOrArchival(it) },
        )
        assertTrue(
            "Vintage Archive 1939 and Mahabharat must be isolated in bundle.classicsItems",
            bundle.classicsItems.any { it.title == "Vintage Archive 1939" } &&
                bundle.classicsItems.any { it.title == "Mahabharat Episode 1" },
        )
        assertEquals("open_cinema_cc", bundle.rails.first().id)
        assertTrue(bundle.rails.any { it.id == "latest_web_series_guide" })
    }
}
