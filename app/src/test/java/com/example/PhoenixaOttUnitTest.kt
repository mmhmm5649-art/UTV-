package com.example

import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.ModernOpenCinemaProvider
import com.example.data.provider.NasaVideoProvider
import com.example.data.provider.OpenCinemaProvider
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
import com.example.data.remote.PeerTubeCaptionsResponse
import com.example.data.remote.PeerTubeVideoDetailDto
import com.example.data.remote.PeerTubeVideoListResponse
import com.example.data.remote.TvMazeApi
import com.example.data.remote.TvMazeEpisodeDto
import com.example.data.remote.TvMazeSearchResultDto
import com.example.data.remote.TvMazeShowDto
import com.example.data.remote.TvMazeWebScheduleDto
import com.example.data.remote.WikimediaCommonsApi
import com.example.data.remote.WikimediaQueryContainer
import com.example.data.remote.WikimediaQueryResponse
import com.example.data.repository.RealCatalogRepository
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.LanguageDiscoveryFilter
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.player.LanguageTrackDescriptor
import com.example.player.PlaybackLanguageManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoenixaOttUnitTest {

    @Test
    fun playbackLanguageManager_prioritizesTeluguAudioAndSubtitlesWhenGenuineTrackExists() {
        val tracks = listOf(
            LanguageTrackDescriptor(groupIndex = 0, trackIndex = 0, language = "eng", label = "English"),
            LanguageTrackDescriptor(groupIndex = 1, trackIndex = 0, language = "hin", label = "Hindi"),
            LanguageTrackDescriptor(groupIndex = 2, trackIndex = 0, language = "te", label = "Telugu Stereo"),
        )

        val selected = PlaybackLanguageManager.selectBestTrack(
            tracks = tracks,
            rememberedCode = null,
            preferredLanguage = AudioLanguage.TELUGU,
            secondaryFallback = AudioLanguage.ENGLISH,
        )

        assertEquals(2, selected?.groupIndex)
        assertEquals("te", selected?.language)
    }

    @Test
    fun playbackLanguageManager_neverFabricatesTeluguAndFallsBackCleanlyWhenAbsent() {
        val englishAndHindiOnly = listOf(
            LanguageTrackDescriptor(groupIndex = 0, trackIndex = 0, language = "fra", label = "French"),
            LanguageTrackDescriptor(groupIndex = 1, trackIndex = 0, language = "eng", label = "English Original"),
        )

        val selected = PlaybackLanguageManager.selectBestTrack(
            tracks = englishAndHindiOnly,
            rememberedCode = "tel",
            preferredLanguage = AudioLanguage.TELUGU,
            secondaryFallback = AudioLanguage.ENGLISH,
        )

        // Must cleanly fall back to English (groupIndex = 1), never fabricate Telugu
        assertEquals(1, selected?.groupIndex)
        assertEquals("eng", selected?.language)
        assertNull(
            PlaybackLanguageManager.selectBestTrack(
                tracks = emptyList(),
                rememberedCode = "tel",
                preferredLanguage = AudioLanguage.TELUGU,
            ),
        )
    }

    @Test
    fun playbackLanguageManager_remembersSeriesAudioAndNormalizesIsoTags() {
        assertEquals("tel", PlaybackLanguageManager.normalizeToIso639_2("te-IN"))
        assertEquals("tel", PlaybackLanguageManager.normalizeToIso639_2("Telugu"))
        assertEquals("hin", PlaybackLanguageManager.normalizeToIso639_2("hi"))
        assertEquals("tam", PlaybackLanguageManager.normalizeToIso639_2("ta-IN"))

        val tracks = listOf(
            LanguageTrackDescriptor(groupIndex = 0, trackIndex = 0, language = "te", label = "Telugu"),
            LanguageTrackDescriptor(groupIndex = 1, trackIndex = 0, language = "ta", label = "Tamil"),
        )

        // When series specifically remembered Tamil, honor per-series choice first
        val selected = PlaybackLanguageManager.selectBestTrack(
            tracks = tracks,
            rememberedCode = "tam",
            preferredLanguage = AudioLanguage.TELUGU,
        )
        assertEquals(1, selected?.groupIndex)
    }

    @Test
    fun mediaItem_languageAndDubbedFiltersEnforceTruthfulMetadata() {
        val originalTelugu = sampleMovie(
            id = "ia_tel_1",
            language = AudioLanguage.TELUGU,
            isDubbed = false,
            availableAudio = listOf("tel"),
        )
        val teluguDubbed = sampleMovie(
            id = "ia_tel_dub_1",
            language = AudioLanguage.ENGLISH,
            isDubbed = true,
            dubbedLanguages = setOf(AudioLanguage.TELUGU),
            availableAudio = listOf("eng", "tel"),
        )

        assertTrue(originalTelugu.matchesLanguageFilter(LanguageDiscoveryFilter.TELUGU))
        assertFalse(originalTelugu.matchesLanguageFilter(LanguageDiscoveryFilter.TELUGU_DUBBED))
        assertTrue(teluguDubbed.matchesLanguageFilter(LanguageDiscoveryFilter.TELUGU))
        assertTrue(teluguDubbed.matchesLanguageFilter(LanguageDiscoveryFilter.TELUGU_DUBBED))
        assertFalse(teluguDubbed.matchesLanguageFilter(LanguageDiscoveryFilter.HINDI_DUBBED))
        assertTrue(originalTelugu.matchesLanguageFilter(LanguageDiscoveryFilter.ALL))
    }

    @Test
    fun realCatalogRepository_buildsPopulatedInAppRailsAndRoutesArchiveClassicsToDedicatedClassicsBundle() = runBlocking {
        val fakeArchiveApi = object : InternetArchiveApi {
            override suspend fun searchItems(
                query: String,
                fields: List<String>,
                sort: String,
                rows: Int,
                page: Int,
                output: String,
            ): ArchiveSearchResponse {
                val lower = query.lowercase()
                val docs = when {
                    lower.contains("dubbed") && lower.contains("telugu") -> emptyList()
                    lower.contains("telugu") -> listOf(
                        ArchiveDocDto(
                            identifier = "classic_telugu_pd_1957",
                            title = "Mayabazar Archival Print",
                            description = "Public domain Telugu classic",
                            year = "1957",
                            language = "tel",
                            publicdate = "2026-01-12T00:00:00Z",
                        ),
                    )
                    lower.contains("classic_tv") -> listOf(
                        ArchiveDocDto(
                            identifier = "classic_tv_serial_1",
                            title = "Flash Gordon Serial",
                            description = "Public domain sci-fi serial",
                            year = "1936",
                            language = "eng",
                            publicdate = "2025-11-10T00:00:00Z",
                        ),
                    )
                    lower.contains("tamil") || lower.contains("malayalam") || lower.contains("kannada") -> emptyList()
                    else -> listOf(
                        ArchiveDocDto(
                            identifier = "night_of_living_dead_1968",
                            title = "Night of the Living Dead",
                            description = "Public domain horror classic",
                            year = "1968",
                            language = "eng",
                            publicdate = "2026-02-01T00:00:00Z",
                        ),
                    )
                }
                return ArchiveSearchResponse(ArchiveDocsContainer(numFound = docs.size, docs = docs))
            }

            override suspend fun getItemMetadata(identifier: String): ArchiveMetadataResponse {
                return ArchiveMetadataResponse(files = emptyList())
            }
        }

        val fakeNasaApi = object : NasaVideoApi {
            override suspend fun searchVideos(query: String, mediaType: String, page: Int): NasaSearchResponse =
                NasaSearchResponse(NasaCollectionDto())

            override suspend fun getAssetManifest(nasaId: String): NasaAssetResponse = NasaAssetResponse()
        }

        val fakeWikimediaApi = object : WikimediaCommonsApi {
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
            ): WikimediaQueryResponse = WikimediaQueryResponse(WikimediaQueryContainer())

            override suspend fun getVideoByTitle(
                action: String,
                titles: String,
                prop: String,
                viprop: String,
                metadataFilter: String,
                format: String,
                formatVersion: Int,
            ): WikimediaQueryResponse = WikimediaQueryResponse(WikimediaQueryContainer())
        }

        val fakePeerTubeApi = object : PeerTubeApi {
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

        val fakeTvMazeApi = object : TvMazeApi {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> = emptyList()
            override suspend fun searchShows(query: String): List<TvMazeSearchResultDto> = emptyList()
            override suspend fun getShowWithEmbeds(showId: Int, embeds: List<String>): TvMazeShowDto = TvMazeShowDto(id = showId)
            override suspend fun getShowEpisodes(showId: Int): List<TvMazeEpisodeDto> = emptyList()
            override suspend fun getWebSchedule(country: String?): List<TvMazeWebScheduleDto> = emptyList()
        }

        val repository = RealCatalogRepository(
            archiveProvider = InternetArchiveProvider(fakeArchiveApi),
            nasaProvider = NasaVideoProvider(fakeNasaApi),
            openCinemaProvider = OpenCinemaProvider(),
            wikimediaProvider = WikimediaCommonsProvider(fakeWikimediaApi),
            modernOpenCinemaProvider = ModernOpenCinemaProvider(fakePeerTubeApi, fakePeerTubeApi),
            tvMazeProvider = TvMazeMetadataProvider(fakeTvMazeApi),
            preflightValidator = null,
        )

        val bundle = repository.loadHomeCatalog(forceRefresh = true)

        assertTrue(bundle.rails.isNotEmpty())
        assertTrue(bundle.rails.all { it.items.isNotEmpty() })
        assertTrue(bundle.rails.any { it.id == "open_cinema_cc" })
        // Vintage archive films & classic TV serials must be separated into bundle.classicsItems
        assertFalse(bundle.rails.any { it.id == "classic_public_domain_archives" })
        assertTrue(bundle.classicsItems.any { it.title == "Mayabazar Archival Print" })
        assertTrue(bundle.classicsItems.any { it.title == "Flash Gordon Serial" })
        assertTrue(bundle.classicsItems.any { it.title == "Night of the Living Dead" })
    }

    private fun sampleMovie(
        id: String,
        language: AudioLanguage,
        isDubbed: Boolean,
        dubbedLanguages: Set<AudioLanguage> = emptySet(),
        availableAudio: List<String> = emptyList(),
    ): MediaItem = MediaItem(
        id = id,
        title = "Sample Film",
        mediaType = MediaType.MOVIE,
        overview = "Sample",
        releaseYear = 1960,
        durationMinutes = 110,
        rating = "Archive",
        qualityLabel = "HD",
        primaryLanguage = language,
        genres = listOf("Drama"),
        posterArtwork = ArtworkSource.LocalDrawable(android.R.drawable.ic_media_play),
        backdropArtwork = ArtworkSource.LocalDrawable(android.R.drawable.ic_media_play),
        providerId = "internet_archive",
        providerName = "Internet Archive",
        sourceIdentifier = id,
        licenceLabel = "Public Domain",
        hasDirectPlayableStream = true,
        isDubbed = isDubbed,
        dubbedLanguages = dubbedLanguages,
        availableAudioLanguages = availableAudio,
    )
}
