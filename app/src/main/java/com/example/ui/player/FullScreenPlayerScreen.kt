package com.example.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.domain.model.AudioLanguage
import com.example.domain.model.Episode
import com.example.domain.model.PlaybackSession
import com.example.player.PlaybackDiagnosticsExporter
import com.example.player.PlaybackDiagnosticsSnapshot
import com.example.player.TrackOption
import com.example.player.UtvPlayerController
import com.example.ui.components.FrostedActionButton
import com.example.ui.components.FrostedElevation
import com.example.ui.components.FrostedPanel
import com.example.ui.components.MatteBadge
import com.example.ui.state.QualityTarget
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimStrong
import com.example.ui.theme.SilverBlue
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private enum class PlayerMenuType {
    NONE,
    QUALITY,
    AUDIO,
    SUBTITLES,
    SPEED,
    SOURCE,
    DIAGNOSTICS,
}

private val TopHudGradient = Brush.verticalGradient(
    colors = listOf(ScrimStrong, ScrimMedium, ScrimClear),
)

private val BottomHudGradient = Brush.verticalGradient(
    colors = listOf(ScrimClear, ScrimMedium, ScrimStrong),
)

private val PlaybackSpeeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(UnstableApi::class)
@Composable
fun FullScreenPlayerScreen(
    session: PlaybackSession,
    preferredSubtitlesOn: Boolean,
    preferredAudio: AudioLanguage,
    preferredQuality: QualityTarget,
    isPhoneDevice: Boolean,
    onSaveProgress: (session: PlaybackSession, positionMs: Long, durationMs: Long, isPaused: Boolean, activeUrl: String?) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onExitPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    onPlaybackStarted: (session: PlaybackSession, positionMs: Long) -> Unit = { _, _ -> },
    onPlaybackStopped: (session: PlaybackSession, positionMs: Long, durationMs: Long, activeUrl: String?) -> Unit = { _, _, _, _ -> },
    onAudioPreferenceChanged: (seriesOrMediaId: String, audioLanguageCode: String?) -> Unit = { _, _ -> },
    onSubtitlePreferenceChanged: (seriesOrMediaId: String, subtitleLanguageCode: String?, enabled: Boolean) -> Unit = { _, _, _ -> },
    onSpeedPreferenceChanged: (seriesOrMediaId: String, speed: Float) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentSaveProgress by rememberUpdatedState(onSaveProgress)
    val currentPlaybackStarted by rememberUpdatedState(onPlaybackStarted)
    val currentPlaybackStopped by rememberUpdatedState(onPlaybackStopped)
    val currentAudioPrefChanged by rememberUpdatedState(onAudioPreferenceChanged)
    val currentSubtitlePrefChanged by rememberUpdatedState(onSubtitlePreferenceChanged)
    val currentSpeedPrefChanged by rememberUpdatedState(onSpeedPreferenceChanged)

    // Use TextureView on Android phones (reliable across Compose layers, Android 13, and orientation changes)
    // and SurfaceView on Android TV for native 4K/HDR hardware overlay plane rendering.
    val surfaceTypeLabel = if (isPhoneDevice) "TextureView (Phone)" else "SurfaceView (Android TV)"

    // Key controller strictly on contentKey + source URLs so orientation or unrelated UI recompositions
    // NEVER destroy and recreate ExoPlayer.
    val sourceKey = remember(session.sources) { session.sources.map { it.url } }
    val controller = remember(session.contentKey, sourceKey) {
        UtvPlayerController(
            context = context,
            session = session,
            preferredSubtitlesOn = preferredSubtitlesOn,
            preferredAudio = preferredAudio,
            preferredQuality = preferredQuality,
            surfaceTypeLabel = surfaceTypeLabel,
            onAudioPreferenceChanged = { code ->
                currentAudioPrefChanged(session.seriesPreferenceKey, code)
            },
            onSubtitlePreferenceChanged = { code, enabled ->
                currentSubtitlePrefChanged(session.seriesPreferenceKey, code, enabled)
            },
            onSpeedPreferenceChanged = { speed ->
                currentSpeedPrefChanged(session.seriesPreferenceKey, speed)
            },
        )
    }
    val hudState by controller.hudState.collectAsStateWithLifecycle()
    val diagnosticsSnapshot by controller.diagnostics.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isCurrentlyLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var controlsVisible by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf(PlayerMenuType.NONE) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var upNextSeconds by remember(session.contentKey) { mutableStateOf<Int?>(null) }
    var upNextDismissed by remember(session.contentKey) { mutableStateOf(false) }
    var isPhoneImmersiveFullscreen by remember(session.contentKey) { mutableStateOf(false) }
    var activePlayerView by remember { mutableStateOf<PlayerView?>(null) }

    // Smooth seek scrubbing state — avoids hammering exoPlayer.seekTo() on every drag frame
    var isScrubbing by remember(controller) { mutableStateOf(false) }
    var scrubFraction by remember(controller) { mutableFloatStateOf(0f) }

    val playPauseFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }

    // 1. Dedicated Player Resource Lifecycle (keyed on controller only — uses controller.session so
    // episode transitions always save/stop the outgoing session rather than the incoming one!)
    DisposableEffect(controller) {
        onDispose {
            val ownedSession = controller.session
            val finalPos = controller.currentSafePositionMs()
            val finalDur = controller.currentSafeDurationMs()
            val activeUrl = controller.hudState.value.activeSource?.url
            currentSaveProgress(ownedSession, finalPos, finalDur, true, activeUrl)
            currentPlaybackStopped(ownedSession, finalPos, finalDur, activeUrl)
            controller.release()
        }
    }

    // 2. Keep Screen On + Respect Device Orientation Settings on Phones (never force-rotate phones on open;
    // phones enter landscape fullscreen only when user taps Fullscreen or rotates the device naturally).
    // Android TV remains strictly landscape via MainActivity.
    DisposableEffect(activity, isPhoneDevice, isPhoneImmersiveFullscreen, isCurrentlyLandscape) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val shouldHideSystemBars = !isPhoneDevice || isPhoneImmersiveFullscreen || isCurrentlyLandscape
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (shouldHideSystemBars) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (isPhoneDevice && isPhoneImmersiveFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else if (isPhoneDevice) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            if (isPhoneDevice) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // 3. Activity & PlayerView Lifecycle Pause / Resume (prevents background audio-only black-screen glitches)
    DisposableEffect(lifecycleOwner, controller, activePlayerView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val pos = controller.currentSafePositionMs()
                    val dur = controller.currentSafeDurationMs()
                    val url = controller.hudState.value.activeSource?.url
                    if (pos > 1_000L) {
                        currentSaveProgress(controller.session, pos, dur, true, url)
                    }
                    activePlayerView?.onPause()
                    controller.onHostPause()
                }

                Lifecycle.Event.ON_RESUME -> {
                    activePlayerView?.onResume()
                    controller.onHostResume()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Report playback start once controller initializes
    LaunchedEffect(controller) {
        currentPlaybackStarted(controller.session, controller.session.initialPositionMs)
    }

    // Poll progress every 1s & report progress every 5s (to Room + Jellyfin session API)
    LaunchedEffect(controller) {
        var tick = 0
        while (true) {
            controller.pollProgress()
            tick++
            if (tick % 5 == 0) {
                val state = controller.hudState.value
                if (state.positionMs > 1_000L) {
                    currentSaveProgress(controller.session, state.positionMs, state.durationMs, !state.isPlaying, state.activeSource?.url)
                }
            }
            delay(1_000L)
        }
    }

    // Auto-hide controls after 5s of playback inactivity (paused while scrubbing or menu open)
    LaunchedEffect(controlsVisible, hudState.isPlaying, activeMenu, lastInteractionMs, isScrubbing) {
        if (controlsVisible && hudState.isPlaying && !isScrubbing && activeMenu == PlayerMenuType.NONE && hudState.errorMessage == null) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    // Automatic Next Episode 8-second countdown when episode ends
    LaunchedEffect(hudState.hasEnded, session.nextEpisode) {
        val next = session.nextEpisode
        if (hudState.hasEnded && next != null) {
            upNextDismissed = false
            for (sec in 8 downTo 1) {
                upNextSeconds = sec
                delay(1_000L)
            }
            upNextSeconds = null
            onPlayEpisode(next)
        } else {
            upNextSeconds = null
        }
    }

    val preEndNextEpisode = session.nextEpisode?.takeIf {
        upNextSeconds == null &&
            !upNextDismissed &&
            !hudState.hasEnded &&
            hudState.durationMs > 90_000L &&
            (hudState.durationMs - hudState.positionMs) in 1_000L..15_000L
    }

    LaunchedEffect(controlsVisible, activeMenu, hudState.errorMessage) {
        if (activeMenu == PlayerMenuType.NONE && hudState.errorMessage == null) {
            if (controlsVisible) {
                runCatching { playPauseFocus.requestFocus() }
            } else {
                // Keep focus anchored on the root player container when HUD auto-hides so
                // Android TV remote D-pad and Media keys ALWAYS keep working.
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    BackHandler {
        when {
            activeMenu != PlayerMenuType.NONE -> activeMenu = PlayerMenuType.NONE
            upNextSeconds != null -> upNextSeconds = null
            isPhoneDevice && isPhoneImmersiveFullscreen -> isPhoneImmersiveFullscreen = false
            controlsVisible && hudState.isPlaying && hudState.errorMessage == null -> controlsVisible = false
            else -> onExitPlayer()
        }
    }

    fun registerInteraction() {
        lastInteractionMs = System.currentTimeMillis()
        if (!controlsVisible) controlsVisible = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepBlack)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        controller.togglePlayPause()
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        controller.play()
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        controller.pause()
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        controller.seekBy(10_000L)
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        controller.seekBy(-10_000L)
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        session.nextEpisode?.let(onPlayEpisode)
                        true
                    }

                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        session.previousEpisode?.let(onPlayEpisode)
                        true
                    }

                    KeyEvent.KEYCODE_VOLUME_MUTE -> {
                        controller.toggleMute()
                        registerInteraction()
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!controlsVisible && activeMenu == PlayerMenuType.NONE) {
                            controller.seekBy(-10_000L)
                            registerInteraction()
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!controlsVisible && activeMenu == PlayerMenuType.NONE) {
                            controller.seekBy(10_000L)
                            registerInteraction()
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }

                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    -> {
                        if (!controlsVisible) {
                            registerInteraction()
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }

                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    -> {
                        registerInteraction()
                        false
                    }

                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (activeMenu != PlayerMenuType.NONE) {
                    activeMenu = PlayerMenuType.NONE
                } else {
                    controlsVisible = !controlsVisible
                    lastInteractionMs = System.currentTimeMillis()
                }
            }
            .testTag("fullscreen_player_screen"),
    ) {
        // Real Native AndroidX Media3 Surface:
        // - TextureView inflated via XML on phones (prevents Android 13 / Compose black-screen & rotation glitches)
        // - SurfaceView inflated via XML on Android TV (native hardware 4K/HDR plane)
        AndroidView(
            factory = { ctx ->
                val layoutRes = if (isPhoneDevice) {
                    R.layout.utv_player_view_texture
                } else {
                    R.layout.utv_player_view_surface
                }
                (LayoutInflater.from(ctx).inflate(layoutRes, null, false) as PlayerView).apply {
                    useController = false
                    keepScreenOn = true
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    resizeMode = hudState.resizeMode.playerViewMode
                    subtitleView?.apply {
                        setStyle(
                            CaptionStyleCompat(
                                AndroidColor.WHITE,
                                AndroidColor.argb(165, 8, 12, 20),
                                AndroidColor.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                AndroidColor.BLACK,
                                null,
                            ),
                        )
                        setBottomPaddingFraction(0.10f)
                        setApplyEmbeddedStyles(false)
                        setApplyEmbeddedFontSizes(false)
                    }
                    player = controller.exoPlayer
                    onResume()
                    activePlayerView = this
                    controller.onSurfaceAttached(surfaceTypeLabel)
                }
            },
            update = { view ->
                if (view.player != controller.exoPlayer) {
                    view.player = controller.exoPlayer
                    controller.onSurfaceAttached(surfaceTypeLabel)
                }
                if (view.resizeMode != hudState.resizeMode.playerViewMode) {
                    view.resizeMode = hudState.resizeMode.playerViewMode
                }
            },
            onRelease = { view ->
                view.onPause()
                view.player = null
                if (activePlayerView === view) {
                    activePlayerView = null
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle Automatic Failover Notice Banner
        hudState.failoverNotice?.let { notice ->
            if (hudState.errorMessage == null) {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 84.dp),
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelMedium,
                        color = IceBlue,
                    )
                }
            }
        }

        // Buffering Indicator
        if (hudState.isBuffering && hudState.errorMessage == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        color = IceBlue,
                        trackColor = ProgressTrack,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = hudState.activeSource?.let { "Buffering • ${it.providerName} (${it.format.label})" }
                            ?: "Loading stream…",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        // Playback Error + Retry + Alternative Source Switcher Overlay
        hudState.errorMessage?.let { errorMsg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MidnightBlack.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center,
            ) {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(28.dp),
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 520.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(R.string.player_error_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = StatusError,
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        if (session.sources.size > 1) {
                            Text(
                                text = "${hudState.failedSourceIndices.size} of ${session.sources.size} authorized sources failed.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            FrostedActionButton(
                                text = stringResource(R.string.action_retry),
                                icon = Icons.Filled.Refresh,
                                isPrimary = true,
                                onClick = { controller.retryCurrentSource() },
                                modifier = Modifier.testTag("player_retry_button"),
                            )
                            if (session.sources.size > 1) {
                                FrostedActionButton(
                                    text = "Switch Source",
                                    icon = Icons.Filled.Tune,
                                    onClick = { activeMenu = PlayerMenuType.SOURCE },
                                    modifier = Modifier.testTag("player_error_switch_source"),
                                )
                            }
                            FrostedActionButton(
                                text = "Diagnostics",
                                icon = Icons.Filled.BugReport,
                                onClick = { activeMenu = PlayerMenuType.DIAGNOSTICS },
                                modifier = Modifier.testTag("player_error_diagnostics_button"),
                            )
                            FrostedActionButton(
                                text = stringResource(R.string.action_back),
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                onClick = onExitPlayer,
                            )
                        }
                    }
                }
            }
        }

        // Cinematic Controls HUD
        AnimatedVisibility(
            visible = controlsVisible && hudState.errorMessage == null && activeMenu == PlayerMenuType.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TopHudGradient)
                        .then(if (isPhoneDevice && !isCurrentlyLandscape && !isPhoneImmersiveFullscreen) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = if (isPhoneDevice) 18.dp else 28.dp, vertical = 18.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        PlayerIconControl(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            onClick = onExitPlayer,
                            modifier = Modifier.testTag("player_back_button"),
                        )
                        Column {
                            Text(
                                text = session.displayTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            hudState.activeSource?.let { src ->
                                val modePart = src.playMethodLabel?.let { "  •  $it" } ?: ""
                                val resPart = if (hudState.videoHeight > 0) "  •  ${hudState.videoHeight}p" else ""
                                Text(
                                    text = "${src.providerName}$modePart  •  ${src.format.label}$resPart",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IceBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MatteBadge(
                            text = if (hudState.isMuted) "Muted" else "Vol ${hudState.volumePercent}%",
                            accented = hudState.isMuted,
                        )
                        MatteBadge(
                            text = "${hudState.playbackSpeed}x",
                            accented = hudState.playbackSpeed != 1.0f,
                        )
                    }
                }

                // Bottom Playback Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BottomHudGradient)
                        .then(if (isPhoneDevice && !isCurrentlyLandscape && !isPhoneImmersiveFullscreen) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = if (isPhoneDevice) 18.dp else 28.dp, vertical = 18.dp)
                        .align(Alignment.BottomCenter),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val safeDuration = hudState.durationMs.coerceAtLeast(1L)
                    val playbackFraction = (hudState.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    val displayedFraction = if (isScrubbing) scrubFraction else playbackFraction
                    val displayedPositionMs = if (isScrubbing) (scrubFraction * safeDuration).toLong() else hudState.positionMs

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = formatDurationMs(displayedPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                        )
                        Slider(
                            value = displayedFraction,
                            onValueChange = { fraction ->
                                registerInteraction()
                                isScrubbing = true
                                scrubFraction = fraction.coerceIn(0f, 1f)
                            },
                            onValueChangeFinished = {
                                if (isScrubbing) {
                                    controller.seekTo((scrubFraction * safeDuration).toLong())
                                    isScrubbing = false
                                }
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = IceBlue,
                                activeTrackColor = IceBlue,
                                inactiveTrackColor = ProgressTrack,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_seek_slider"),
                        )
                        Text(
                            text = formatDurationMs(hudState.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Primary Transport + Volume Controls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            session.previousEpisode?.let { prev ->
                                PlayerIconControl(
                                    icon = Icons.Filled.SkipPrevious,
                                    contentDescription = stringResource(R.string.action_prev_episode),
                                    onClick = { onPlayEpisode(prev) },
                                    modifier = Modifier.testTag("player_prev_episode_button"),
                                )
                            }
                            PlayerIconControl(
                                icon = Icons.Filled.FastRewind,
                                contentDescription = "Rewind 10 seconds",
                                onClick = {
                                    registerInteraction()
                                    controller.seekBy(-10_000L)
                                },
                                modifier = Modifier.testTag("player_rewind_button"),
                            )
                            PlayerIconControl(
                                icon = if (hudState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (hudState.isPlaying) "Pause" else "Play",
                                isPrimary = true,
                                onClick = {
                                    registerInteraction()
                                    controller.togglePlayPause()
                                },
                                modifier = Modifier
                                    .focusRequester(playPauseFocus)
                                    .testTag("player_play_pause_button"),
                            )
                            PlayerIconControl(
                                icon = Icons.Filled.FastForward,
                                contentDescription = "Forward 10 seconds",
                                onClick = {
                                    registerInteraction()
                                    controller.seekBy(10_000L)
                                },
                                modifier = Modifier.testTag("player_fast_forward_button"),
                            )
                            session.nextEpisode?.let { next ->
                                PlayerIconControl(
                                    icon = Icons.Filled.SkipNext,
                                    contentDescription = stringResource(R.string.action_next_episode),
                                    onClick = { onPlayEpisode(next) },
                                    modifier = Modifier.testTag("player_next_episode_button"),
                                )
                            }
                            PlayerIconControl(
                                icon = if (hudState.isMuted) {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                },
                                contentDescription = if (hudState.isMuted) "Unmute" else "Mute",
                                onClick = {
                                    registerInteraction()
                                    controller.toggleMute()
                                },
                                modifier = Modifier.testTag("player_mute_button"),
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Secondary Track, Aspect Ratio, Speed & Source Controls (scrollable on compact phones)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            if (isPhoneDevice) {
                                PlayerTextControl(
                                    icon = if (isPhoneImmersiveFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    label = if (isPhoneImmersiveFullscreen) "Exit Full" else "Fullscreen",
                                    onClick = {
                                        registerInteraction()
                                        isPhoneImmersiveFullscreen = !isPhoneImmersiveFullscreen
                                    },
                                    modifier = Modifier.testTag("player_fullscreen_toggle"),
                                )
                            }
                            PlayerTextControl(
                                icon = Icons.Filled.AspectRatio,
                                label = hudState.resizeMode.label,
                                onClick = {
                                    registerInteraction()
                                    controller.cycleResizeMode()
                                },
                                modifier = Modifier.testTag("player_aspect_button"),
                            )
                            if (session.sources.size > 1) {
                                PlayerTextControl(
                                    icon = Icons.Filled.Tune,
                                    label = "Source",
                                    onClick = { activeMenu = PlayerMenuType.SOURCE },
                                )
                            }
                            if (hudState.qualityOptions.size > 1) {
                                PlayerTextControl(
                                    icon = Icons.Filled.HighQuality,
                                    label = "Quality",
                                    onClick = { activeMenu = PlayerMenuType.QUALITY },
                                )
                            }
                            if (hudState.audioOptions.isNotEmpty()) {
                                PlayerTextControl(
                                    icon = Icons.Filled.Audiotrack,
                                    label = "Audio",
                                    onClick = { activeMenu = PlayerMenuType.AUDIO },
                                )
                            }
                            if (hudState.subtitleOptions.size > 1) {
                                PlayerTextControl(
                                    icon = Icons.Filled.ClosedCaption,
                                    label = "CC",
                                    onClick = { activeMenu = PlayerMenuType.SUBTITLES },
                                )
                            }
                            PlayerTextControl(
                                icon = Icons.Filled.Speed,
                                label = "${hudState.playbackSpeed}x",
                                onClick = { activeMenu = PlayerMenuType.SPEED },
                            )
                            PlayerTextControl(
                                icon = Icons.Filled.BugReport,
                                label = "Stats",
                                onClick = { activeMenu = PlayerMenuType.DIAGNOSTICS },
                                modifier = Modifier.testTag("player_diagnostics_button"),
                            )
                        }
                    }
                }
            }
        }

        // Automatic & Pre-End Next Episode Overlay (PHOENIXA-adapted)
        val countdown = upNextSeconds
        val nextEp = session.nextEpisode
        val activeUpNextEp = nextEp?.takeIf { countdown != null || preEndNextEpisode != null }
        if (activeUpNextEp != null) {
            val remainingPreSec = ((hudState.durationMs - hudState.positionMs) / 1000L).toInt().coerceAtLeast(1)
            FrostedPanel(
                elevation = FrostedElevation.Elevated,
                shape = RoundedCornerShape(14.dp),
                isFocused = true,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(28.dp)
                    .widthIn(max = 360.dp)
                    .testTag("player_up_next_overlay"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (countdown != null) "UP NEXT IN ${countdown}s" else "NEXT EPISODE IN ${remainingPreSec}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = IceBlue,
                    )
                    Text(
                        text = "${activeUpNextEp.episodeCode} • ${activeUpNextEp.title}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FrostedActionButton(
                            text = "Play Now",
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            onClick = {
                                upNextSeconds = null
                                upNextDismissed = true
                                onPlayEpisode(activeUpNextEp)
                            },
                        )
                        FrostedActionButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = {
                                upNextSeconds = null
                                upNextDismissed = true
                            },
                        )
                    }
                }
            }
        }

        // Track / Speed / Source / Diagnostics Modal Sheet
        if (activeMenu != PlayerMenuType.NONE) {
            PlayerSelectionOverlay(
                menuType = activeMenu,
                hudState = hudState,
                diagnostics = diagnosticsSnapshot,
                sources = session.sources,
                isTelevision = !isPhoneDevice,
                onSelectQuality = {
                    controller.selectVideoQuality(it)
                    activeMenu = PlayerMenuType.NONE
                },
                onSelectAudio = {
                    controller.selectAudioTrack(it)
                    activeMenu = PlayerMenuType.NONE
                },
                onSelectSubtitle = {
                    controller.selectSubtitleTrack(it)
                    activeMenu = PlayerMenuType.NONE
                },
                onSelectSpeed = {
                    controller.setPlaybackSpeed(it)
                    activeMenu = PlayerMenuType.NONE
                },
                onSelectSource = { index ->
                    controller.loadSource(index)
                    activeMenu = PlayerMenuType.NONE
                },
                onCopyDiagnostics = {
                    PlaybackDiagnosticsExporter.copyToClipboard(context, diagnosticsSnapshot, isTelevision = !isPhoneDevice)
                },
                onExportDiagnostics = {
                    PlaybackDiagnosticsExporter.shareReport(context, diagnosticsSnapshot, isTelevision = !isPhoneDevice)
                },
                onDismiss = { activeMenu = PlayerMenuType.NONE },
            )
        }
    }
}

@Composable
private fun PlayerIconControl(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        isPrimary -> TextPrimary
        isFocused -> ElevatedSurface
        else -> DarkGraphite.copy(alpha = 0.9f)
    }
    val tint = if (isPrimary) MidnightBlack else if (isFocused) IceBlue else TextPrimary
    val border = if (isFocused) BorderStroke(2.dp, IceBlue) else BorderStroke(1.dp, SubtleDivider)

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .background(bg)
            .border(border, shape)
            .focusable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun PlayerTextControl(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .clip(shape)
            .background(if (isFocused) ElevatedSurface else DarkGraphite.copy(alpha = 0.9f))
            .border(if (isFocused) 2.dp else 1.dp, if (isFocused) IceBlue else SubtleDivider, shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isFocused) IceBlue else TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isFocused) TextPrimary else TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerSelectionOverlay(
    menuType: PlayerMenuType,
    hudState: com.example.player.PlayerHudState,
    diagnostics: PlaybackDiagnosticsSnapshot,
    sources: List<com.example.domain.model.StreamSource>,
    isTelevision: Boolean,
    onSelectQuality: (TrackOption) -> Unit,
    onSelectAudio: (TrackOption) -> Unit,
    onSelectSubtitle: (TrackOption) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSource: (Int) -> Unit,
    onCopyDiagnostics: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember(menuType) { FocusRequester() }
    LaunchedEffect(menuType) {
        runCatching { firstFocus.requestFocus() }
    }

    val title = when (menuType) {
        PlayerMenuType.QUALITY -> "Video Quality"
        PlayerMenuType.AUDIO -> "Audio Tracks"
        PlayerMenuType.SUBTITLES -> "Subtitles"
        PlayerMenuType.SPEED -> "Playback Speed"
        PlayerMenuType.SOURCE -> "Authorized Sources"
        PlayerMenuType.DIAGNOSTICS -> "Playback Diagnostics"
        PlayerMenuType.NONE -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBlack.copy(alpha = 0.72f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.CenterEnd,
    ) {
        FrostedPanel(
            elevation = FrostedElevation.Elevated,
            shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
            contentPadding = PaddingValues(22.dp),
            modifier = Modifier
                .widthIn(min = 290.dp, max = if (menuType == PlayerMenuType.DIAGNOSTICS) 460.dp else 380.dp)
                .padding(vertical = 24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                if (menuType == PlayerMenuType.AUDIO || menuType == PlayerMenuType.SUBTITLES || menuType == PlayerMenuType.SPEED) {
                    Text(
                        text = if (menuType == PlayerMenuType.AUDIO) {
                            "Telugu (tel) is prioritized when available • Choice saved for this title/series"
                        } else {
                            "Preference remembered for this title/series"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = IceBlue,
                    )
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (menuType) {
                        PlayerMenuType.QUALITY -> items(hudState.qualityOptions) { option ->
                            SelectionRow(
                                label = option.label,
                                selected = option.isSelected,
                                onClick = { onSelectQuality(option) },
                                modifier = if (option == hudState.qualityOptions.firstOrNull()) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }

                        PlayerMenuType.AUDIO -> items(hudState.audioOptions) { option ->
                            SelectionRow(
                                label = option.label,
                                selected = option.isSelected,
                                onClick = { onSelectAudio(option) },
                                modifier = if (option == hudState.audioOptions.firstOrNull()) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }

                        PlayerMenuType.SUBTITLES -> items(hudState.subtitleOptions) { option ->
                            SelectionRow(
                                label = option.label,
                                selected = option.isSelected,
                                onClick = { onSelectSubtitle(option) },
                                modifier = if (option == hudState.subtitleOptions.firstOrNull()) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }

                        PlayerMenuType.SPEED -> items(PlaybackSpeeds) { speed ->
                            SelectionRow(
                                label = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
                                selected = hudState.playbackSpeed == speed,
                                onClick = { onSelectSpeed(speed) },
                                modifier = if (speed == PlaybackSpeeds.first()) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                            )
                        }

                        PlayerMenuType.SOURCE -> items(sources.indices.toList()) { idx ->
                            val src = sources[idx]
                            val failed = idx in hudState.failedSourceIndices
                            SelectionRow(
                                label = "${src.providerName} • ${src.qualityLabel} (${src.format.label})",
                                selected = idx == hudState.activeSourceIndex,
                                statusTag = when {
                                    idx == hudState.activeSourceIndex && !failed -> "ACTIVE"
                                    failed -> "FAILED"
                                    else -> null
                                },
                                isErrorTag = failed,
                                onClick = { onSelectSource(idx) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            )
                        }

                        PlayerMenuType.DIAGNOSTICS -> {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DiagnosticLine("Provider", "${diagnostics.providerName} (${diagnostics.selectedFormat})")
                                    DiagnosticLine("Source", diagnostics.selectedSourceLabel)
                                    DiagnosticLine("URL (Redacted)", diagnostics.redactedUrl)
                                    DiagnosticLine("HTTP / MIME", "${diagnostics.httpStatusCode ?: "—"}  •  ${diagnostics.responseContentType ?: "—"}")
                                    DiagnosticLine("Surface", diagnostics.surfaceType)
                                    DiagnosticLine("ExoPlayer State", diagnostics.exoPlayerState)
                                    DiagnosticLine(
                                        "Resolution",
                                        if (diagnostics.videoWidth > 0) {
                                            "${diagnostics.videoWidth}x${diagnostics.videoHeight} (${diagnostics.aspectRatioLabel})"
                                        } else {
                                            "Not rendered yet"
                                        },
                                    )
                                    DiagnosticLine("Video Decoder", diagnostics.videoDecoderName ?: "Not initialized")
                                    DiagnosticLine("Audio Decoder", diagnostics.audioDecoderName ?: "Not initialized")
                                    DiagnosticLine("First Frame", diagnostics.firstFrameRenderMs?.let { "${it} ms" } ?: "Pending")
                                    DiagnosticLine("Buffering", "${diagnostics.bufferingEventCount} events (${diagnostics.totalBufferingMs} ms)")
                                    DiagnosticLine("Dropped Frames", diagnostics.droppedVideoFrames.toString())
                                    DiagnosticLine("Audio Tracks", diagnostics.audioTracksSummary)
                                    DiagnosticLine("Subtitles", diagnostics.subtitleTracksSummary)
                                    if (!diagnostics.errorMessage.isNullOrBlank()) {
                                        DiagnosticLine(
                                            "Error",
                                            "${diagnostics.errorCodeName ?: "ERROR"}: ${diagnostics.errorMessage}",
                                            isError = true,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FrostedActionButton(
                                            text = "Copy Log",
                                            icon = Icons.Filled.ContentCopy,
                                            isPrimary = true,
                                            onClick = onCopyDiagnostics,
                                            modifier = Modifier
                                                .weight(1f)
                                                .focusRequester(firstFocus)
                                                .testTag("player_diag_copy_button"),
                                        )
                                        if (!isTelevision) {
                                            FrostedActionButton(
                                                text = "Export",
                                                icon = Icons.Filled.Share,
                                                onClick = onExportDiagnostics,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("player_diag_export_button"),
                                            )
                                        }
                                    }
                                }
                            }
                            if (diagnostics.recentEvents.isNotEmpty()) {
                                item {
                                    Text(
                                        text = "Recent Events",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = IceBlue,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(diagnostics.recentEvents.takeLast(8).reversed()) { evt ->
                                    Text(
                                        text = evt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                    )
                                }
                            }
                        }

                        PlayerMenuType.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLine(
    label: String,
    value: String,
    isError: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) StatusError else IceBlue,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) StatusError else TextPrimary,
        )
    }
}

@Composable
private fun SelectionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusTag: String? = if (selected) "ACTIVE" else null,
    isErrorTag: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isFocused) ElevatedSurface else if (selected) DarkGraphite else Color.Transparent)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) IceBlue else if (selected) SoftBlue else SubtleDivider,
                shape = shape,
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected || isFocused) TextPrimary else TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (statusTag != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = statusTag,
                style = MaterialTheme.typography.labelSmall,
                color = if (isErrorTag) StatusError else SilverBlue,
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
