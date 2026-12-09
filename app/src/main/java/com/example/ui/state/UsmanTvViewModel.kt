package com.example.ui.state

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.jellyfin.AndroidKeystoreJellyfinSessionStore
import com.example.data.jellyfin.JellyfinApiException
import com.example.data.jellyfin.JellyfinConnectionState
import com.example.data.jellyfin.JellyfinLibrary
import com.example.data.jellyfin.JellyfinPublicServerInfo
import com.example.data.jellyfin.JellyfinRepository
import com.example.data.jellyfin.JellyfinUrlValidator
import com.example.data.local.SeriesTrackPreferenceEntity
import com.example.data.local.UserLibraryRepository
import com.example.data.local.UtvDatabase
import com.example.data.repository.CatalogRepository
import com.example.data.repository.RealCatalogRepository
import com.example.domain.model.AppSection
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentRail
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.Episode
import com.example.domain.model.LanguageDiscoveryFilter
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.PlaybackSession
import com.example.domain.model.StreamSource
import com.example.domain.model.UiPlatformMode
import com.example.domain.model.UserProfile
import com.example.domain.provider.ContentClassificationValidator
import com.example.domain.provider.ProviderAdapterState
import com.example.domain.provider.StreamUrlValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
enum class SearchMediaFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
}

@Immutable
enum class QualityTarget(val label: String, val maxBitrateBps: Long) {
    AUTO("Auto (Adaptive)", 80_000_000L),
    HD_1080("Up to 1080p", 20_000_000L),
    HD_720("Up to 720p", 8_000_000L),
    DATA_SAVER("480p Data Saver", 2_500_000L),
}

@Immutable
data class GenreTile(
    val id: String,
    val label: String,
    val subtitle: String,
    val badge: String,
)

val UtvDiscoveryGenres = listOf(
    GenreTile("open_cinema", "Open Cinema", "Blender Studio & PeerTube HLS/DASH/MP4 films in UTV", "PLAYABLE IN UTV"),
    GenreTile("trending", "Trending Movies", "This week's trending theatrical & OTT movies via TMDB", "TMDB TRENDING"),
    GenreTile("recently_released", "Recently Released", "Latest theatrical & streaming releases in India", "NEW IN"),
    GenreTile("upcoming", "Upcoming Movies", "Upcoming Indian & global movie releases via TMDB", "UPCOMING"),
    GenreTile("telugu", "Telugu Movies", "Playable Telugu films & TMDB Telugu (te) discovery", "TELUGU"),
    GenreTile("telugu_dubbed", "Telugu Dubbed", "Verified Telugu audio films & TMDB regional discovery", "TEL DUB"),
    GenreTile("hindi", "Hindi Movies", "Playable Hindi feature films & TMDB Hindi (hi) discovery", "HINDI"),
    GenreTile("hindi_dubbed", "Hindi Dubbed", "Verified Hindi audio films & TMDB regional discovery", "HIN DUB"),
    GenreTile("english", "English Movies", "Modern Open Cinema & TMDB English (en) feature films", "ENGLISH"),
    GenreTile("telugu_series", "Telugu Web Series", "Telugu web series & seasonal episode guides via TMDB", "TEL SERIES"),
    GenreTile("hindi_series", "Hindi Web Series", "Hindi web series & seasonal episode guides via TMDB", "HIN SERIES"),
    GenreTile("english_series", "English Web Series", "English & international web series via TMDB", "EN SERIES"),
    GenreTile("tamil", "Tamil", "Tamil cinema discovery & verified open archives", "TAMIL"),
    GenreTile("malayalam", "Malayalam", "Malayalam cinema discovery & verified open archives", "MAL"),
    GenreTile("kannada", "Kannada", "Kannada cinema discovery & verified open archives", "KAN"),
    GenreTile("web_series", "Web Series", "Playable multi-episode series & modern series directory", "SERIES"),
    GenreTile("documentary", "Documentary", "NASA HD space missions & Wikimedia open documentaries", "NASA HD"),
    GenreTile("classic_archives", "Classic Archives", "Public-domain H.264/HLS cinema from Internet Archive", "ARCHIVE"),
)

