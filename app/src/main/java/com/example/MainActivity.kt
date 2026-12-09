package com.example

import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.model.UiPlatformMode
import com.example.ui.phone.PhoneAppShell
import com.example.ui.player.FullScreenPlayerScreen
import com.example.ui.state.UsmanTvViewModel
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.UsmanTvTheme
import com.example.ui.tv.TvAppShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            // Android TV UI stays strictly landscape regardless of video aspect ratio
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            UsmanTvTheme {
                UsmanTvRootApp()
            }
        }
    }
}

@Composable
fun UsmanTvRootApp() {
    val context = LocalContext.current
    val factory = remember(context) { UsmanTvViewModel.factory(context.applicationContext) }
    val viewModel: UsmanTvViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val isTelevisionDevice = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBlack),
    ) {
        // Use smallest screen width (>= 600dp = tablet/TV) so phones rotating to landscape
        // NEVER flip into TvAppShell or trigger an orientation/player recreation loop.
        val smallestWidthDp = minOf(maxWidth, maxHeight)
        val useTvInterface = when (uiState.platformMode) {
            UiPlatformMode.ANDROID_TV -> true
            UiPlatformMode.ANDROID_PHONE -> false
            UiPlatformMode.AUTO -> isTelevisionDevice || (smallestWidthDp >= 600.dp && maxWidth >= maxHeight)
        }
        val isPhoneDevice = !isTelevisionDevice && smallestWidthDp < 600.dp

        // Hoist FullScreenPlayerScreen above shell switching so orientation/window changes
        // NEVER unmount, release, or recreate ExoPlayer mid-playback.
        val playbackSession = uiState.activePlaybackSession
        if (playbackSession != null) {
            FullScreenPlayerScreen(
                session = playbackSession,
                preferredSubtitlesOn = uiState.subtitlesEnabled,
                preferredAudio = uiState.preferredAudio,
                preferredQuality = uiState.preferredQuality,
                isPhoneDevice = isPhoneDevice,
                onPlaybackStarted = viewModel::onPlaybackStarted,
                onSaveProgress = viewModel::savePlaybackProgress,
                onPlaybackStopped = viewModel::onPlaybackStopped,
                onPlayEpisode = viewModel::playEpisodeInActiveSession,
                onAudioPreferenceChanged = viewModel::onPlayerAudioPreferenceChanged,
                onSubtitlePreferenceChanged = viewModel::onPlayerSubtitlePreferenceChanged,
                onSpeedPreferenceChanged = viewModel::onPlayerPlaybackSpeedChanged,
                onExitPlayer = viewModel::exitPlayer,
                modifier = Modifier.fillMaxSize(),
            )
            return@BoxWithConstraints
        }

        if (useTvInterface) {
            TvAppShell(
                uiState = uiState,
                onSelectSection = viewModel::selectSection,
                onSelectHeroIndex = viewModel::selectHeroIndex,
                onSelectHomeLanguageFilter = viewModel::selectHomeLanguageFilter,
                onOpenGenreFromHome = viewModel::openGenreFromHome,
                onOpenDetails = viewModel::openItemDetails,
                onCloseDetails = viewModel::closeItemDetails,
                onPlayItem = viewModel::playItem,
                onResumeContinueWatching = viewModel::resumeContinueWatching,
                onToggleWatchlist = viewModel::toggleWatchlist,
                onSelectSeason = viewModel::selectSeason,
                onSelectMoviesFilter = viewModel::selectMoviesFilter,
                onSelectTvFilter = viewModel::selectTvFilter,
                onSelectClassicsFilter = viewModel::selectClassicsFilter,
                onOpenGenre = viewModel::openGenre,
                onCloseGenre = viewModel::closeGenre,
                onUpdateSearchQuery = viewModel::updateSearchQuery,
                onSubmitSearch = viewModel::submitSearch,
                onSelectSearchFilter = viewModel::selectSearchMediaFilter,
                onClearSearchHistory = viewModel::clearSearchHistory,
                onSelectProfile = viewModel::selectProfile,
                onSetPlatformMode = viewModel::setPlatformMode,
                onSetPreferredAudio = viewModel::setPreferredAudio,
                onSetSubtitlesEnabled = viewModel::setSubtitlesEnabled,
                onSetPreferredQuality = viewModel::setPreferredQuality,
                onClearWatchHistory = viewModel::clearWatchHistory,
                onRetryHome = { viewModel.loadHomeCatalog(forceRefresh = true) },
                onCardFocused = viewModel::recordFocusedCard,
                onUpdateJellyfinServerUrl = viewModel::updateJellyfinServerUrl,
                onUpdateJellyfinUsername = viewModel::updateJellyfinUsername,
                onTestJellyfinServer = viewModel::testJellyfinServerConnection,
                onSignInJellyfin = viewModel::signInToJellyfin,
                onRefreshJellyfin = { viewModel.refreshJellyfinDashboard() },
                onDisconnectJellyfin = viewModel::disconnectJellyfin,
                onSelectJellyfinLibrary = viewModel::selectJellyfinLibrary,
                onUpdateJellyfinSearch = viewModel::updateJellyfinSearchQuery,
                onSubmitJellyfinSearch = viewModel::submitJellyfinSearch,
                onToggleProviderAdapter = viewModel::setProviderAdapterEnabled,
                onSelectExtensionTab = viewModel::selectExtensionManagerTab,
                onUpdateGitHubRepoUrl = viewModel::updateGitHubRepoUrlInput,
                onInspectGitHubRepo = { viewModel.inspectGitHubExtensionRepository() },
                onInstallExtension = viewModel::installExtensionRecord,
                onUninstallExtension = viewModel::uninstallExtension,
                onToggleExtensionEnabled = viewModel::setExtensionEnabled,
                onOpenExtensionDetails = viewModel::openExtensionDetails,
                onCloseExtensionDetails = viewModel::closeExtensionDetails,
                onSaveExtensionSettings = viewModel::saveExtensionSettings,
                onRunExtensionHealthCheck = viewModel::runExtensionHealthCheck,
                onCheckExtensionUpdates = viewModel::checkExtensionUpdates,
                onApplyExtensionUpdate = viewModel::applyExtensionUpdate,
                onUpdatePastedName = viewModel::updatePastedExtensionName,
                onUpdatePastedVersion = viewModel::updatePastedExtensionVersion,
                onUpdatePastedCode = viewModel::updatePastedExtensionCode,
                onLoadSampleCodeTemplate = viewModel::loadSampleExtensionCodeTemplate,
                onClearPastedCode = viewModel::clearPastedExtensionCode,
                onValidatePastedCode = viewModel::validatePastedExtensionCode,
                onInstallValidatedPastedCode = viewModel::installValidatedPastedExtension,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PhoneAppShell(
                uiState = uiState,
                onSelectSection = viewModel::selectSection,
                onSelectHeroIndex = viewModel::selectHeroIndex,
                onSelectHomeLanguageFilter = viewModel::selectHomeLanguageFilter,
                onOpenGenreFromHome = viewModel::openGenreFromHome,
                onOpenDetails = viewModel::openItemDetails,
                onCloseDetails = viewModel::closeItemDetails,
                onPlayItem = viewModel::playItem,
                onResumeContinueWatching = viewModel::resumeContinueWatching,
                onToggleWatchlist = viewModel::toggleWatchlist,
                onSelectSeason = viewModel::selectSeason,
                onSelectMoviesFilter = viewModel::selectMoviesFilter,
                onSelectTvFilter = viewModel::selectTvFilter,
                onSelectClassicsFilter = viewModel::selectClassicsFilter,
                onOpenGenre = viewModel::openGenre,
                onCloseGenre = viewModel::closeGenre,
                onUpdateSearchQuery = viewModel::updateSearchQuery,
                onSubmitSearch = viewModel::submitSearch,
                onSelectSearchFilter = viewModel::selectSearchMediaFilter,
                onClearSearchHistory = viewModel::clearSearchHistory,
                onSelectProfile = viewModel::selectProfile,
                onSetPlatformMode = viewModel::setPlatformMode,
                onSetPreferredAudio = viewModel::setPreferredAudio,
                onSetSubtitlesEnabled = viewModel::setSubtitlesEnabled,
                onSetPreferredQuality = viewModel::setPreferredQuality,
                onClearWatchHistory = viewModel::clearWatchHistory,
                onRetryHome = { viewModel.loadHomeCatalog(forceRefresh = true) },
                onUpdateJellyfinServerUrl = viewModel::updateJellyfinServerUrl,
                onUpdateJellyfinUsername = viewModel::updateJellyfinUsername,
                onTestJellyfinServer = viewModel::testJellyfinServerConnection,
                onSignInJellyfin = viewModel::signInToJellyfin,
                onRefreshJellyfin = { viewModel.refreshJellyfinDashboard() },
                onDisconnectJellyfin = viewModel::disconnectJellyfin,
                onSelectJellyfinLibrary = viewModel::selectJellyfinLibrary,
                onUpdateJellyfinSearch = viewModel::updateJellyfinSearchQuery,
                onSubmitJellyfinSearch = viewModel::submitJellyfinSearch,
                onToggleProviderAdapter = viewModel::setProviderAdapterEnabled,
                onSelectExtensionTab = viewModel::selectExtensionManagerTab,
                onUpdateGitHubRepoUrl = viewModel::updateGitHubRepoUrlInput,
                onInspectGitHubRepo = { viewModel.inspectGitHubExtensionRepository() },
                onInstallExtension = viewModel::installExtensionRecord,
                onUninstallExtension = viewModel::uninstallExtension,
                onToggleExtensionEnabled = viewModel::setExtensionEnabled,
                onOpenExtensionDetails = viewModel::openExtensionDetails,
                onCloseExtensionDetails = viewModel::closeExtensionDetails,
                onSaveExtensionSettings = viewModel::saveExtensionSettings,
                onRunExtensionHealthCheck = viewModel::runExtensionHealthCheck,
                onCheckExtensionUpdates = viewModel::checkExtensionUpdates,
                onApplyExtensionUpdate = viewModel::applyExtensionUpdate,
                onUpdatePastedName = viewModel::updatePastedExtensionName,
                onUpdatePastedVersion = viewModel::updatePastedExtensionVersion,
                onUpdatePastedCode = viewModel::updatePastedExtensionCode,
                onLoadSampleCodeTemplate = viewModel::loadSampleExtensionCodeTemplate,
                onClearPastedCode = viewModel::clearPastedExtensionCode,
                onValidatePastedCode = viewModel::validatePastedExtensionCode,
                onInstallValidatedPastedCode = viewModel::installValidatedPastedExtension,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
