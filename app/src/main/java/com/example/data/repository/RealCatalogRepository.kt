package com.example.data.repository

import com.example.data.local.CachedCatalogItemEntity
import com.example.data.local.CatalogCacheDao
import com.example.data.provider.InternetArchiveProvider
import com.example.data.provider.ModernOpenCinemaProvider
import com.example.data.provider.NasaVideoProvider
import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.provider.StreamPreflightValidator
import com.example.data.provider.StreamingEngine
import com.example.data.provider.TvMazeMetadataProvider
import com.example.data.provider.WikimediaCommonsProvider
import com.example.data.remote.UtvNetworkClient
import com.example.data.tmdb.TmdbCatalogProvider
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentRail
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.RailStyle
import com.example.domain.model.Season
import com.example.domain.model.StreamSource
import com.example.domain.model.UserProfile
import com.example.domain.provider.ContentClassificationValidator
import com.example.domain.provider.ProviderAdapterState
import com.example.domain.provider.TitleMatchVerifier
import com.example.player.HardwareCodecCapabilities
import com.example.ui.state.QualityTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * In-App Streaming & TMDB Discovery Repository for UTV:
 * - Integrates complete TMDB (v4 Bearer Read Access Token + v3 API Key fallback) discovery for:
 *   Trending Movies, Latest Releases, Popular Movies, Telugu Movies, Hindi Movies, English Movies,
 *   Telugu Dubbed Discovery, Hindi Dubbed Discovery, Trending Web Series, Popular Web Series, and
 *   Upcoming Movies, plus global search, filters, pagination, and Room database caching.
 * - Preserves verified in-app playback via Open Cinema (Blender Studio CC BY HLS/DASH/MP4),
 *   Modern Open Cinema Regional Feeds (PeerTube/SepiaSearch), NASA HD, Wikimedia Commons, and
 *   Internet Archive.
 * - Enforces strict playback integrity: TMDB items are marked `METADATA_ONLY` (`UNPLAYABLE` badge)
 *   unless cross-matched to a verified authorized direct stream via [TitleMatchVerifier.isStrictTitleMatch].
 * - Separates ALL classic television (Mahabharat, The Lone Ranger, OMAR, Hatim), old cartoons
 *   (Popeye 1937, Steamboat Willie 1928), Internet Archive cinema, and pre-2000 public-domain
 *   reels into [HomeCatalogBundle.classicsItems] for the dedicated Classics section.
 */
