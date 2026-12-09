package com.example.ui.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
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
import com.example.ui.theme.IceBlue
import com.example.ui.theme.IceBlueTint
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.tv.sectionIcon
import kotlinx.coroutines.launch

@Composable
fun PhoneAppShell(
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

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BackHandler(enabled = !drawerState.isOpen && uiState.selectedItem == null && uiState.activeSection != AppSection.HOME) {
        if (uiState.activeSection == AppSection.GENRES && uiState.selectedGenre != null) {
            onCloseGenre()
        } else if (uiState.activeSection == AppSection.EXTENSIONS && uiState.selectedExtensionForDetails != null) {
            onCloseExtensionDetails()
        } else {
            onSelectSection(AppSection.HOME)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MidnightNavy,
                drawerContentColor = TextPrimary,
                modifier = Modifier.width(272.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MidnightBlack)
                                .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_utv_icon_clean_1796728772661),
                                contentDescription = stringResource(R.string.brand_wordmark),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.brand_wordmark),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                            )
                            Text(
                                text = "CINEMATIC",
                                style = MaterialTheme.typography.labelSmall,
                                color = IceBlue,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(SubtleDivider),
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    AppSection.entries.forEach { section ->
                        val selected = uiState.activeSection == section
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) IceBlueTint else MidnightNavy)
                                .clickable {
                                    scope.launch { drawerState.close() }
                                    onSelectSection(section)
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = sectionIcon(section, filled = selected),
                                    contentDescription = section.label,
                                    tint = if (selected) IceBlue else TextMuted,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = section.label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (selected) TextPrimary else TextSecondary,
                                )
                            }
                            if (section == AppSection.JELLYFIN && uiState.isJellyfinConnected) {
                                Text(
                                    text = "ON",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IceBlue,
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("phone_app_shell"),
    ) {
        val selected = uiState.selectedItem
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            Scaffold(
                containerColor = MidnightBlack,
                bottomBar = {
                    if (selected == null && !isLandscape) {
                        PhoneBottomBar(
                            activeSection = uiState.activeSection,
                            onSelectSection = onSelectSection,
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding()),
                ) {
                    if (selected == null && isLandscape) {
                        PhoneLandscapeRail(
                            activeSection = uiState.activeSection,
                            onSelectSection = onSelectSection,
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        val openDrawerAction: () -> Unit = { scope.launch { drawerState.open() } }
                        if (selected != null) {
                            PhoneMediaDetailScreen(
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
                                AppSection.HOME -> PhoneHomeScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onPlayItem = { onPlayItem(it, null) },
                                    onOpenDetails = onOpenDetails,
                                    onToggleWatchlist = onToggleWatchlist,
                                    onSelectHeroIndex = onSelectHeroIndex,
                                    onSelectLanguageFilter = onSelectHomeLanguageFilter,
                                    onOpenGenreFromHome = onOpenGenreFromHome,
                                    onResumeContinueWatching = onResumeContinueWatching,
                                    onRetryLoad = onRetryHome,
                                )

                                AppSection.JELLYFIN -> PhoneJellyfinScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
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
                                    isTvLayout = false,
                                    onOpenDrawer = openDrawerAction,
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

                                AppSection.MOVIES -> PhoneMoviesScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onSelectFilter = onSelectMoviesFilter,
                                    onOpenDetails = onOpenDetails,
                                )

                                AppSection.TV_SHOWS -> PhoneTvShowsScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onSelectFilter = onSelectTvFilter,
                                    onOpenDetails = onOpenDetails,
                                )

                                AppSection.CLASSICS -> PhoneClassicsScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onSelectFilter = onSelectClassicsFilter,
                                    onOpenDetails = onOpenDetails,
                                )

                                AppSection.GENRES -> PhoneGenresScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onOpenGenre = onOpenGenre,
                                    onCloseGenre = onCloseGenre,
                                    onOpenDetails = onOpenDetails,
                                )

                                AppSection.SEARCH -> PhoneSearchScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onQueryChange = onUpdateSearchQuery,
                                    onSubmitSearch = onSubmitSearch,
                                    onSelectFilter = onSelectSearchFilter,
                                    onClearHistory = onClearSearchHistory,
                                    onOpenDetails = onOpenDetails,
                                )

                                AppSection.WATCHLIST -> PhoneWatchlistScreen(
                                    items = uiState.watchlistItems,
                                    onOpenDrawer = openDrawerAction,
                                    onOpenDetails = onOpenDetails,
                                    onBrowseHome = { onSelectSection(AppSection.HOME) },
                                )

                                AppSection.PROFILE -> PhoneProfileScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
                                    onSelectProfile = onSelectProfile,
                                )

                                AppSection.SETTINGS -> PhoneSettingsScreen(
                                    uiState = uiState,
                                    onOpenDrawer = openDrawerAction,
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
                }
            }
        }
    }
}
