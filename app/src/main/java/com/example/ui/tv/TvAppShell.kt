package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import com.example.domain.model.AppSection
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.Episode
import com.example.domain.model.LanguageDiscoveryFilter
import com.example.domain.model.MediaItem
import com.example.domain.model.UiPlatformMode
import com.example.ui.state.GenreTile
import com.example.ui.state.QualityTarget
import com.example.ui.state.SearchMediaFilter
import com.example.ui.state.UtvUiState
import com.example.ui.theme.MidnightBlack

/**
 * Android TV Root Shell using a Box overlay architecture:
 * Main content stays stably padded at TV_SIDEBAR_COLLAPSED_WIDTH (76.dp) while
 * TvNavigationSidebar expands smoothly over a left gradient scrim on focus (zero reflow).
 */
@Composable
fun TvAppShell(
    uiState: UtvUiState,
    onSelectSection: (AppSection) -> Unit,
    onSelectHeroIndex: (Int) -> Unit,
    onSelectHomeLanguageFilter: (LanguageDiscoveryFilter) -> Unit,
    onOpenGenreFromHome: (GenreTile) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onCloseDetails: () -> Unit,
    onPlayItem: (MediaItem, Episode?) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectMoviesFilter: (String) -> Unit,
    onSelectTvFilter: (String) -> Unit,
    onSelectClassicsFilter: (String) -> Unit,
    onOpenGenre: (GenreTile) -> Unit,
    onCloseGenre: () -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectSearchFilter: (SearchMediaFilter) -> Unit,
    onClearSearchHistory: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetPlatformMode: (UiPlatformMode) -> Unit,
    onSetPreferredAudio: (AudioLanguage) -> Unit,
    onSetSubtitlesEnabled: (Boolean) -> Unit,
    onSetPreferredQuality: (QualityTarget) -> Unit,
    onClearWatchHistory: () -> Unit,
    onRetryHome: () -> Unit,
    onCardFocused: (railId: String, itemId: String) -> Unit,
    onUpdateJellyfinServerUrl: (String) -> Unit,
    onUpdateJellyfinUsername: (String) -> Unit,
    onTestJellyfinServer: () -> Unit,
    onSignInJellyfin: (String) -> Unit,
    onRefreshJellyfin: () -> Unit,
    onDisconnectJellyfin: () -> Unit,
    onSelectJellyfinLibrary: (String?) -> Unit,
    onUpdateJellyfinSearch: (String) -> Unit,
    onSubmitJellyfinSearch: (String) -> Unit,
    onToggleProviderAdapter: (providerId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onSelectExtensionTab: (String) -> Unit = {},
    onUpdateGitHubRepoUrl: (String) -> Unit = {},
    onInspectGitHubRepo: () -> Unit = {},
    onInstallExtension: (com.example.data.extension.ExtensionRecord) -> Unit = {},
    onUninstallExtension: (String) -> Unit = {},
    onToggleExtensionEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onOpenExtensionDetails: (com.example.data.extension.ExtensionRecord) -> Unit = {},
    onCloseExtensionDetails: () -> Unit = {},
    onSaveExtensionSettings: (String, String, Boolean, String?) -> Unit = { _, _, _, _ -> },
    onRunExtensionHealthCheck: (String?) -> Unit = {},
    onCheckExtensionUpdates: () -> Unit = {},
    onApplyExtensionUpdate: (String) -> Unit = {},
    onUpdatePastedName: (String) -> Unit = {},
    onUpdatePastedVersion: (String) -> Unit = {},
    onUpdatePastedCode: (String) -> Unit = {},
    onLoadSampleCodeTemplate: () -> Unit = {},
    onClearPastedCode: () -> Unit = {},
    onValidatePastedCode: () -> Unit = {},
    onInstallValidatedPastedCode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {

    // Return to Home on Back from non-Home sections
    BackHandler(enabled = uiState.selectedItem == null && uiState.activeSection != AppSection.HOME) {
        if (uiState.activeSection == AppSection.GENRES && uiState.selectedGenre != null) {
            onCloseGenre()
        } else if (uiState.activeSection == AppSection.EXTENSIONS && uiState.selectedExtensionForDetails != null) {
            onCloseExtensionDetails()
        } else {
            onSelectSection(AppSection.HOME)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .testTag("tv_app_shell"),
    ) {
        // Stable content area anchored at collapsed sidebar width (76.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = TV_SIDEBAR_COLLAPSED_WIDTH),
        ) {
            val selected = uiState.selectedItem
            if (selected != null) {
                TvMediaDetailScreen(
                    item = selected,
                    isLoadingDetails = uiState.isLoadingDetails,
                    selectedSeasonNumber = uiState.selectedSeasonNumber,
                    inWatchlist = selected.id in uiState.watchlistIds,
                    isResolvingStream = uiState.isResolvingStream,
                    streamUnavailableMessage = uiState.streamUnavailableMessage,
                    similarItems = uiState.similarItems,
                    onBack = onCloseDetails,
                    onPlay = onPlayItem,
                    onToggleWatchlist = onToggleWatchlist,
                    onSelectSeason = onSelectSeason,
                    onOpenSimilar = onOpenDetails,
                    selectedSeriesTrackPref = uiState.selectedSeriesTrackPref,
                )
            } else {
                when (uiState.activeSection) {
                    AppSection.HOME -> TvHomeScreen(
                        uiState = uiState,
                        onPlayItem = { onPlayItem(it, null) },
                        onOpenDetails = onOpenDetails,
                        onToggleWatchlist = onToggleWatchlist,
                        onSelectHeroIndex = onSelectHeroIndex,
                        onSelectLanguageFilter = onSelectHomeLanguageFilter,
                        onOpenGenreFromHome = onOpenGenreFromHome,
                        onResumeContinueWatching = onResumeContinueWatching,
                        onRetryLoad = onRetryHome,
                        onCardFocused = onCardFocused,
                    )

                    AppSection.JELLYFIN -> TvJellyfinScreen(
                        uiState = uiState,
                        onUpdateServerUrl = onUpdateJellyfinServerUrl,
                        onUpdateUsername = onUpdateJellyfinUsername,
                        onTestServer = onTestJellyfinServer,
                        onSignIn = onSignInJellyfin,
                        onRefresh = onRefreshJellyfin,
                        onDisconnect = onDisconnectJellyfin,
                        onSelectLibrary = onSelectJellyfinLibrary,
                        onUpdateSearchQuery = onUpdateJellyfinSearch,
                        onSubmitSearch = onSubmitJellyfinSearch,
                        onOpenDetails = onOpenDetails,
                        onResumeContinueWatching = onResumeContinueWatching,
                    )

                    AppSection.EXTENSIONS -> com.example.ui.extension.UtvExtensionManagerScreen(
                        uiState = uiState,
                        isTvLayout = true,
                        onOpenDrawer = null,
                        onSelectTab = onSelectExtensionTab,
                        onUpdateGitHubUrl = onUpdateGitHubRepoUrl,
                        onInspectGitHubRepo = onInspectGitHubRepo,
                        onInstallExtension = onInstallExtension,
                        onUninstallExtension = onUninstallExtension,
                        onToggleExtensionEnabled = onToggleExtensionEnabled,
                        onOpenExtensionDetails = onOpenExtensionDetails,
                        onCloseExtensionDetails = onCloseExtensionDetails,
                        onSaveExtensionSettings = onSaveExtensionSettings,
                        onRunHealthCheck = onRunExtensionHealthCheck,
                        onCheckUpdates = onCheckExtensionUpdates,
                        onApplyUpdate = onApplyExtensionUpdate,
                        onUpdatePastedName = onUpdatePastedName,
                        onUpdatePastedVersion = onUpdatePastedVersion,
                        onUpdatePastedCode = onUpdatePastedCode,
                        onLoadSampleCodeTemplate = onLoadSampleCodeTemplate,
                        onClearPastedCode = onClearPastedCode,
                        onValidatePastedCode = onValidatePastedCode,
                        onInstallValidatedPastedCode = onInstallValidatedPastedCode,
                    )

                    AppSection.MOVIES -> TvMoviesScreen(
                        uiState = uiState,
                        onSelectFilter = onSelectMoviesFilter,
                        onOpenDetails = onOpenDetails,
                    )

                    AppSection.TV_SHOWS -> TvShowsScreen(
                        uiState = uiState,
                        onSelectFilter = onSelectTvFilter,
                        onOpenDetails = onOpenDetails,
                    )

                    AppSection.CLASSICS -> TvClassicsScreen(
                        uiState = uiState,
                        onSelectFilter = onSelectClassicsFilter,
                        onOpenDetails = onOpenDetails,
                    )

                    AppSection.GENRES -> TvGenresScreen(
                        uiState = uiState,
                        onOpenGenre = onOpenGenre,
                        onCloseGenre = onCloseGenre,
                        onOpenDetails = onOpenDetails,
                    )

                    AppSection.SEARCH -> TvSearchScreen(
                        uiState = uiState,
                        onQueryChange = onUpdateSearchQuery,
                        onSubmitSearch = onSubmitSearch,
                        onSelectFilter = onSelectSearchFilter,
                        onClearHistory = onClearSearchHistory,
                        onOpenDetails = onOpenDetails,
                    )

                    AppSection.WATCHLIST -> TvWatchlistScreen(
                        items = uiState.watchlistItems,
                        onOpenDetails = onOpenDetails,
                        onBrowseHome = { onSelectSection(AppSection.HOME) },
                    )

                    AppSection.PROFILE -> TvProfileScreen(
                        uiState = uiState,
                        onSelectProfile = onSelectProfile,
                    )

                    AppSection.SETTINGS -> TvSettingsScreen(
                        uiState = uiState,
                        onSetPlatformMode = onSetPlatformMode,
                        onSetPreferredAudio = onSetPreferredAudio,
                        onSetSubtitlesEnabled = onSetSubtitlesEnabled,
                        onSetPreferredQuality = onSetPreferredQuality,
                        onClearWatchHistory = onClearWatchHistory,
                        onToggleProviderAdapter = onToggleProviderAdapter,
                    )
                }
            }
        }

        // Expandable Left Sidebar Overlay (highest zIndex, zero reflow)
        TvNavigationSidebar(
            activeSection = uiState.activeSection,
            watchlistCount = uiState.watchlistItems.size,
            isJellyfinConnected = uiState.isJellyfinConnected,
            onSelectSection = onSelectSection,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .zIndex(10f),
        )
    }
}