@Immutable
data class UtvUiState(
    val isLoadingHome: Boolean = true,
    val homeErrorMessage: String? = null,
    val featuredItems: List<MediaItem> = emptyList(),
    val selectedHeroIndex: Int = 0,
    val homeRails: List<ContentRail> = emptyList(),
    val allItems: List<MediaItem> = emptyList(),
    val classicItems: List<MediaItem> = emptyList(),
    val homeLanguageFilter: LanguageDiscoveryFilter = LanguageDiscoveryFilter.ALL,
    val isLoadingHomeLanguageFilter: Boolean = false,
    val homeLanguageFilteredItems: List<MediaItem> = emptyList(),
    val watchlistItems: List<MediaItem> = emptyList(),
    val watchlistIds: Set<String> = emptySet(),
    val continueWatching: List<ContinueWatchingEntry> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val activeSection: AppSection = AppSection.HOME,
    val selectedItem: MediaItem? = null,
    val selectedSeriesTrackPref: SeriesTrackPreferenceEntity? = null,
    val isLoadingDetails: Boolean = false,
    val selectedSeasonNumber: Int = 1,
    val similarItems: List<MediaItem> = emptyList(),
    val isResolvingStream: Boolean = false,
    val streamUnavailableMessage: String? = null,
    val activePlaybackSession: PlaybackSession? = null,
    val moviesFilter: String = "All",
    val moviesGridItems: List<MediaItem> = emptyList(),
    val moviesPage: Int = 1,
    val isLoadingMoviesFilter: Boolean = false,
    val isLoadingMoreMovies: Boolean = false,
    val tvFilter: String = "All",
    val tvGridItems: List<MediaItem> = emptyList(),
    val tvPage: Int = 1,
    val isLoadingTvFilter: Boolean = false,
    val classicsFilter: String = "All Classics",
    val searchQuery: String = "",
    val searchMediaFilter: SearchMediaFilter = SearchMediaFilter.ALL,
    val searchLanguageFilter: AudioLanguage? = null,
    val searchReleaseYearFilter: Int? = null,
    val searchPage: Int = 1,
    val isSearching: Boolean = false,
    val isLoadingMoreSearch: Boolean = false,
    val searchResults: List<MediaItem> = emptyList(),
    val selectedGenre: GenreTile? = null,
    val genreItems: List<MediaItem> = emptyList(),
    val genrePage: Int = 1,
    val isLoadingGenre: Boolean = false,
    val profiles: List<UserProfile> = emptyList(),
    val activeProfileId: String = "profile_usman",
    val platformMode: UiPlatformMode = UiPlatformMode.AUTO,
    val preferredAudio: AudioLanguage = AudioLanguage.TELUGU,
    val subtitlesEnabled: Boolean = false,
    val preferredQuality: QualityTarget = QualityTarget.AUTO,
    val lastFocusedRailId: String? = null,
    val lastFocusedItemId: String? = null,
    val tmdbAuthStatusLabel: String = "",
    // ─── Jellyfin Media Server State ──────────────────────────────────────────
    val jellyfinConnectionState: JellyfinConnectionState = JellyfinConnectionState.Disconnected,
    val jellyfinServerUrlInput: String = "",
    val jellyfinUsernameInput: String = "",
    val jellyfinValidatedServer: JellyfinPublicServerInfo? = null,
    val isTestingJellyfinServer: Boolean = false,
    val isAuthenticatingJellyfin: Boolean = false,
    val jellyfinAuthError: String? = null,
    val isLoadingJellyfinLibrary: Boolean = false,
    val jellyfinLibraryError: String? = null,
    val jellyfinLibraries: List<JellyfinLibrary> = emptyList(),
    val jellyfinSelectedLibraryId: String? = null,
    val jellyfinContinueWatching: List<ContinueWatchingEntry> = emptyList(),
    val jellyfinRecentlyAdded: List<MediaItem> = emptyList(),
    val jellyfinMovies: List<MediaItem> = emptyList(),
    val jellyfinTvShows: List<MediaItem> = emptyList(),
    val jellyfinSearchQuery: String = "",
    val isSearchingJellyfin: Boolean = false,
    val jellyfinSearchResults: List<MediaItem> = emptyList(),
    // ─── Streaming Engine Provider Adapters ────────────────────────────────────
    val providerAdapters: List<ProviderAdapterState> = emptyList(),
    // ─── UTV Extension Manager (GitHub-Only Repository Discovery) ──────────────
    val extensionManagerTab: String = "Installed",
    val extensions: List<com.example.data.extension.ExtensionRecord> = emptyList(),
    val discoveredGitHubExtensions: List<com.example.data.extension.ExtensionRecord> = emptyList(),
    val githubRepoUrlInput: String = "",
    val isInspectingGitHubRepo: Boolean = false,
    val githubInspectionFeedback: String? = null,
    val githubAdapterConversionGuidance: String? = null,
    val githubAdapterSampleTemplate: String? = null,
    val selectedExtensionForDetails: com.example.data.extension.ExtensionRecord? = null,
    val isCheckingExtensionUpdates: Boolean = false,
    val isRunningExtensionHealthCheck: Boolean = false,
    // ─── Direct Extension Code Import (Paste Extension Code / Sandboxed SDK) ───
    val pastedExtensionNameInput: String = "",
    val pastedExtensionVersionInput: String = "1.0.0",
    val pastedExtensionCodeInput: String = "",
    val pastedCodeValidationResult: com.example.data.extension.ExtensionCodeValidationResult? = null,
    val pastedCodeInstallFeedback: String? = null,
) {
    val installedExtensionsCount: Int
        get() = extensions.count { it.isInstalled }

    val availableUpdatesCount: Int
        get() = extensions.count { !it.availableUpdateVersion.isNullOrBlank() }

    val isJellyfinConnected: Boolean
        get() = jellyfinConnectionState is JellyfinConnectionState.Connected

    val activeHeroItem: MediaItem?
        get() = featuredItems.getOrNull(selectedHeroIndex) ?: featuredItems.firstOrNull()

    val activeProfile: UserProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    val filteredSearchResults: List<MediaItem>
        get() = searchResults.filter { item ->
            val mediaMatch = when (searchMediaFilter) {
                SearchMediaFilter.ALL -> true
                SearchMediaFilter.MOVIES -> item.mediaType == MediaType.MOVIE
                SearchMediaFilter.TV_SHOWS -> item.mediaType == MediaType.TV_SERIES
            }
            val langMatch = searchLanguageFilter == null || item.primaryLanguage == searchLanguageFilter
            val yearMatch = searchReleaseYearFilter == null || item.releaseYear == searchReleaseYearFilter
            mediaMatch && langMatch && yearMatch
        }

    val displayedMovies: List<MediaItem>
        get() = if (moviesFilter == "All") {
            allItems.filter {
                ContentClassificationValidator.isEligibleForModernMovieCatalog(it) ||
                    ContentClassificationValidator.isEligibleForModernMovieDirectory(it)
            }
        } else {
            moviesGridItems
        }

    val displayedTvShows: List<MediaItem>
        get() {
            val modernShows = allItems.filter {
                ContentClassificationValidator.isEligibleForModernTvSeriesDirectory(it) ||
                    (ContentClassificationValidator.isEligibleForTvSeriesCatalog(it) &&
                        !ContentClassificationValidator.isClassicOrArchival(it))
            }
            return when (tvFilter) {
                "All" -> modernShows
                "Playable in UTV", "Playable Now" -> modernShows.filter {
                    it.resolvedAvailability == PlaybackAvailabilityStatus.DIRECT_PLAYABLE
                }
                "Metadata Guide" -> modernShows.filter {
                    it.resolvedAvailability == PlaybackAvailabilityStatus.METADATA_ONLY
                }
                "Trending Web Series", "Popular Web Series" -> tvGridItems
                "Telugu Web Series", "Hindi Web Series", "English Web Series" -> {
                    tvGridItems.ifEmpty {
                        when (tvFilter) {
                            "Telugu Web Series" -> modernShows.filter { it.primaryLanguage == AudioLanguage.TELUGU }
                            "Hindi Web Series" -> modernShows.filter { it.primaryLanguage == AudioLanguage.HINDI }
                            "English Web Series" -> modernShows.filter { it.primaryLanguage == AudioLanguage.ENGLISH }
                            else -> emptyList()
                        }
                    }
                }
                else -> modernShows.filter { show ->
                    show.genres.any { it.equals(tvFilter, ignoreCase = true) }
                }
            }
        }

    val displayedClassics: List<MediaItem>
        get() = when (classicsFilter) {
            "Classic TV Series" -> classicItems.filter { it.mediaType == MediaType.TV_SERIES }
            "Classic Feature Films" -> classicItems.filter {
                it.mediaType == MediaType.MOVIE &&
                    !it.genres.any { g -> g.contains("Animation", ignoreCase = true) || g.contains("Cartoon", ignoreCase = true) }
            }
            "Telugu Classics" -> classicItems.filter { it.hasVerifiedAudioLanguage(AudioLanguage.TELUGU) }
            "Hindi & Mythology" -> classicItems.filter {
                it.hasVerifiedAudioLanguage(AudioLanguage.HINDI) ||
                    it.title.contains("mahabharat", ignoreCase = true) ||
                    it.title.contains("hatim", ignoreCase = true) ||
                    it.title.contains("ramayan", ignoreCase = true)
            }
            "Classic Cartoons" -> classicItems.filter { item ->
                item.genres.any { it.contains("Animation", ignoreCase = true) || it.contains("Cartoon", ignoreCase = true) } ||
                    item.title.contains("popeye", ignoreCase = true) ||
                    item.title.contains("steamboat", ignoreCase = true) ||
                    item.title.contains("betty boop", ignoreCase = true)
            }
            else -> classicItems
        }
}