class RealCatalogRepository(
    private val archiveProvider: InternetArchiveProvider = InternetArchiveProvider(UtvNetworkClient.internetArchiveApi),
    private val nasaProvider: NasaVideoProvider = NasaVideoProvider(UtvNetworkClient.nasaVideoApi),
    private val openCinemaProvider: OpenCinemaProvider = OpenCinemaProvider(),
    private val wikimediaProvider: WikimediaCommonsProvider = WikimediaCommonsProvider(UtvNetworkClient.wikimediaCommonsApi),
    private val modernOpenCinemaProvider: ModernOpenCinemaProvider = ModernOpenCinemaProvider(
        blenderApi = UtvNetworkClient.blenderPeerTubeApi,
        sepiaApi = UtvNetworkClient.sepiaSearchApi,
    ),
    private val preflightValidator: StreamPreflightValidator? = StreamPreflightValidator(),
    private val tvMazeProvider: TvMazeMetadataProvider = TvMazeMetadataProvider(UtvNetworkClient.tvMazeApi),
    private val tmdbProvider: TmdbCatalogProvider = TmdbCatalogProvider(UtvNetworkClient.tmdbApi),
    private val catalogCacheDao: CatalogCacheDao? = null,
    private val extensionDao: com.example.data.local.ExtensionDao? = null,
) : CatalogRepository {

    val adapterRegistry = ProviderAdapterRegistry(
        initialProviders = listOf(
            openCinemaProvider,
            modernOpenCinemaProvider,
            nasaProvider,
            wikimediaProvider,
            archiveProvider,
        ),
    )

    val extensionManager: com.example.data.extension.ExtensionManager? = extensionDao?.let { dao ->
        com.example.data.extension.ExtensionManager(
            extensionDao = dao,
            providerAdapterRegistry = adapterRegistry,
        )
    }

    private val streamingEngine = StreamingEngine(
        registry = adapterRegistry,
        preflightValidator = preflightValidator,
        codecProfileProvider = { HardwareCodecCapabilities.detect() },
    )

    override val providerAdapters: StateFlow<List<ProviderAdapterState>>
        get() = adapterRegistry.adapterStates

    override val tmdbAuthStatusLabel: String
        get() = tmdbProvider.authMode.statusLabel

    override fun setProviderAdapterEnabled(providerId: String, enabled: Boolean) {
        adapterRegistry.setEnabled(providerId, enabled)
    }

    @Volatile
    private var cachedHomeBundle: HomeCatalogBundle? = null
    private val detailsCache = mutableMapOf<String, MediaItem>()

    override suspend fun loadHomeCatalog(forceRefresh: Boolean): HomeCatalogBundle = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedHomeBundle?.let { return@withContext it }
        }

        extensionManager?.initialize()

        val extensionItems = extensionManager?.discoverExtensionCatalogItems(includeDemo = false).orEmpty()
        val extensionMovies = extensionItems.filter { it.mediaType == MediaType.MOVIE }
        val extensionWebSeries = extensionItems.filter { it.mediaType == MediaType.TV_SERIES }

        val openCinema = (openCinemaProvider.getAuthorizedOpenCinemaItems() + extensionMovies).distinctBy { it.id }
        val openWebSeries = (openCinemaProvider.getAuthorizedOpenWebSeriesItems() + extensionWebSeries).distinctBy { it.id }
        val tmdbActive = tmdbProvider.isConfigured

        val bundle = coroutineScope {
            val modernOpenDeferred = async { modernOpenCinemaProvider.fetchModernOpenFilms(limit = 18) }
            val modernTeluguDeferred = async { modernOpenCinemaProvider.fetchModernRegionalFilms("te", "film short cinema", limit = 8) }
            val modernHindiDeferred = async { modernOpenCinemaProvider.fetchModernRegionalFilms("hi", "film short cinema", limit = 8) }
            val nasaDeferred = async { nasaProvider.fetchDocumentaries("earth") }
            val wikimediaDeferred = async { wikimediaProvider.fetchOpenArchiveFilms(limit = 12) }
            val modernSeriesDeferred = async { tvMazeProvider.fetchModernWebSeries(limit = 18) }

            // TMDB Discovery Rails (executed in parallel when TMDB v4 or v3 credentials are configured)
            val tmdbTrendingMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_trending_movies", forceRefresh) { tmdbProvider.fetchTrendingMovies(page = 1) } else emptyList()
            }
            val tmdbLatestReleasesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_latest_releases", forceRefresh) { tmdbProvider.fetchLatestReleases(page = 1) } else emptyList()
            }
            val tmdbPopularMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_popular_movies", forceRefresh) { tmdbProvider.fetchPopularMovies(page = 1) } else emptyList()
            }
            val tmdbTeluguMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_telugu_movies", forceRefresh) { tmdbProvider.fetchRegionalMovies("te", page = 1) } else emptyList()
            }
            val tmdbHindiMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_hindi_movies", forceRefresh) { tmdbProvider.fetchRegionalMovies("hi", page = 1) } else emptyList()
            }
            val tmdbEnglishMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_english_movies", forceRefresh) { tmdbProvider.fetchRegionalMovies("en", page = 1) } else emptyList()
            }
            val tmdbTeluguDubbedDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_telugu_dubbed", forceRefresh) { tmdbProvider.fetchDubbedDiscoveryMovies(AudioLanguage.TELUGU, page = 1) } else emptyList()
            }
            val tmdbHindiDubbedDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_hindi_dubbed", forceRefresh) { tmdbProvider.fetchDubbedDiscoveryMovies(AudioLanguage.HINDI, page = 1) } else emptyList()
            }
            val tmdbTrendingTvDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_trending_tv", forceRefresh) { tmdbProvider.fetchTrendingWebSeries(page = 1) } else emptyList()
            }
            val tmdbPopularTvDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_popular_tv", forceRefresh) { tmdbProvider.fetchPopularWebSeries(page = 1) } else emptyList()
            }
            val tmdbUpcomingMoviesDef = async {
                if (tmdbActive) fetchWithRoomCache("tmdb_upcoming_movies", forceRefresh) { tmdbProvider.fetchUpcomingMovies(page = 1) } else emptyList()
            }

            // Archival & Classic cinema / Classic TV fetched specifically for the dedicated Classics section
            val teluguArchiveDeferred = async { archiveProvider.fetchLanguageMovies(AudioLanguage.TELUGU, rows = 14) }
            val hindiArchiveDeferred = async { archiveProvider.fetchLanguageMovies(AudioLanguage.HINDI, rows = 14) }
            val southArchiveDeferred = async {
                archiveProvider.fetchLanguageMovies(AudioLanguage.TAMIL, rows = 8) +
                    archiveProvider.fetchLanguageMovies(AudioLanguage.MALAYALAM, rows = 6) +
                    archiveProvider.fetchLanguageMovies(AudioLanguage.KANNADA, rows = 6)
            }
            val englishArchiveDeferred = async { archiveProvider.fetchFeatureFilms(sort = "downloads desc", rows = 16) }
            val classicTvDeferred = async { archiveProvider.fetchClassicTvSeries(rows = 16, sort = "downloads desc") }

            val modernOpenRaw = modernOpenDeferred.await()
            val modernTeluguRaw = modernTeluguDeferred.await()
            val modernHindiRaw = modernHindiDeferred.await()
            val nasaDocsRaw = nasaDeferred.await()
            val wikimediaRaw = wikimediaDeferred.await()
            val modernWebSeriesRaw = modernSeriesDeferred.await()
            val teluguArchiveRaw = teluguArchiveDeferred.await()
            val hindiArchiveRaw = hindiArchiveDeferred.await()

            val archivePoolRaw = (
                teluguArchiveRaw +
                    hindiArchiveRaw +
                    southArchiveDeferred.await() +
                    englishArchiveDeferred.await() +
                    classicTvDeferred.await()
                ).distinctBy { it.id }

            // Pool of verified direct-playable open movies for cross-matching TMDB discovery titles
            val verifiedPlayablePool = (
                openCinema + modernOpenRaw + modernTeluguRaw + modernHindiRaw + nasaDocsRaw + wikimediaRaw
                ).filter { ContentClassificationValidator.isEligibleForModernMovieCatalog(it) }

            val tmdbTrendingMovies = tmdbTrendingMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbLatestReleases = tmdbLatestReleasesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbPopularMovies = tmdbPopularMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbTeluguMovies = tmdbTeluguMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbHindiMovies = tmdbHindiMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbEnglishMovies = tmdbEnglishMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbTeluguDubbed = tmdbTeluguDubbedDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbHindiDubbed = tmdbHindiDubbedDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }
            val tmdbTrendingTv = tmdbTrendingTvDef.await()
                .filter { ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(it) }
            val tmdbPopularTv = tmdbPopularTvDef.await()
                .filter { ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(it) }
            val tmdbUpcomingMovies = tmdbUpcomingMoviesDef.await()
                .map { crossMatchPlayableStream(it, verifiedPlayablePool) }
                .filter { ContentClassificationValidator.isEligibleForModernMovieDirectory(it) }

            // Partition strictly: Classics vs Modern
            val allCandidateMovies = (
                openCinema + modernOpenRaw + modernTeluguRaw + modernHindiRaw +
                    teluguArchiveRaw + hindiArchiveRaw + nasaDocsRaw + wikimediaRaw
                )
                .filter { ContentClassificationValidator.isEligibleForMovieCatalog(it) }
                .distinctBy { it.id }

            val modernOpenCinemaMovies = (openCinema + modernOpenRaw)
                .filter { ContentClassificationValidator.isEligibleForModernMovieCatalog(it) }
                .distinctBy { it.id }
                .sortedByDescending { it.releaseYear ?: 0 }

            val modernRegionalMovies = (modernTeluguRaw + modernHindiRaw + teluguArchiveRaw + hindiArchiveRaw)
                .filter { ContentClassificationValidator.isEligibleForModernMovieCatalog(it) }
                .distinctBy { it.id }
                .sortedByDescending { it.releaseYear ?: 0 }

            val modernDocumentaries = (nasaDocsRaw + wikimediaRaw)
                .filter { ContentClassificationValidator.isEligibleForModernMovieCatalog(it) }
                .distinctBy { it.id }
                .sortedByDescending { it.releaseYear ?: 0 }

            val modernWebSeries = (openWebSeries + tmdbTrendingTv + tmdbPopularTv + modernWebSeriesRaw)
                .filter { ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(it) }
                .distinctBy { it.id }
                .sortedByDescending { it.hasDirectPlayableStream }

            // Collect ALL classic items (pre-2000 reels, cartoons, Internet Archive classic films, Classic TV series)
            val classicMoviesFromOpenFeeds = allCandidateMovies.filter { ContentClassificationValidator.isClassicOrArchival(it) }
            val classicArchiveMovies = archivePoolRaw
                .filter { ContentClassificationValidator.isClassicOrArchival(it) && ContentClassificationValidator.isEligibleForMovieCatalog(it) }
            val classicArchiveTv = archivePoolRaw
                .filter { ContentClassificationValidator.isClassicOrArchival(it) && ContentClassificationValidator.isEligibleForTvSeriesCatalog(it) }
            val classicsPool = (classicArchiveTv + classicArchiveMovies + classicMoviesFromOpenFeeds)
                .distinctBy { it.id }

            val rails = buildList {
                if (modernOpenCinemaMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "open_cinema_cc",
                            title = "Modern Open Cinema & Studio Films",
                            subtitle = "Adaptive HLS, DASH & MP4 Creative Commons films streaming directly inside UTV",
                            style = RailStyle.SPOTLIGHT_WIDE,
                            items = modernOpenCinemaMovies,
                        ),
                    )
                }
                if (tmdbTrendingMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "trending_movies",
                            title = "Trending Movies",
                            subtitle = "This week's trending cinema via TMDB",
                            items = tmdbTrendingMovies,
                        ),
                    )
                }
                if (tmdbLatestReleases.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "latest_releases",
                            title = "Latest Releases",
                            subtitle = "Recently released movies in India (region=IN)",
                            items = tmdbLatestReleases,
                        ),
                    )
                }
                if (tmdbPopularMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "popular_movies",
                            title = "Popular Movies",
                            subtitle = "Popular theatrical & OTT releases via TMDB",
                            items = tmdbPopularMovies,
                        ),
                    )
                }
                if (modernRegionalMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "modern_regional_open",
                            title = "Telugu & Hindi Open Cinema",
                            subtitle = "Recent post-2020 open-licence films streaming natively in UTV",
                            items = modernRegionalMovies,
                        ),
                    )
                }
                if (tmdbTeluguMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "telugu_movies",
                            title = "Telugu Movies",
                            subtitle = "Original Telugu (te) theatrical & OTT releases via TMDB",
                            items = tmdbTeluguMovies,
                        ),
                    )
                }
                if (tmdbHindiMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "hindi_movies",
                            title = "Hindi Movies",
                            subtitle = "Original Hindi (hi) theatrical & OTT releases via TMDB",
                            items = tmdbHindiMovies,
                        ),
                    )
                }
                if (tmdbEnglishMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "english_movies",
                            title = "English Movies",
                            subtitle = "Original English (en) feature films via TMDB",
                            items = tmdbEnglishMovies,
                        ),
                    )
                }
                if (tmdbTeluguDubbed.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "telugu_dubbed_discovery",
                            title = "Telugu Dubbed Discovery",
                            subtitle = "Pan-India & global releases localized for Telugu discovery (audio unverified until stream resolved)",
                            items = tmdbTeluguDubbed,
                        ),
                    )
                }
                if (tmdbHindiDubbed.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "hindi_dubbed_discovery",
                            title = "Hindi Dubbed Discovery",
                            subtitle = "Pan-India & global releases localized for Hindi discovery (audio unverified until stream resolved)",
                            items = tmdbHindiDubbed,
                        ),
                    )
                }
                if (modernDocumentaries.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "recommended_for_you",
                            title = "NASA HD & Modern Documentaries",
                            subtitle = "Modern 2000–2026 space missions & Wikimedia HD open documentaries",
                            items = modernDocumentaries,
                        ),
                    )
                }
                if (tmdbTrendingTv.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "trending_web_series",
                            title = "Trending Web Series",
                            subtitle = "Trending Telugu, Hindi & international web series via TMDB",
                            items = tmdbTrendingTv,
                        ),
                    )
                }
                if (tmdbPopularTv.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "popular_web_series",
                            title = "Popular Web Series",
                            subtitle = "Most popular web series & seasonal guides via TMDB",
                            items = tmdbPopularTv,
                        ),
                    )
                }
                if (tmdbUpcomingMovies.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "upcoming_movies",
                            title = "Upcoming Movies",
                            subtitle = "Upcoming Indian & international theatrical releases",
                            items = tmdbUpcomingMovies,
                        ),
                    )
                }
                if (modernWebSeries.isNotEmpty()) {
                    add(
                        ContentRail(
                            id = "latest_web_series_guide",
                            title = "Latest Web Series (Release Guide)",
                            subtitle = "Recent 2018–2026 web series & episode guides (UNPLAYABLE without personal server)",
                            items = modernWebSeries,
                        ),
                    )
                }
            }

            val tmdbAllItems = (
                tmdbTrendingMovies + tmdbLatestReleases + tmdbPopularMovies +
                    tmdbTeluguMovies + tmdbHindiMovies + tmdbEnglishMovies +
                    tmdbTeluguDubbed + tmdbHindiDubbed +
                    tmdbTrendingTv + tmdbPopularTv + tmdbUpcomingMovies
                ).distinctBy { it.id }

            val modernAllItems = (
                modernOpenCinemaMovies + modernRegionalMovies + modernDocumentaries +
                    tmdbAllItems + modernWebSeries
                ).distinctBy { it.id }

            // Featured Hero: prioritize directly playable modern films first, augmented by verified-backdrop TMDB releases
            val playableHeroPool = (modernOpenCinemaMovies + modernRegionalMovies + modernDocumentaries)
                .distinctBy { it.id }
                .filter { ContentClassificationValidator.isEligibleForFeaturedHero(it) }
                .sortedByDescending { it.releaseYear ?: 0 }

            val tmdbHeroPool = (tmdbTrendingMovies + tmdbLatestReleases)
                .distinctBy { it.id }
                .filter { ContentClassificationValidator.isEligibleForTmdbFeaturedHero(it) }

            val featured = if (playableHeroPool.isNotEmpty()) {
                playableHeroPool.take(5)
            } else {
                tmdbHeroPool.take(5)
            }

            val remoteFailed = modernOpenRaw.isEmpty() &&
                nasaDocsRaw.isEmpty() &&
                wikimediaRaw.isEmpty() &&
                modernWebSeriesRaw.isEmpty() &&
                archivePoolRaw.isEmpty() &&
                tmdbAllItems.isEmpty()

            HomeCatalogBundle(
                featured = featured,
                rails = rails,
                allItems = modernAllItems,
                classicsItems = classicsPool,
                errorMessage = if (remoteFailed) {
                    "Live remote catalogues could not be reached. Open Cinema (HLS/DASH/MP4) remains playable in UTV; check network connectivity and retry."
                } else {
                    null
                },
            )
        }

        cachedHomeBundle = bundle
        bundle
    }

    override suspend fun searchAllProviders(query: String): List<MediaItem> =
        searchAllProvidersPaginated(query = query, page = 1)

    override suspend fun searchAllProvidersPaginated(
        query: String,
        page: Int,
        releaseYear: Int?,
        languageFilter: AudioLanguage?,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val extensionItems = extensionManager?.discoverExtensionCatalogItems(includeDemo = false).orEmpty()
        val openCinema = (openCinemaProvider.getAuthorizedOpenCinemaItems() + extensionItems).distinctBy { it.id }
        val openMatches = if (page == 1 && adapterRegistry.isEnabled(OpenCinemaProvider.PROVIDER_ID)) {
            openCinema.filter { item ->
                item.title.contains(trimmed, ignoreCase = true) ||
                    item.overview.contains(trimmed, ignoreCase = true) ||
                    item.genres.any { it.contains(trimmed, ignoreCase = true) }
            }
        } else {
            emptyList()
        }
        coroutineScope {
            val tmdbDeferred = async {
                if (tmdbProvider.isConfigured) {
                    tmdbProvider.searchPaginated(
                        query = trimmed,
                        page = page,
                        releaseYear = releaseYear,
                        languageFilter = languageFilter,
                    )
                } else {
                    emptyList()
                }
            }
            val modernOpenDeferred = async {
                if (page == 1 && adapterRegistry.isEnabled(ModernOpenCinemaProvider.PROVIDER_ID)) {
                    modernOpenCinemaProvider.search(trimmed)
                } else {
                    emptyList()
                }
            }
            val nasaDeferred = async {
                if (page == 1 && adapterRegistry.isEnabled(NasaVideoProvider.PROVIDER_ID)) nasaProvider.search(trimmed) else emptyList()
            }
            val wmDeferred = async {
                if (page == 1 && adapterRegistry.isEnabled(WikimediaCommonsProvider.PROVIDER_ID)) wikimediaProvider.search(trimmed) else emptyList()
            }
            val tvMazeDeferred = async {
                if (page == 1) tvMazeProvider.search(trimmed) else emptyList()
            }
            val iaDeferred = async {
                if (page == 1 && adapterRegistry.isEnabled(InternetArchiveProvider.PROVIDER_ID)) archiveProvider.search(trimmed) else emptyList()
            }

            val playableCandidates = openMatches + modernOpenDeferred.await() + nasaDeferred.await() + wmDeferred.await()
            val tmdbMatches = tmdbDeferred.await().map { crossMatchPlayableStream(it, openCinema + playableCandidates) }

            val combined = (
                playableCandidates +
                    tmdbMatches +
                    tvMazeDeferred.await() +
                    iaDeferred.await()
                )
                .distinctBy { it.id }
                .filter { isSearchCatalogCandidate(it) }
                .filter { item ->
                    val yearOk = releaseYear == null || item.releaseYear == releaseYear
                    val langOk = languageFilter == null || languageFilter == AudioLanguage.MULTI || item.primaryLanguage == languageFilter
                    yearOk && langOk
                }

            // Prioritize modern items first, classics second
            combined.filterNot { ContentClassificationValidator.isClassicOrArchival(it) } +
                combined.filter { ContentClassificationValidator.isClassicOrArchival(it) }
        }
    }

    override suspend fun loadByGenreOrLanguage(label: String): List<MediaItem> =
        loadByGenreOrLanguagePaginated(label = label, page = 1)

    override suspend fun loadByGenreOrLanguagePaginated(
        label: String,
        page: Int,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val clean = label.lowercase().trim()
        val cachedModern = if (page == 1) cachedHomeBundle?.allItems.orEmpty() else emptyList()
        val cachedClassics = if (page == 1) cachedHomeBundle?.classicsItems.orEmpty() else emptyList()
        val openCinema = openCinemaProvider.getAuthorizedOpenCinemaItems()

        val rawItems = when (clean) {
            "playable in utv", "playable now" -> (
                if (page == 1) {
                    openCinema +
                        modernOpenCinemaProvider.fetchModernOpenFilms(limit = 18) +
                        nasaProvider.fetchDocumentaries("earth") +
                        cachedModern.filter { it.resolvedAvailability == PlaybackAvailabilityStatus.DIRECT_PLAYABLE }
                } else {
                    emptyList()
                }
                )

            "trending", "trending movies" -> (
                tmdbProvider.fetchTrendingMovies(page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    if (page == 1) cachedModern.filter { it.mediaType == MediaType.MOVIE } else emptyList()
                )

            "popular", "popular movies" -> (
                tmdbProvider.fetchPopularMovies(page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    if (page == 1) cachedModern.filter { it.mediaType == MediaType.MOVIE } else emptyList()
                )

            "recently released", "latest releases", "now playing" -> (
                tmdbProvider.fetchLatestReleases(page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    tmdbProvider.fetchNowPlayingMovies(page = page).map { crossMatchPlayableStream(it, openCinema) }
                )

            "upcoming", "upcoming movies" -> (
                tmdbProvider.fetchUpcomingMovies(page = page).map { crossMatchPlayableStream(it, openCinema) }
                )

            "top rated", "top-rated" -> (
                tmdbProvider.fetchTopRatedMovies(page = page).map { crossMatchPlayableStream(it, openCinema) }
                )

            "telugu", "telugu movies" -> (
                (if (page == 1) modernOpenCinemaProvider.fetchModernRegionalFilms("te", "film cinema", limit = 10) else emptyList()) +
                    tmdbProvider.fetchRegionalMovies("te", page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    cachedModern.filter { it.primaryLanguage == AudioLanguage.TELUGU || it.hasVerifiedTeluguAudio } +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.TELUGU, rows = 16) else emptyList()) +
                    cachedClassics.filter { it.hasVerifiedTeluguAudio }
                )

            "telugu dubbed", "telugu dubbed movies", "telugu dubbed discovery" -> (
                tmdbProvider.fetchDubbedDiscoveryMovies(AudioLanguage.TELUGU, page = page) +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.TELUGU, rows = 16, dubbedOnly = true) else emptyList()) +
                    (cachedModern + cachedClassics).filter {
                        it.hasVerifiedTeluguAudio && it.isDubbed && it.primaryLanguage != AudioLanguage.TELUGU
                    }
                )

            "hindi", "hindi movies" -> (
                (if (page == 1) modernOpenCinemaProvider.fetchModernRegionalFilms("hi", "film cinema", limit = 10) else emptyList()) +
                    tmdbProvider.fetchRegionalMovies("hi", page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    cachedModern.filter { it.primaryLanguage == AudioLanguage.HINDI || it.hasVerifiedAudioLanguage(AudioLanguage.HINDI) } +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.HINDI, rows = 16) else emptyList()) +
                    cachedClassics.filter { it.hasVerifiedAudioLanguage(AudioLanguage.HINDI) }
                )

            "hindi dubbed", "hindi dubbed movies", "hindi dubbed discovery" -> (
                tmdbProvider.fetchDubbedDiscoveryMovies(AudioLanguage.HINDI, page = page) +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.HINDI, rows = 16, dubbedOnly = true) else emptyList()) +
                    (cachedModern + cachedClassics).filter {
                        it.hasVerifiedAudioLanguage(AudioLanguage.HINDI) && it.isDubbed && it.primaryLanguage != AudioLanguage.HINDI
                    }
                )

            "english", "english movies" -> (
                (if (page == 1) openCinema + modernOpenCinemaProvider.fetchModernOpenFilms(limit = 16) else emptyList()) +
                    tmdbProvider.fetchRegionalMovies("en", page = page).map { crossMatchPlayableStream(it, openCinema) } +
                    cachedModern.filter { it.primaryLanguage == AudioLanguage.ENGLISH || it.hasVerifiedAudioLanguage(AudioLanguage.ENGLISH) }
                )

            "english dubbed", "english dubbed movies" -> (
                tmdbProvider.fetchDubbedDiscoveryMovies(AudioLanguage.ENGLISH, page = page)
                )

            "telugu web series" -> (
                tmdbProvider.fetchRegionalWebSeries("te", page = page)
                )

            "hindi web series" -> (
                tmdbProvider.fetchRegionalWebSeries("hi", page = page)
                )

            "english web series" -> (
                tmdbProvider.fetchRegionalWebSeries("en", page = page)
                )

            "trending web series" -> (
                tmdbProvider.fetchTrendingWebSeries(page = page)
                )

            "popular web series" -> (
                tmdbProvider.fetchPopularWebSeries(page = page)
                )

            "tamil" -> (
                tmdbProvider.fetchRegionalMovies("ta", page = page) +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.TAMIL, rows = 18) else emptyList()) +
                    cachedClassics.filter { it.hasVerifiedAudioLanguage(AudioLanguage.TAMIL) }
                )

            "malayalam" -> (
                tmdbProvider.fetchRegionalMovies("ml", page = page) +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.MALAYALAM, rows = 18) else emptyList()) +
                    cachedClassics.filter { it.hasVerifiedAudioLanguage(AudioLanguage.MALAYALAM) }
                )

            "kannada" -> (
                tmdbProvider.fetchRegionalMovies("kn", page = page) +
                    (if (page == 1) archiveProvider.fetchLanguageMovies(AudioLanguage.KANNADA, rows = 18) else emptyList()) +
                    cachedClassics.filter { it.hasVerifiedAudioLanguage(AudioLanguage.KANNADA) }
                )

            "open cinema", "modern open", "modern open cinema" -> (
                openCinema +
                    modernOpenCinemaProvider.fetchModernOpenFilms(limit = 18)
                ).filterNot { ContentClassificationValidator.isClassicOrArchival(it) }

            "documentary", "space" -> (
                (if (page == 1) nasaProvider.fetchDocumentaries("earth") + wikimediaProvider.fetchOpenArchiveFilms(limit = 14) else emptyList()) +
                    tmdbProvider.fetchMoviesByGenre("documentary", page = page)
                ).filterNot { ContentClassificationValidator.isClassicOrArchival(it) }

            "web series" -> (
                tmdbProvider.fetchTrendingWebSeries(page = page) +
                    tmdbProvider.fetchPopularWebSeries(page = page) +
                    (if (page == 1) tvMazeProvider.fetchModernWebSeries(limit = 18) else emptyList()) +
                    cachedModern.filter { it.mediaType == MediaType.TV_SERIES }
                )

            "classic tv" -> (
                archiveProvider.fetchClassicTvSeries(rows = 24) +
                    cachedClassics.filter { it.mediaType == MediaType.TV_SERIES }
                )

            "classics", "classic archives", "classic & public domain archives" -> (
                cachedClassics +
                    archiveProvider.fetchFeatureFilms(sort = "downloads desc", rows = 20) +
                    archiveProvider.fetchClassicTvSeries(rows = 14)
                )

            else -> {
                val tmdbGenreMatches = tmdbProvider.fetchMoviesByGenre(clean, page = page)
                    .map { crossMatchPlayableStream(it, openCinema) }
                val poolMatches = (cachedModern + cachedClassics).filter { item ->
                    item.genres.any { it.contains(clean, ignoreCase = true) }
                }
                val openMatches = if (page == 1) {
                    openCinema.filter { item ->
                        item.genres.any { it.contains(clean, ignoreCase = true) }
                    }
                } else {
                    emptyList()
                }
                val archiveMatches = if (page == 1) archiveProvider.fetchByGenre(label, rows = 12) else emptyList()
                openMatches + tmdbGenreMatches + poolMatches + archiveMatches
            }
        }

        val distinct = rawItems.distinctBy { it.id }.filter { isSearchCatalogCandidate(it) }
        distinct.filterNot { ContentClassificationValidator.isClassicOrArchival(it) } +
            distinct.filter { ContentClassificationValidator.isClassicOrArchival(it) }
    }

    private fun isSearchCatalogCandidate(item: MediaItem): Boolean {
        return when (item.mediaType) {
            MediaType.TV_SERIES -> ContentClassificationValidator.isEligibleForTvSeriesCatalog(item) ||
                ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(item)
            MediaType.MOVIE -> ContentClassificationValidator.isEligibleForMovieCatalog(item) ||
                ContentClassificationValidator.isEligibleForModernMovieDirectory(item)
        }
    }

    /**
     * Upgrades a TMDB metadata-only item to `DIRECT_PLAYABLE` ONLY when an authorized direct-playable
     * UTV open stream matches the exact title and release year (`TitleMatchVerifier.isStrictTitleMatch`).
     * Otherwise preserves `hasDirectPlayableStream = false` (`PlaybackAvailabilityStatus.METADATA_ONLY`).
     */
    private fun crossMatchPlayableStream(
        tmdbItem: MediaItem,
        playablePool: List<MediaItem>,
    ): MediaItem {
        if (tmdbItem.hasDirectPlayableStream) return tmdbItem
        val match = playablePool.firstOrNull { candidate ->
            candidate.hasDirectPlayableStream &&
                candidate.mediaType == tmdbItem.mediaType &&
                TitleMatchVerifier.isStrictTitleMatch(
                    targetTitle = tmdbItem.title,
                    candidateTitle = candidate.title,
                    targetYear = tmdbItem.releaseYear,
                    candidateYear = candidate.releaseYear,
                )
        } ?: return tmdbItem

        return tmdbItem.copy(
            providerId = match.providerId,
            providerName = "${match.providerName} • TMDB Enriched",
            sourceIdentifier = match.sourceIdentifier,
            licenceLabel = match.licenceLabel,
            hasDirectPlayableStream = true,
            directStreams = match.directStreams,
            availableAudioLanguages = match.availableAudioLanguages,
            availableSubtitleLanguages = match.availableSubtitleLanguages,
            availabilityStatus = PlaybackAvailabilityStatus.DIRECT_PLAYABLE,
        )
    }

    private suspend fun fetchWithRoomCache(
        categoryKey: String,
        forceRefresh: Boolean,
        networkFetcher: suspend () -> List<MediaItem>,
    ): List<MediaItem> {
        val dao = catalogCacheDao
        if (!forceRefresh && dao != null) {
            val cached = runCatching { dao.getCategoryItems(categoryKey) }.getOrDefault(emptyList())
            val isFresh = cached.isNotEmpty() &&
                (System.currentTimeMillis() - cached.first().cachedAt) < CACHE_TTL_MS
            if (isFresh) {
                return cached.map { it.toMediaItem() }
            }
        }

        val liveItems = runCatching { networkFetcher() }.getOrDefault(emptyList())
        if (liveItems.isNotEmpty()) {
            if (dao != null) {
                runCatching {
                    val now = System.currentTimeMillis()
                    dao.clearCategory(categoryKey)
                    dao.upsertAll(
                        liveItems.distinctBy { it.id }.mapIndexed { index, item ->
                            CachedCatalogItemEntity.fromMediaItem(
                                cacheCategoryKey = categoryKey,
                                item = item,
                                sortIndex = index,
                                cachedAt = now,
                            )
                        },
                    )
                }
            }
            return liveItems
        }

        // Offline / network fallback to Room cache even if stale
        if (dao != null) {
            val fallback = runCatching { dao.getCategoryItems(categoryKey) }.getOrDefault(emptyList())
            if (fallback.isNotEmpty()) {
                return fallback.map { it.toMediaItem() }
            }
        }
        return emptyList()
    }

    override suspend fun loadSeasons(mediaItem: MediaItem): List<Season> = withContext(Dispatchers.IO) {
        if (mediaItem.seasons.isNotEmpty()) return@withContext mediaItem.seasons
        when (mediaItem.providerId) {
            InternetArchiveProvider.PROVIDER_ID -> archiveProvider.fetchSeasons(mediaItem)
            TvMazeMetadataProvider.PROVIDER_ID -> tvMazeProvider.fetchSeasons(mediaItem)
            TmdbCatalogProvider.PROVIDER_ID -> tmdbProvider.fetchSeasons(mediaItem)
            else -> emptyList()
        }
    }

    override suspend fun enrichDetails(mediaItem: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        detailsCache[mediaItem.id]?.let { return@withContext it }
        val enriched = when {
            mediaItem.providerId == TmdbCatalogProvider.PROVIDER_ID && mediaItem.mediaType == MediaType.MOVIE -> {
                tmdbProvider.enrichMovieDetails(mediaItem)
            }
            mediaItem.providerId == TmdbCatalogProvider.PROVIDER_ID && mediaItem.mediaType == MediaType.TV_SERIES -> {
                tmdbProvider.enrichTvDetails(mediaItem)
            }
            mediaItem.mediaType == MediaType.TV_SERIES && mediaItem.providerId == TvMazeMetadataProvider.PROVIDER_ID -> {
                tvMazeProvider.enrichShowDetails(mediaItem)
            }
            mediaItem.mediaType == MediaType.TV_SERIES && mediaItem.seasons.isEmpty() -> {
                val seasons = loadSeasons(mediaItem)
                mediaItem.copy(seasons = seasons)
            }
            else -> mediaItem
        }
        detailsCache[mediaItem.id] = enriched
        enriched
    }

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
        preferredQuality: QualityTarget,
    ): List<StreamSource> = withContext(Dispatchers.IO) {
        streamingEngine.resolveSources(
            mediaItem = mediaItem,
            episode = episode,
            preferredQuality = preferredQuality,
        )
    }

    override fun getSimilarItems(item: MediaItem, pool: List<MediaItem>): List<MediaItem> {
        val isItemClassic = ContentClassificationValidator.isClassicOrArchival(item)
        return pool
            .filter {
                it.id != item.id &&
                    isSearchCatalogCandidate(it) &&
                    ContentClassificationValidator.isClassicOrArchival(it) == isItemClassic &&
                    it.contentClassification == item.contentClassification
            }
            .ifEmpty {
                pool.filter {
                    it.id != item.id &&
                        isSearchCatalogCandidate(it) &&
                        ContentClassificationValidator.isClassicOrArchival(it) == isItemClassic
                }
            }
            .sortedByDescending { candidate ->
                val sameType = if (candidate.mediaType == item.mediaType) 3 else 0
                val sameLang = if (candidate.primaryLanguage == item.primaryLanguage) 2 else 0
                val sharedGenres = candidate.genres.count { it in item.genres } * 2
                val playableBonus = if (candidate.resolvedAvailability == PlaybackAvailabilityStatus.DIRECT_PLAYABLE) 2 else 0
                sameType + sameLang + sharedGenres + playableBonus
            }
            .take(8)
    }

    override fun getProfiles(): List<UserProfile> = listOf(
        UserProfile(
            id = "profile_usman",
            name = "Usman",
            roleLabel = "Primary Viewer",
            initials = "US",
            preferredLanguage = AudioLanguage.TELUGU,
        ),
        UserProfile(
            id = "profile_tv",
            name = "Living Room TV",
            roleLabel = "Android TV Shared",
            initials = "TV",
            preferredLanguage = AudioLanguage.TELUGU,
        ),
        UserProfile(
            id = "profile_cinema",
            name = "Cinema",
            roleLabel = "Original Audio",
            initials = "CN",
            preferredLanguage = AudioLanguage.HINDI,
        ),
    )

    companion object {
        private const val CACHE_TTL_MS = 30 * 60 * 1_000L // 30 minutes fresh cache TTL
    }
}