class UsmanTvViewModel(
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: UserLibraryRepository,
    private val jellyfinRepository: JellyfinRepository,
    private val extensionManager: com.example.data.extension.ExtensionManager? =
        (catalogRepository as? RealCatalogRepository)?.extensionManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        UtvUiState(
            profiles = catalogRepository.getProfiles(),
            tmdbAuthStatusLabel = catalogRepository.tmdbAuthStatusLabel,
        ),
    )
    val uiState: StateFlow<UtvUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var jellyfinSearchJob: Job? = null
    private var detailJob: Job? = null
    private var genreJob: Job? = null
    private var moviesFilterJob: Job? = null
    private var tvFilterJob: Job? = null
    private var homeLanguageFilterJob: Job? = null
    private var playbackResolveJob: Job? = null

    init {
        observeUserLibrary()
        observeProviderAdapters()
        observeExtensionManager()
        restoreJellyfinSession()
        loadHomeCatalog(forceRefresh = false)
    }

    private fun observeExtensionManager() {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            manager.initialize()
        }
        viewModelScope.launch {
            combine(
                manager.extensions,
                manager.discoveredPendingExtensions,
            ) { installedList, pendingList ->
                installedList to pendingList
            }.collect { (installedList, pendingList) ->
                _uiState.update { current ->
                    val updatedSelected = current.selectedExtensionForDetails?.let { sel ->
                        installedList.firstOrNull { it.id == sel.id }
                            ?: pendingList.firstOrNull { it.id == sel.id }
                            ?: sel
                    }
                    current.copy(
                        extensions = installedList,
                        discoveredGitHubExtensions = pendingList,
                        selectedExtensionForDetails = updatedSelected,
                    )
                }
            }
        }
    }

    private fun observeProviderAdapters() {
        viewModelScope.launch {
            catalogRepository.providerAdapters.collect { adapters ->
                _uiState.update { it.copy(providerAdapters = adapters) }
            }
        }
    }

    private fun restoreJellyfinSession() {
        val savedSession = jellyfinRepository.currentSession()
        if (savedSession != null) {
            _uiState.update {
                it.copy(
                    jellyfinConnectionState = JellyfinConnectionState.Connected(savedSession),
                    jellyfinServerUrlInput = savedSession.serverUrl,
                    jellyfinUsernameInput = savedSession.username,
                )
            }
            refreshJellyfinDashboard()
        }
    }

    private fun observeUserLibrary() {
        viewModelScope.launch {
            combine(
                libraryRepository.watchlistItems,
                libraryRepository.watchlistIds,
                libraryRepository.continueWatching,
                libraryRepository.recentSearches,
            ) { watchlist, watchlistIds, continueWatching, recentSearches ->
                LibrarySnapshot(watchlist, watchlistIds, continueWatching, recentSearches)
            }.collect { snap ->
                _uiState.update { state ->
                    state.copy(
                        watchlistItems = snap.watchlist,
                        watchlistIds = snap.watchlistIds,
                        continueWatching = snap.continueWatching,
                        recentSearches = snap.recentSearches,
                    )
                }
            }
        }
    }

    fun loadHomeCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHome = true, homeErrorMessage = null) }
            val bundle = runCatching { catalogRepository.loadHomeCatalog(forceRefresh) }
                .getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingHome = false,
                            homeErrorMessage = err.localizedMessage ?: "Unable to connect to open streaming catalogues.",
                        )
                    }
                    return@launch
                }
            _uiState.update { state ->
                state.copy(
                    isLoadingHome = false,
                    homeErrorMessage = bundle.errorMessage,
                    featuredItems = bundle.featured,
                    selectedHeroIndex = 0,
                    homeRails = bundle.rails,
                    allItems = bundle.allItems,
                    classicItems = bundle.classicsItems,
                )
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Jellyfin Server Connection, Library, Search & Session Management
    // ─────────────────────────────────────────────────────────────────────────

    fun updateJellyfinServerUrl(url: String) {
        _uiState.update {
            it.copy(
                jellyfinServerUrlInput = url,
                jellyfinAuthError = null,
                jellyfinValidatedServer = null,
            )
        }
    }

    fun updateJellyfinUsername(username: String) {
        _uiState.update {
            it.copy(
                jellyfinUsernameInput = username,
                jellyfinAuthError = null,
            )
        }
    }

    fun testJellyfinServerConnection() {
        val rawUrl = _uiState.value.jellyfinServerUrlInput
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTestingJellyfinServer = true,
                    jellyfinAuthError = null,
                    jellyfinValidatedServer = null,
                )
            }
            val result = jellyfinRepository.testServerConnection(rawUrl)
            result.fold(
                onSuccess = { info ->
                    _uiState.update {
                        it.copy(
                            isTestingJellyfinServer = false,
                            jellyfinValidatedServer = info,
                            jellyfinServerUrlInput = info.baseUrl,
                            jellyfinAuthError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isTestingJellyfinServer = false,
                            jellyfinValidatedServer = null,
                            jellyfinAuthError = err.message ?: "Unable to connect to Jellyfin server.",
                        )
                    }
                },
            )
        }
    }

    fun signInToJellyfin(password: String) {
        val serverUrl = _uiState.value.jellyfinServerUrlInput
        val username = _uiState.value.jellyfinUsernameInput
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAuthenticatingJellyfin = true,
                    jellyfinAuthError = null,
                )
            }
            val result = jellyfinRepository.signIn(
                rawServerUrl = serverUrl,
                username = username,
                password = password,
            )
            result.fold(
                onSuccess = { session ->
                    _uiState.update {
                        it.copy(
                            isAuthenticatingJellyfin = false,
                            jellyfinAuthError = null,
                            jellyfinConnectionState = JellyfinConnectionState.Connected(session),
                            jellyfinServerUrlInput = session.serverUrl,
                            jellyfinUsernameInput = session.username,
                            jellyfinSelectedLibraryId = null,
                            jellyfinSearchQuery = "",
                            jellyfinSearchResults = emptyList(),
                        )
                    }
                    refreshJellyfinDashboard(libraryId = null)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAuthenticatingJellyfin = false,
                            jellyfinAuthError = err.message ?: "Jellyfin authentication failed.",
                        )
                    }
                },
            )
        }
    }

    fun refreshJellyfinDashboard(libraryId: String? = _uiState.value.jellyfinSelectedLibraryId) {
        if (!jellyfinRepository.isConnected()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingJellyfinLibrary = true,
                    jellyfinLibraryError = null,
                    jellyfinSelectedLibraryId = libraryId,
                )
            }
            val result = jellyfinRepository.loadDashboard(parentLibraryId = libraryId)
            result.fold(
                onSuccess = { bundle ->
                    _uiState.update {
                        it.copy(
                            isLoadingJellyfinLibrary = false,
                            jellyfinLibraryError = null,
                            jellyfinLibraries = bundle.libraries,
                            jellyfinContinueWatching = bundle.continueWatching,
                            jellyfinRecentlyAdded = bundle.recentlyAdded,
                            jellyfinMovies = bundle.movies,
                            jellyfinTvShows = bundle.tvShows,
                        )
                    }
                },
                onFailure = { err ->
                    handleJellyfinError(err) { message ->
                        _uiState.update {
                            it.copy(
                                isLoadingJellyfinLibrary = false,
                                jellyfinLibraryError = message,
                            )
                        }
                    }
                },
            )
        }
    }

    fun selectJellyfinLibrary(libraryId: String?) {
        refreshJellyfinDashboard(libraryId = libraryId)
    }

    fun updateJellyfinSearchQuery(query: String) {
        _uiState.update { it.copy(jellyfinSearchQuery = query) }
        jellyfinSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(isSearchingJellyfin = false, jellyfinSearchResults = emptyList()) }
            return
        }
        jellyfinSearchJob = viewModelScope.launch {
            delay(320L)
            executeJellyfinSearch(trimmed)
        }
    }

    fun submitJellyfinSearch(query: String) {
        val trimmed = query.trim()
        _uiState.update { it.copy(jellyfinSearchQuery = trimmed) }
        jellyfinSearchJob?.cancel()
        if (trimmed.length < 2) return
        jellyfinSearchJob = viewModelScope.launch {
            executeJellyfinSearch(trimmed)
        }
    }

    private suspend fun executeJellyfinSearch(query: String) {
        _uiState.update { it.copy(isSearchingJellyfin = true, jellyfinLibraryError = null) }
        val result = jellyfinRepository.searchLibrary(query)
        result.fold(
            onSuccess = { items ->
                _uiState.update {
                    it.copy(
                        isSearchingJellyfin = false,
                        jellyfinSearchResults = items,
                    )
                }
            },
            onFailure = { err ->
                handleJellyfinError(err) { message ->
                    _uiState.update {
                        it.copy(
                            isSearchingJellyfin = false,
                            jellyfinLibraryError = message,
                        )
                    }
                }
            },
        )
    }

    fun disconnectJellyfin() {
        playbackResolveJob?.cancel()
        viewModelScope.launch {
            jellyfinRepository.disconnect()
            _uiState.update {
                it.copy(
                    jellyfinConnectionState = JellyfinConnectionState.Disconnected,
                    jellyfinValidatedServer = null,
                    jellyfinAuthError = null,
                    isLoadingJellyfinLibrary = false,
                    jellyfinLibraryError = null,
                    jellyfinLibraries = emptyList(),
                    jellyfinSelectedLibraryId = null,
                    jellyfinContinueWatching = emptyList(),
                    jellyfinRecentlyAdded = emptyList(),
                    jellyfinMovies = emptyList(),
                    jellyfinTvShows = emptyList(),
                    jellyfinSearchQuery = "",
                    jellyfinSearchResults = emptyList(),
                    isResolvingStream = false,
                    selectedItem = if (it.selectedItem?.providerId == JellyfinRepository.PROVIDER_ID) null else it.selectedItem,
                    activePlaybackSession = if (it.activePlaybackSession?.mediaItem?.providerId == JellyfinRepository.PROVIDER_ID) {
                        null
                    } else {
                        it.activePlaybackSession
                    },
                )
            }
        }
    }

    private fun handleJellyfinError(err: Throwable, onOtherError: (String) -> Unit) {
        if (err is JellyfinApiException.Unauthorized) {
            val lastUrl = jellyfinRepository.currentSession()?.serverUrl ?: _uiState.value.jellyfinServerUrlInput
            viewModelScope.launch { jellyfinRepository.disconnect() }
            _uiState.update {
                it.copy(
                    jellyfinConnectionState = JellyfinConnectionState.SessionExpired(
                        message = err.message ?: "Your Jellyfin session expired. Sign in again to reconnect.",
                        lastServerUrl = lastUrl,
                    ),
                    jellyfinServerUrlInput = lastUrl,
                    jellyfinAuthError = err.message ?: "Your Jellyfin session expired. Sign in again.",
                    isLoadingJellyfinLibrary = false,
                    isSearchingJellyfin = false,
                    isResolvingStream = false,
                )
            }
        } else {
            onOtherError(err.message ?: "Jellyfin request failed. Check your connection and retry.")
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Navigation, Detail Enrichment & Playback (Unified Open Sources + Jellyfin)
    // ─────────────────────────────────────────────────────────────────────────

    fun selectSection(section: AppSection) {
        playbackResolveJob?.cancel()
        _uiState.update {
            it.copy(
                activeSection = section,
                selectedItem = null,
                isResolvingStream = false,
                streamUnavailableMessage = null,
                selectedGenre = if (section == AppSection.GENRES) it.selectedGenre else null,
            )
        }
    }

    fun selectHeroIndex(index: Int) {
        _uiState.update { state ->
            if (index in state.featuredItems.indices) {
                state.copy(selectedHeroIndex = index)
            } else {
                state
            }
        }
    }

    fun recordFocusedCard(railId: String, itemId: String) {
        _uiState.update {
            if (it.lastFocusedRailId == railId && it.lastFocusedItemId == itemId) it
            else it.copy(lastFocusedRailId = railId, lastFocusedItemId = itemId)
        }
    }

    fun openItemDetails(item: MediaItem) {
        detailJob?.cancel()
        val stateNow = _uiState.value
        val similarPool = if (item.providerId == JellyfinRepository.PROVIDER_ID) {
            (stateNow.jellyfinMovies + stateNow.jellyfinTvShows + stateNow.jellyfinRecentlyAdded).distinctBy { it.id }
        } else {
            (stateNow.allItems + stateNow.classicItems).distinctBy { it.id }
        }
        val similar = catalogRepository.getSimilarItems(item, similarPool)

        _uiState.update {
            it.copy(
                selectedItem = item,
                selectedSeriesTrackPref = null,
                isLoadingDetails = true,
                selectedSeasonNumber = item.seasons.firstOrNull()?.seasonNumber ?: 1,
                similarItems = similar,
                streamUnavailableMessage = null,
            )
        }

        detailJob = viewModelScope.launch {
            val savedTrackPref = runCatching { libraryRepository.getTrackPreference(item.id) }.getOrNull()
            _uiState.update { state ->
                if (state.selectedItem?.id == item.id) {
                    state.copy(selectedSeriesTrackPref = savedTrackPref)
                } else {
                    state
                }
            }
            if (item.providerId == JellyfinRepository.PROVIDER_ID) {
                val result = jellyfinRepository.fetchItemDetails(item)
                result.fold(
                    onSuccess = { enriched ->
                        val defaultSeason = enriched.seasons
                            .firstOrNull { s -> s.episodes.any { (it.watchProgress ?: 0f) in 0.01f..0.95f } }
                            ?.seasonNumber
                            ?: enriched.seasons.firstOrNull()?.seasonNumber
                            ?: 1
                        _uiState.update { state ->
                            if (state.selectedItem?.id == item.id) {
                                state.copy(
                                    selectedItem = enriched,
                                    isLoadingDetails = false,
                                    selectedSeasonNumber = defaultSeason,
                                )
                            } else {
                                state
                            }
                        }
                    },
                    onFailure = { err ->
                        handleJellyfinError(err) { message ->
                            _uiState.update { state ->
                                if (state.selectedItem?.id == item.id) {
                                    state.copy(
                                        isLoadingDetails = false,
                                        streamUnavailableMessage = message,
                                    )
                                } else {
                                    state
                                }
                            }
                        }
                    },
                )
                return@launch
            }

            val enriched = runCatching { catalogRepository.enrichDetails(item) }.getOrDefault(item)
            val progressMap = runCatching { libraryRepository.getEpisodeProgressMap(enriched.id) }
                .getOrDefault(emptyMap())

            val seasonsWithProgress = enriched.seasons.map { season ->
                season.copy(
                    episodes = season.episodes.map { ep ->
                        val key = "${enriched.id}_s${ep.seasonNumber}_e${ep.episodeNumber}"
                        val saved = progressMap[key]
                        if (saved != null && saved.durationMs > 0L) {
                            ep.copy(
                                watchProgress = (saved.positionMs.toFloat() / saved.durationMs.toFloat()).coerceIn(0.02f, 1f),
                                resumePositionMs = saved.positionMs,
                            )
                        } else {
                            ep
                        }
                    },
                )
            }

            val finalItem = enriched.copy(seasons = seasonsWithProgress)
            val defaultSeason = seasonsWithProgress
                .firstOrNull { s -> s.episodes.any { (it.watchProgress ?: 0f) in 0.01f..0.95f } }
                ?.seasonNumber
                ?: seasonsWithProgress.firstOrNull()?.seasonNumber
                ?: 1

            _uiState.update { state ->
                if (state.selectedItem?.id == item.id) {
                    state.copy(
                        selectedItem = finalItem,
                        isLoadingDetails = false,
                        selectedSeasonNumber = defaultSeason,
                        similarItems = catalogRepository.getSimilarItems(finalItem, (state.allItems + state.classicItems).distinctBy { it.id }),
                    )
                } else {
                    state
                }
            }
        }
    }

    fun closeItemDetails() {
        detailJob?.cancel()
        playbackResolveJob?.cancel()
        _uiState.update {
            it.copy(
                selectedItem = null,
                selectedSeriesTrackPref = null,
                isLoadingDetails = false,
                isResolvingStream = false,
                streamUnavailableMessage = null,
            )
        }
    }

    fun selectSeason(seasonNumber: Int) {
        _uiState.update { it.copy(selectedSeasonNumber = seasonNumber) }
    }

    fun playItem(item: MediaItem, episode: Episode? = null) {
        when (item.resolvedAvailability) {
            PlaybackAvailabilityStatus.DIRECT_PLAYABLE -> Unit
            PlaybackAvailabilityStatus.UNAVAILABLE -> {
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamUnavailableMessage = "\"${item.title}\" has no active playable stream right now.",
                    )
                }
                return
            }
            PlaybackAvailabilityStatus.METADATA_ONLY -> {
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamUnavailableMessage = "\"${item.title}\" does not currently expose a direct stream source in UTV.",
                    )
                }
                return
            }
        }
        playbackResolveJob?.cancel()
        playbackResolveJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingStream = true, streamUnavailableMessage = null) }

            if (item.providerId == JellyfinRepository.PROVIDER_ID) {
                playJellyfinItem(item, episode)
                return@launch
            }

            val targetItem = if (item.mediaType == MediaType.TV_SERIES && item.seasons.isEmpty() && episode == null) {
                runCatching { catalogRepository.enrichDetails(item) }.getOrDefault(item)
            } else {
                item
            }

            val allEpisodes = targetItem.seasons.flatMap { it.episodes }
            val targetEpisode = episode ?: if (targetItem.mediaType == MediaType.TV_SERIES) {
                allEpisodes.firstOrNull { (it.watchProgress ?: 0f) in 0.01f..0.95f }
                    ?: allEpisodes.firstOrNull()
            } else {
                null
            }

            val resolvedSources = runCatching {
                catalogRepository.resolveStreams(
                    mediaItem = targetItem,
                    episode = targetEpisode,
                    preferredQuality = _uiState.value.preferredQuality,
                )
            }.getOrDefault(emptyList())

            if (resolvedSources.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamUnavailableMessage = "No authorized free public-domain or open-licence stream is currently available for \"${targetItem.title}\".",
                    )
                }
                return@launch
            }

            val contentKey = if (targetEpisode != null) {
                "${targetItem.id}_s${targetEpisode.seasonNumber}_e${targetEpisode.episodeNumber}"
            } else {
                targetItem.id
            }
            val resumeMs = runCatching { libraryRepository.getSavedPositionMs(contentKey) }.getOrDefault(0L)
            val trackPref = runCatching { libraryRepository.getTrackPreference(targetItem.id) }.getOrNull()

            _uiState.update {
                it.copy(
                    isResolvingStream = false,
                    streamUnavailableMessage = null,
                    activePlaybackSession = PlaybackSession(
                        mediaItem = targetItem,
                        episode = targetEpisode,
                        allEpisodes = allEpisodes,
                        sources = resolvedSources,
                        initialPositionMs = resumeMs,
                        rememberedAudioCode = trackPref?.audioLanguageCode,
                        rememberedSubtitleCode = trackPref?.subtitleLanguageCode,
                        rememberedSubtitlesEnabled = trackPref?.subtitlesEnabled,
                        rememberedPlaybackSpeed = trackPref?.playbackSpeed,
                    ),
                )
            }
        }
    }

    private suspend fun playJellyfinItem(item: MediaItem, episode: Episode?) {
        val targetItem = if (item.mediaType == MediaType.TV_SERIES && item.seasons.isEmpty() && episode == null) {
            jellyfinRepository.fetchItemDetails(item).getOrDefault(item)
        } else {
            item
        }

        val allEpisodes = targetItem.seasons.flatMap { it.episodes }
        val targetEpisode = episode ?: if (targetItem.mediaType == MediaType.TV_SERIES) {
            allEpisodes.firstOrNull { (it.watchProgress ?: 0f) in 0.01f..0.95f }
                ?: allEpisodes.firstOrNull()
        } else {
            null
        }

        if (targetItem.mediaType == MediaType.TV_SERIES && targetEpisode == null) {
            _uiState.update {
                it.copy(
                    isResolvingStream = false,
                    streamUnavailableMessage = "No episodes were found on your Jellyfin server for \"${targetItem.title}\".",
                )
            }
            return
        }

        val maxBitrate = _uiState.value.preferredQuality.maxBitrateBps
        val resolvedResult = jellyfinRepository.resolvePlayback(
            mediaItem = targetItem,
            episode = targetEpisode,
            maxStreamingBitrate = maxBitrate,
        )

        resolvedResult.fold(
            onSuccess = { resolved ->
                val contentKey = if (targetEpisode != null) {
                    "${targetItem.id}_s${targetEpisode.seasonNumber}_e${targetEpisode.episodeNumber}"
                } else {
                    targetItem.id
                }
                val localResumeMs = runCatching { libraryRepository.getSavedPositionMs(contentKey) }.getOrDefault(0L)
                val initialPos = resolved.resumePositionMs.takeIf { it > 0L } ?: localResumeMs
                val trackPref = runCatching { libraryRepository.getTrackPreference(targetItem.id) }.getOrNull()

                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamUnavailableMessage = null,
                        activePlaybackSession = PlaybackSession(
                            mediaItem = targetItem,
                            episode = targetEpisode,
                            allEpisodes = allEpisodes,
                            sources = resolved.sources,
                            initialPositionMs = initialPos,
                            jellyfinContext = resolved.context,
                            rememberedAudioCode = trackPref?.audioLanguageCode,
                            rememberedSubtitleCode = trackPref?.subtitleLanguageCode,
                            rememberedSubtitlesEnabled = trackPref?.subtitlesEnabled,
                            rememberedPlaybackSpeed = trackPref?.playbackSpeed,
                        ),
                    )
                }
            },
            onFailure = { err ->
                handleJellyfinError(err) { message ->
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            streamUnavailableMessage = message,
                        )
                    }
                }
            },
        )
    }

    fun playEpisodeInActiveSession(episode: Episode) {
        val currentSession = _uiState.value.activePlaybackSession ?: return
        playItem(currentSession.mediaItem, episode)
    }

    fun resumeContinueWatching(entry: ContinueWatchingEntry) {
        playbackResolveJob?.cancel()
        playbackResolveJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingStream = true, streamUnavailableMessage = null) }
            val state = _uiState.value

            // Direct Jellyfin resume flow (queries Jellyfin PlaybackInfo for the exact movie or episode item ID)
            if (entry.providerId == JellyfinRepository.PROVIDER_ID) {
                val session = jellyfinRepository.currentSession()
                if (session == null) {
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            streamUnavailableMessage = "Connect your Jellyfin server to resume \"${entry.title}\".",
                        )
                    }
                    return@launch
                }

                val existingItem = (state.jellyfinMovies + state.jellyfinTvShows + state.jellyfinRecentlyAdded)
                    .firstOrNull { it.id == entry.mediaId }

                val baseMedia = existingItem ?: MediaItem(
                    id = entry.mediaId,
                    title = entry.title,
                    mediaType = entry.mediaType,
                    overview = entry.subtitle,
                    releaseYear = null,
                    durationMinutes = (entry.durationMs / 60_000L).toInt().takeIf { it > 0 },
                    rating = null,
                    qualityLabel = "HD",
                    primaryLanguage = AudioLanguage.ENGLISH,
                    genres = emptyList(),
                    posterArtwork = entry.artworkUrl?.let { ArtworkSource.RemoteUrl(it, headers = entry.artworkHeaders) }
                        ?: ArtworkSource.RemoteUrl(JellyfinUrlValidator.buildPrimaryImageUrl(session.serverUrl, entry.sourceIdentifier), headers = entry.artworkHeaders),
                    backdropArtwork = entry.artworkUrl?.let { ArtworkSource.RemoteUrl(it, headers = entry.artworkHeaders) }
                        ?: ArtworkSource.RemoteUrl(JellyfinUrlValidator.buildPrimaryImageUrl(session.serverUrl, entry.sourceIdentifier), headers = entry.artworkHeaders),
                    providerId = JellyfinRepository.PROVIDER_ID,
                    providerName = session.serverName,
                    sourceIdentifier = entry.mediaId.removePrefix("jf_"),
                    licenceLabel = "Connected Jellyfin Server",
                    hasDirectPlayableStream = true,
                    resumePositionMs = entry.positionMs,
                )

                val enriched = if (entry.mediaType == MediaType.TV_SERIES) {
                    jellyfinRepository.fetchItemDetails(baseMedia).getOrDefault(baseMedia)
                } else {
                    baseMedia
                }
                val allEpisodes = enriched.seasons.flatMap { it.episodes }
                val targetEp = if (entry.mediaType == MediaType.TV_SERIES) {
                    allEpisodes.firstOrNull { it.sourceIdentifier == entry.sourceIdentifier }
                        ?: Episode(
                            id = entry.contentKey,
                            seriesId = enriched.id,
                            seasonNumber = entry.seasonNumber ?: 1,
                            episodeNumber = entry.episodeNumber ?: 1,
                            title = entry.episodeTitle ?: "Episode ${entry.episodeNumber ?: 1}",
                            overview = entry.subtitle,
                            providerId = JellyfinRepository.PROVIDER_ID,
                            sourceIdentifier = entry.sourceIdentifier,
                            resumePositionMs = entry.positionMs,
                        )
                } else {
                    null
                }

                val playbackRes = jellyfinRepository.resolvePlayback(
                    mediaItem = enriched,
                    episode = targetEp,
                    maxStreamingBitrate = state.preferredQuality.maxBitrateBps,
                )
                playbackRes.fold(
                    onSuccess = { resolved ->
                        val resumePos = if (entry.durationMs > 30_000L && entry.positionMs >= (entry.durationMs * 0.95).toLong()) {
                            0L
                        } else {
                            entry.positionMs
                        }
                        val trackPref = runCatching { libraryRepository.getTrackPreference(enriched.id) }.getOrNull()
                        _uiState.update {
                            it.copy(
                                isResolvingStream = false,
                                activePlaybackSession = PlaybackSession(
                                    mediaItem = enriched,
                                    episode = targetEp,
                                    allEpisodes = allEpisodes,
                                    sources = resolved.sources,
                                    initialPositionMs = resumePos,
                                    jellyfinContext = resolved.context,
                                    rememberedAudioCode = trackPref?.audioLanguageCode,
                                    rememberedSubtitleCode = trackPref?.subtitleLanguageCode,
                                    rememberedSubtitlesEnabled = trackPref?.subtitlesEnabled,
                                    rememberedPlaybackSpeed = trackPref?.playbackSpeed,
                                ),
                            )
                        }
                    },
                    onFailure = { err ->
                        handleJellyfinError(err) { message ->
                            _uiState.update {
                                it.copy(isResolvingStream = false, streamUnavailableMessage = message)
                            }
                        }
                    },
                )
                return@launch
            }

            // Standard Open-Catalogue Resume Flow
            val existing = (state.allItems + state.classicItems).firstOrNull { it.id == entry.mediaId }
                ?: state.watchlistItems.firstOrNull { it.id == entry.mediaId }

            val baseItem = existing ?: MediaItem(
                id = entry.mediaId,
                title = entry.title,
                mediaType = entry.mediaType,
                overview = entry.subtitle,
                releaseYear = null,
                durationMinutes = (entry.durationMs / 60_000L).toInt().takeIf { it > 0 },
                rating = null,
                qualityLabel = "HD",
                primaryLanguage = AudioLanguage.ENGLISH,
                genres = emptyList(),
                posterArtwork = entry.artworkUrl?.let { ArtworkSource.RemoteUrl(it) }
                    ?: ArtworkSource.RemoteUrl("https://archive.org/services/img/${entry.sourceIdentifier}"),
                backdropArtwork = entry.artworkUrl?.let { ArtworkSource.RemoteUrl(it) }
                    ?: ArtworkSource.RemoteUrl("https://archive.org/services/img/${entry.sourceIdentifier}"),
                providerId = entry.providerId,
                providerName = entry.providerId,
                sourceIdentifier = entry.sourceIdentifier,
                licenceLabel = "Public Domain / Open Licence",
                hasDirectPlayableStream = true,
            )

            val enrichedItem = if (baseItem.mediaType == MediaType.TV_SERIES && baseItem.seasons.isEmpty()) {
                runCatching { catalogRepository.enrichDetails(baseItem) }.getOrDefault(baseItem)
            } else {
                baseItem
            }

            val allEpisodes = enrichedItem.seasons.flatMap { it.episodes }
            val matchedEpisode = if (entry.seasonNumber != null && entry.episodeNumber != null) {
                allEpisodes.firstOrNull {
                    it.seasonNumber == entry.seasonNumber && it.episodeNumber == entry.episodeNumber
                } ?: Episode(
                    id = entry.contentKey,
                    seriesId = enrichedItem.id,
                    seasonNumber = entry.seasonNumber,
                    episodeNumber = entry.episodeNumber,
                    title = entry.episodeTitle ?: "Episode ${entry.episodeNumber}",
                    overview = entry.subtitle,
                    providerId = entry.providerId,
                    sourceIdentifier = entry.sourceIdentifier,
                )
            } else {
                null
            }

            val resolved = runCatching {
                catalogRepository.resolveStreams(
                    mediaItem = enrichedItem,
                    episode = matchedEpisode,
                    preferredQuality = state.preferredQuality,
                )
            }.getOrDefault(emptyList()).toMutableList()

            val savedUrl = entry.streamUrl
            if (savedUrl != null && StreamUrlValidator.isValidPlayableUrl(savedUrl) && resolved.none { it.url == savedUrl }) {
                val format = StreamUrlValidator.detectFormat(savedUrl)
                resolved.add(
                    StreamSource(
                        url = savedUrl,
                        format = format,
                        providerId = entry.providerId,
                        providerName = enrichedItem.providerName,
                        qualityLabel = "Saved Stream",
                        licenceLabel = enrichedItem.licenceLabel,
                    ),
                )
            }

            if (resolved.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isResolvingStream = false,
                        streamUnavailableMessage = "Unable to re-resolve the stream for \"${entry.title}\". Please check your network connection and retry.",
                    )
                }
                return@launch
            }

            val resumePos = if (entry.durationMs > 30_000L && entry.positionMs >= (entry.durationMs * 0.95).toLong()) {
                0L
            } else {
                entry.positionMs
            }
            val trackPref = runCatching { libraryRepository.getTrackPreference(enrichedItem.id) }.getOrNull()

            _uiState.update {
                it.copy(
                    isResolvingStream = false,
                    activePlaybackSession = PlaybackSession(
                        mediaItem = enrichedItem,
                        episode = matchedEpisode,
                        allEpisodes = allEpisodes,
                        sources = resolved,
                        initialPositionMs = resumePos,
                        rememberedAudioCode = trackPref?.audioLanguageCode,
                        rememberedSubtitleCode = trackPref?.subtitleLanguageCode,
                        rememberedSubtitlesEnabled = trackPref?.subtitlesEnabled,
                        rememberedPlaybackSpeed = trackPref?.playbackSpeed,
                    ),
                )
            }
        }
    }

    fun onPlaybackStarted(session: PlaybackSession, positionMs: Long) {
        val jfContext = session.jellyfinContext ?: return
        viewModelScope.launch {
            jellyfinRepository.reportPlaybackStart(jfContext, positionMs)
        }
    }

    fun savePlaybackProgress(
        session: PlaybackSession,
        positionMs: Long,
        durationMs: Long,
        isPaused: Boolean,
        activeUrl: String?,
    ) {
        if (positionMs < 1_000L) return

        // Report real-time ticks to Jellyfin server if this is a Jellyfin session
        session.jellyfinContext?.let { jfContext ->
            viewModelScope.launch {
                jellyfinRepository.reportPlaybackProgress(
                    context = jfContext,
                    positionMs = positionMs,
                    isPaused = isPaused,
                )
            }
        }

        // Persist open-catalogue items locally in Room (Jellyfin tracks its own Continue Watching on server)
        if (session.mediaItem.providerId != JellyfinRepository.PROVIDER_ID) {
            val artUrl = (session.episode?.thumbnail as? ArtworkSource.RemoteUrl)?.url
                ?: (session.mediaItem.backdropArtwork as? ArtworkSource.RemoteUrl)?.url
                ?: (session.mediaItem.posterArtwork as? ArtworkSource.RemoteUrl)?.url

            val entry = ContinueWatchingEntry(
                contentKey = session.contentKey,
                mediaId = session.mediaItem.id,
                mediaType = session.mediaItem.mediaType,
                title = session.mediaItem.title,
                subtitle = session.mediaItem.metadataSummary.ifEmpty { session.mediaItem.providerName },
                artworkUrl = artUrl,
                seasonNumber = session.episode?.seasonNumber,
                episodeNumber = session.episode?.episodeNumber,
                episodeTitle = session.episode?.title,
                positionMs = positionMs,
                durationMs = durationMs,
                providerId = session.mediaItem.providerId,
                sourceIdentifier = session.episode?.sourceIdentifier?.ifBlank { session.mediaItem.sourceIdentifier }
                    ?: session.mediaItem.sourceIdentifier,
                streamUrl = activeUrl,
                updatedAt = System.currentTimeMillis(),
            )

            viewModelScope.launch {
                runCatching { libraryRepository.saveWatchProgress(entry) }
            }
        }
    }

    fun onPlaybackStopped(
        session: PlaybackSession,
        positionMs: Long,
        durationMs: Long,
        activeUrl: String?,
    ) {
        val jfContext = session.jellyfinContext ?: return
        viewModelScope.launch {
            jellyfinRepository.reportPlaybackStopped(jfContext, positionMs)
            refreshJellyfinDashboard()
        }
    }

    fun exitPlayer() {
        playbackResolveJob?.cancel()
        val currentSession = _uiState.value.activePlaybackSession
        val selected = _uiState.value.selectedItem
        _uiState.update { it.copy(activePlaybackSession = null, isResolvingStream = false) }
        if (currentSession?.jellyfinContext != null) {
            refreshJellyfinDashboard()
        }
        if (selected != null && selected.mediaType == MediaType.TV_SERIES) {
            openItemDetails(selected)
        }
    }

    fun toggleWatchlist(item: MediaItem) {
        viewModelScope.launch {
            runCatching { libraryRepository.toggleWatchlist(item) }
        }
    }

    fun selectMoviesFilter(filter: String) {
        moviesFilterJob?.cancel()
        _uiState.update { it.copy(moviesFilter = filter, moviesPage = 1) }
        if (filter == "All") {
            _uiState.update { it.copy(isLoadingMoviesFilter = false, isLoadingMoreMovies = false) }
            return
        }
        moviesFilterJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoviesFilter = true, isLoadingMoreMovies = false) }
            val results = runCatching { catalogRepository.loadByGenreOrLanguagePaginated(filter, page = 1) }
                .getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    moviesGridItems = results,
                    moviesPage = 1,
                    isLoadingMoviesFilter = false,
                )
            }
        }
    }

    fun loadMoreMovies() {
        val currentFilter = _uiState.value.moviesFilter
        if (currentFilter == "All" || _uiState.value.isLoadingMoreMovies) return
        val nextPage = _uiState.value.moviesPage + 1
        moviesFilterJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreMovies = true) }
            val more = runCatching {
                catalogRepository.loadByGenreOrLanguagePaginated(currentFilter, page = nextPage)
            }.getOrDefault(emptyList())
            _uiState.update { state ->
                state.copy(
                    moviesGridItems = (state.moviesGridItems + more).distinctBy { it.id },
                    moviesPage = nextPage,
                    isLoadingMoreMovies = false,
                )
            }
        }
    }

    fun selectTvFilter(filter: String) {
        tvFilterJob?.cancel()
        _uiState.update { it.copy(tvFilter = filter, tvPage = 1) }
        val remoteCategories = setOf(
            "Telugu Web Series",
            "Hindi Web Series",
            "English Web Series",
            "Trending Web Series",
            "Popular Web Series",
        )
        if (filter !in remoteCategories) {
            _uiState.update { it.copy(isLoadingTvFilter = false) }
            return
        }
        tvFilterJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTvFilter = true) }
            val results = runCatching {
                catalogRepository.loadByGenreOrLanguagePaginated(filter, page = 1)
            }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    tvGridItems = results,
                    tvPage = 1,
                    isLoadingTvFilter = false,
                )
            }
        }
    }

    fun selectClassicsFilter(filter: String) {
        _uiState.update { it.copy(classicsFilter = filter) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchPage = 1) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(isSearching = false, searchResults = emptyList(), searchPage = 1) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(360L)
            executeSearch(trimmed, recordHistory = false, page = 1)
        }
    }

    fun submitSearch(query: String) {
        val trimmed = query.trim()
        _uiState.update { it.copy(searchQuery = trimmed, searchPage = 1) }
        searchJob?.cancel()
        if (trimmed.length < 2) return
        searchJob = viewModelScope.launch {
            executeSearch(trimmed, recordHistory = true, page = 1)
        }
    }

    fun loadMoreSearchResults() {
        val trimmed = _uiState.value.searchQuery.trim()
        if (trimmed.length < 2 || _uiState.value.isLoadingMoreSearch) return
        val nextPage = _uiState.value.searchPage + 1
        searchJob = viewModelScope.launch {
            executeSearch(trimmed, recordHistory = false, page = nextPage)
        }
    }

    private suspend fun executeSearch(query: String, recordHistory: Boolean, page: Int = 1) {
        if (page == 1) {
            _uiState.update { it.copy(isSearching = true, isLoadingMoreSearch = false) }
        } else {
            _uiState.update { it.copy(isLoadingMoreSearch = true) }
        }
        if (recordHistory) {
            runCatching { libraryRepository.recordSearch(query) }
        }
        val stateNow = _uiState.value
        val openResults = runCatching {
            catalogRepository.searchAllProvidersPaginated(
                query = query,
                page = page,
                releaseYear = stateNow.searchReleaseYearFilter,
                languageFilter = stateNow.searchLanguageFilter,
            )
        }.getOrDefault(emptyList())
        val jellyfinResults = if (page == 1 && jellyfinRepository.isConnected()) {
            jellyfinRepository.searchLibrary(query).getOrDefault(emptyList())
        } else {
            emptyList()
        }
        _uiState.update { state ->
            val combined = if (page == 1) {
                (jellyfinResults + openResults).distinctBy { item -> item.id }
            } else {
                (state.searchResults + openResults).distinctBy { item -> item.id }
            }
            state.copy(
                isSearching = false,
                isLoadingMoreSearch = false,
                searchPage = page,
                searchResults = combined,
            )
        }
    }

    fun selectSearchMediaFilter(filter: SearchMediaFilter) {
        _uiState.update { it.copy(searchMediaFilter = filter) }
    }

    fun selectSearchLanguageFilter(language: AudioLanguage?) {
        _uiState.update { it.copy(searchLanguageFilter = language) }
        val q = _uiState.value.searchQuery.trim()
        if (q.length >= 2) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                executeSearch(q, recordHistory = false, page = 1)
            }
        }
    }

    fun selectSearchReleaseYearFilter(year: Int?) {
        _uiState.update { it.copy(searchReleaseYearFilter = year) }
        val q = _uiState.value.searchQuery.trim()
        if (q.length >= 2) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                executeSearch(q, recordHistory = false, page = 1)
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            runCatching { libraryRepository.clearSearchHistory() }
        }
    }

    fun openGenre(tile: GenreTile) {
        genreJob?.cancel()
        _uiState.update {
            it.copy(
                selectedGenre = tile,
                genreItems = emptyList(),
                genrePage = 1,
                isLoadingGenre = true,
            )
        }
        genreJob = viewModelScope.launch {
            val items = runCatching { catalogRepository.loadByGenreOrLanguagePaginated(tile.label, page = 1) }
                .getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    genreItems = items,
                    genrePage = 1,
                    isLoadingGenre = false,
                )
            }
        }
    }

    fun closeGenre() {
        genreJob?.cancel()
        _uiState.update { it.copy(selectedGenre = null, genreItems = emptyList(), isLoadingGenre = false) }
    }

    fun selectProfile(profileId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId }
        _uiState.update {
            it.copy(
                activeProfileId = profileId,
                preferredAudio = profile?.preferredLanguage ?: it.preferredAudio,
            )
        }
    }

    fun setPlatformMode(mode: UiPlatformMode) {
        _uiState.update { it.copy(platformMode = mode) }
    }

    fun setPreferredAudio(language: AudioLanguage) {
        _uiState.update { it.copy(preferredAudio = language) }
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        _uiState.update { it.copy(subtitlesEnabled = enabled) }
    }

    fun setPreferredQuality(quality: QualityTarget) {
        _uiState.update { it.copy(preferredQuality = quality) }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            runCatching { libraryRepository.clearWatchHistory() }
        }
    }

    fun selectHomeLanguageFilter(filter: LanguageDiscoveryFilter) {
        homeLanguageFilterJob?.cancel()
        if (filter == LanguageDiscoveryFilter.ALL) {
            _uiState.update {
                it.copy(
                    homeLanguageFilter = filter,
                    isLoadingHomeLanguageFilter = false,
                    homeLanguageFilteredItems = emptyList(),
                )
            }
            return
        }
        val stateNow = _uiState.value
        val localMatches = (stateNow.allItems + stateNow.jellyfinMovies + stateNow.jellyfinTvShows)
            .distinctBy { it.id }
            .filter { it.matchesLanguageFilter(filter) }

        _uiState.update {
            it.copy(
                homeLanguageFilter = filter,
                homeLanguageFilteredItems = localMatches,
                isLoadingHomeLanguageFilter = true,
            )
        }
        homeLanguageFilterJob = viewModelScope.launch {
            val remote = runCatching { catalogRepository.loadByGenreOrLanguagePaginated(filter.label, page = 1) }
                .getOrDefault(emptyList())
                .filter { it.matchesLanguageFilter(filter) }
            val merged = (localMatches + remote).distinctBy { it.id }
            _uiState.update { current ->
                if (current.homeLanguageFilter == filter) {
                    current.copy(
                        homeLanguageFilteredItems = merged,
                        isLoadingHomeLanguageFilter = false,
                    )
                } else {
                    current
                }
            }
        }
    }

    fun openGenreFromHome(tile: GenreTile) {
        _uiState.update { it.copy(activeSection = AppSection.GENRES, selectedItem = null) }
        openGenre(tile)
    }

    fun onPlayerAudioPreferenceChanged(seriesOrMediaId: String, audioLanguageCode: String?) {
        viewModelScope.launch {
            runCatching { libraryRepository.saveAudioTrackPreference(seriesOrMediaId, audioLanguageCode) }
            refreshSelectedTrackPreference(seriesOrMediaId)
        }
    }

    fun onPlayerSubtitlePreferenceChanged(
        seriesOrMediaId: String,
        subtitleLanguageCode: String?,
        subtitlesEnabled: Boolean,
    ) {
        viewModelScope.launch {
            runCatching {
                libraryRepository.saveSubtitleTrackPreference(
                    seriesOrMediaId = seriesOrMediaId,
                    subtitleLanguageCode = subtitleLanguageCode,
                    subtitlesEnabled = subtitlesEnabled,
                )
            }
            refreshSelectedTrackPreference(seriesOrMediaId)
        }
    }

    fun onPlayerPlaybackSpeedChanged(seriesOrMediaId: String, speed: Float) {
        viewModelScope.launch {
            runCatching { libraryRepository.savePlaybackSpeedPreference(seriesOrMediaId, speed) }
            refreshSelectedTrackPreference(seriesOrMediaId)
        }
    }

    private suspend fun refreshSelectedTrackPreference(seriesOrMediaId: String) {
        val currentSelected = _uiState.value.selectedItem
        if (currentSelected?.id == seriesOrMediaId) {
            val updated = runCatching { libraryRepository.getTrackPreference(seriesOrMediaId) }.getOrNull()
            _uiState.update { state ->
                if (state.selectedItem?.id == seriesOrMediaId) state.copy(selectedSeriesTrackPref = updated) else state
            }
        }
    }

    fun setProviderAdapterEnabled(providerId: String, enabled: Boolean) {
        catalogRepository.setProviderAdapterEnabled(providerId, enabled)
    }

    // ─── Extension Manager Actions (GitHub Repositories Only) ─────────────────

    fun selectExtensionManagerTab(tab: String) {
        _uiState.update { it.copy(extensionManagerTab = tab) }
    }

    fun updateGitHubRepoUrlInput(url: String) {
        _uiState.update {
            it.copy(
                githubRepoUrlInput = url,
                githubInspectionFeedback = null,
                githubAdapterConversionGuidance = null,
                githubAdapterSampleTemplate = null,
            )
        }
    }

    fun inspectGitHubExtensionRepository(overrideUrl: String? = null) {
        val manager = extensionManager ?: return
        val targetUrl = (overrideUrl ?: _uiState.value.githubRepoUrlInput).trim()
        _uiState.update {
            it.copy(
                githubRepoUrlInput = targetUrl,
                isInspectingGitHubRepo = true,
                githubInspectionFeedback = null,
                githubAdapterConversionGuidance = null,
                githubAdapterSampleTemplate = null,
            )
        }
        viewModelScope.launch {
            when (val result = manager.inspectAndDiscoverGitHubRepository(targetUrl)) {
                is com.example.data.extension.GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered -> {
                    val statusNote = when {
                        result.isUpdateToInstalled -> "Update v${result.manifest.version} discovered in ${result.coordinate.normalizedRepoUrl}"
                        result.isDuplicateInstalled -> "Extension '${result.manifest.name}' v${result.manifest.version} is already installed."
                        else -> "Compatible UTV Extension '${result.manifest.name}' v${result.manifest.version} discovered (${result.manifest.licenseSpdx})."
                    }
                    _uiState.update {
                        it.copy(
                            isInspectingGitHubRepo = false,
                            githubInspectionFeedback = statusNote,
                            extensionManagerTab = "Available",
                        )
                    }
                }

                is com.example.data.extension.GitHubExtensionDiscoveryResult.RequiresAdapterConversion -> {
                    _uiState.update {
                        it.copy(
                            isInspectingGitHubRepo = false,
                            githubInspectionFeedback = "Repository inspected: Requires UTV Manifest Adapter Conversion.",
                            githubAdapterConversionGuidance = result.guidanceMessage,
                            githubAdapterSampleTemplate = result.sampleAdapterManifestTemplate,
                        )
                    }
                }

                is com.example.data.extension.GitHubExtensionDiscoveryResult.ValidationFailed -> {
                    _uiState.update {
                        it.copy(
                            isInspectingGitHubRepo = false,
                            githubInspectionFeedback = result.reason,
                        )
                    }
                }
            }
        }
    }

    fun installExtensionRecord(record: com.example.data.extension.ExtensionRecord) {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            val validation = com.example.data.extension.GitHubExtensionUrlValidator.validateGitHubUrl(record.manifest.githubRepositoryUrl)
            val coordinate = (validation as? com.example.data.extension.GitHubRepoValidationResult.ValidRepoUrl)?.coordinate
            manager.installDiscoveredExtension(record.manifest, coordinate)
            _uiState.update {
                it.copy(
                    githubInspectionFeedback = "Installed '${record.name}' v${record.version}.",
                    extensionManagerTab = "Installed",
                )
            }
            loadHomeCatalog(forceRefresh = true)
        }
    }

    fun uninstallExtension(extensionId: String) {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            manager.uninstallExtension(extensionId)
            _uiState.update { current ->
                current.copy(
                    selectedExtensionForDetails = current.selectedExtensionForDetails?.takeIf { it.id != extensionId },
                )
            }
            loadHomeCatalog(forceRefresh = true)
        }
    }

    fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            manager.setExtensionEnabled(extensionId, enabled)
            loadHomeCatalog(forceRefresh = true)
        }
    }

    fun openExtensionDetails(record: com.example.data.extension.ExtensionRecord) {
        _uiState.update { it.copy(selectedExtensionForDetails = record) }
    }

    fun closeExtensionDetails() {
        _uiState.update { it.copy(selectedExtensionForDetails = null) }
    }

    fun saveExtensionSettings(
        extensionId: String,
        preferredLanguageCode: String,
        allowCrossProviderTmdbMatch: Boolean,
        customEndpointOverride: String?,
    ) {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            manager.updateExtensionSettings(
                extensionId = extensionId,
                preferredLanguageCode = preferredLanguageCode,
                allowCrossProviderTmdbMatch = allowCrossProviderTmdbMatch,
                customEndpointOverride = customEndpointOverride,
            )
        }
    }

    fun runExtensionHealthCheck(extensionId: String? = null) {
        val manager = extensionManager ?: return
        _uiState.update { it.copy(isRunningExtensionHealthCheck = true) }
        viewModelScope.launch {
            if (extensionId != null) {
                manager.runHealthCheck(extensionId)
            } else {
                manager.runAllHealthChecks()
            }
            _uiState.update { it.copy(isRunningExtensionHealthCheck = false) }
        }
    }

    fun checkExtensionUpdates() {
        val manager = extensionManager ?: return
        _uiState.update { it.copy(isCheckingExtensionUpdates = true) }
        viewModelScope.launch {
            manager.checkForUpdates()
            _uiState.update { it.copy(isCheckingExtensionUpdates = false) }
        }
    }

    fun applyExtensionUpdate(extensionId: String) {
        val manager = extensionManager ?: return
        viewModelScope.launch {
            manager.applyExtensionUpdate(extensionId)
            loadHomeCatalog(forceRefresh = true)
        }
    }

    // ─── Direct Extension Code Import (Paste Extension Code) ──────────────────

    fun updatePastedExtensionName(name: String) {
        _uiState.update {
            it.copy(
                pastedExtensionNameInput = name,
                pastedCodeInstallFeedback = null,
            )
        }
    }

    fun updatePastedExtensionVersion(version: String) {
        _uiState.update {
            it.copy(
                pastedExtensionVersionInput = version,
                pastedCodeInstallFeedback = null,
            )
        }
    }

    fun updatePastedExtensionCode(code: String) {
        _uiState.update {
            it.copy(
                pastedExtensionCodeInput = code,
                pastedCodeValidationResult = null,
                pastedCodeInstallFeedback = null,
            )
        }
    }

    fun loadSampleExtensionCodeTemplate() {
        _uiState.update {
            it.copy(
                pastedExtensionNameInput = "UTV Open Cinema SDK Streamer",
                pastedExtensionVersionInput = "1.2.0",
                pastedExtensionCodeInput = com.example.data.extension.UtvExtensionCodeSandbox.SAMPLE_SANDBOXED_JS_EXTENSION_TEMPLATE,
                pastedCodeValidationResult = null,
                pastedCodeInstallFeedback = "Loaded UTV Extension SDK v1.0 sample code. Tap 'Validate Code' to inspect.",
            )
        }
    }

    fun clearPastedExtensionCode() {
        _uiState.update {
            it.copy(
                pastedExtensionNameInput = "",
                pastedExtensionVersionInput = "1.0.0",
                pastedExtensionCodeInput = "",
                pastedCodeValidationResult = null,
                pastedCodeInstallFeedback = null,
            )
        }
    }

    fun validatePastedExtensionCode() {
        val state = _uiState.value
        val sandbox = extensionManager?.codeSandbox ?: com.example.data.extension.UtvExtensionCodeSandbox()
        val result = sandbox.validateAndCompileCode(
            rawCode = state.pastedExtensionCodeInput,
            overrideName = state.pastedExtensionNameInput,
            overrideVersion = state.pastedExtensionVersionInput,
        )
        _uiState.update {
            it.copy(
                pastedCodeValidationResult = result,
                pastedCodeInstallFeedback = when (result) {
                    is com.example.data.extension.ExtensionCodeValidationResult.Valid ->
                        "Validation Passed: '${result.manifest.name}' v${result.manifest.version} (${result.detectedFormat}) is ready to install."
                    is com.example.data.extension.ExtensionCodeValidationResult.Rejected ->
                        "Validation Rejected: ${result.reason}"
                },
            )
        }
    }

    fun installValidatedPastedExtension() {
        val manager = extensionManager ?: return
        val state = _uiState.value
        val currentValidation = state.pastedCodeValidationResult
            ?: manager.validatePastedExtensionCode(
                rawCode = state.pastedExtensionCodeInput,
                overrideName = state.pastedExtensionNameInput,
                overrideVersion = state.pastedExtensionVersionInput,
            )

        if (currentValidation !is com.example.data.extension.ExtensionCodeValidationResult.Valid) {
            _uiState.update {
                it.copy(
                    pastedCodeValidationResult = currentValidation,
                    pastedCodeInstallFeedback = (currentValidation as? com.example.data.extension.ExtensionCodeValidationResult.Rejected)?.reason
                        ?: "Please validate extension code before installing.",
                )
            }
            return
        }

        viewModelScope.launch {
            val existing = _uiState.value.extensions.firstOrNull { it.id == currentValidation.manifest.id }
            val record = manager.installValidatedExtensionCode(currentValidation)
            val actionWord = if (existing != null) "Updated" else "Installed"
            _uiState.update {
                it.copy(
                    pastedCodeValidationResult = currentValidation,
                    pastedCodeInstallFeedback = "$actionWord '${record?.name ?: currentValidation.manifest.name}' v${currentValidation.manifest.version} via Sandboxed Direct Code Import.",
                    extensionManagerTab = "Installed",
                )
            }
            loadHomeCatalog(forceRefresh = true)
        }
    }

    private data class LibrarySnapshot(
        val watchlist: List<MediaItem>,
        val watchlistIds: Set<String>,
        val continueWatching: List<ContinueWatchingEntry>,
        val recentSearches: List<String>,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val appContext = context.applicationContext
                val db = UtvDatabase.getInstance(appContext)
                val jellyfinStore = AndroidKeystoreJellyfinSessionStore(appContext)
                val catalogRepo = RealCatalogRepository(
                    catalogCacheDao = db.catalogCacheDao(),
                    extensionDao = db.extensionDao(),
                )
                return UsmanTvViewModel(
                    catalogRepository = catalogRepo,
                    libraryRepository = UserLibraryRepository(db),
                    jellyfinRepository = JellyfinRepository(sessionStore = jellyfinStore),
                    extensionManager = catalogRepo.extensionManager,
                ) as T
            }
        }
    }
}
