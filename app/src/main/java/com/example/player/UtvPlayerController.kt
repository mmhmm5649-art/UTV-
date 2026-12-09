package com.example.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.domain.model.AudioLanguage
import com.example.domain.model.PlaybackSession
import com.example.domain.model.StreamSource
import com.example.ui.state.QualityTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SSLHandshakeException

@Immutable
enum class VideoResizeMode(val label: String, val playerViewMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

@Immutable
data class TrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1,
    val isSelected: Boolean = false,
    val languageCode: String? = null,
)

@Immutable
data class PlayerHudState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val resizeMode: VideoResizeMode = VideoResizeMode.FIT,
    val isMuted: Boolean = false,
    val volumePercent: Int = 100,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hasRenderedFirstFrame: Boolean = false,
    val activeSourceIndex: Int = 0,
    val activeSource: StreamSource? = null,
    val failedSourceIndices: Set<Int> = emptySet(),
    val failoverNotice: String? = null,
    val qualityOptions: List<TrackOption> = emptyList(),
    val audioOptions: List<TrackOption> = emptyList(),
    val subtitleOptions: List<TrackOption> = emptyList(),
    val errorMessage: String? = null,
    val hasEnded: Boolean = false,
)

/**
 * Custom load error policy:
 * - Retries transient network hiccups, timeouts, and 5xx responses up to 2 times.
 * - Fails fast (no wasted retries) on permanent 400/401/403/404/410/451 HTTP errors, DNS failures,
 *   TLS handshake errors, and cleartext blocks so failover switches immediately to the next source.
 */
@OptIn(UnstableApi::class)
private class UtvLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy(2) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val cause = loadErrorInfo.exception
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            when (cause.responseCode) {
                400, 401, 403, 404, 410, 451 -> return C.TIME_UNSET
            }
        }
        if (cause is HttpDataSource.CleartextNotPermittedException) {
            return C.TIME_UNSET
        }
        val rootCause = cause.cause ?: cause
        if (rootCause is UnknownHostException || rootCause is SSLHandshakeException) {
            return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = 2
}

/**
 * Production AndroidX Media3 ExoPlayer controller engineered for Android TV and Android phones:
 * - HLS (.m3u8), DASH (.mpd), MP4, MKV, WebM, MPEG-TS, and container auto-sniffing
 * - Hardware decoder capability awareness + automatic software/fallback decoder recovery
 * - Tuned adaptive LoadControl with 20s RAM back-buffer for instant rewind
 * - Deterministic source failover without endless retry loops
 * - Clean per-source HTTP header isolation (no cross-provider Authorization leaks)
 * - Real-time Media3 AnalyticsListener diagnostics with secret redaction
 * - Full lifecycle pause/resume and idempotent resource release (zero leaks or crashes)
 */
@OptIn(UnstableApi::class)
class UtvPlayerController(
    context: Context,
    val session: PlaybackSession,
    private val preferredSubtitlesOn: Boolean,
    private val preferredAudio: AudioLanguage = AudioLanguage.ENGLISH,
    private val preferredQuality: QualityTarget = QualityTarget.AUTO,
    private val surfaceTypeLabel: String = "PlayerView",
    private val onAudioPreferenceChanged: (String?) -> Unit = {},
    private val onSubtitlePreferenceChanged: (String?, Boolean) -> Unit = { _, _ -> },
    private val onSpeedPreferenceChanged: (Float) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val codecProfile = HardwareCodecCapabilities.detect()
    private val failoverTracker = PlaybackFailoverTracker(session.sources.size)
    private val effectiveSubtitlesOn: Boolean = session.rememberedSubtitlesEnabled ?: preferredSubtitlesOn

    private val priorityAudioTags = PlaybackLanguageManager.buildPriorityTags(
        rememberedCode = session.rememberedAudioCode,
        preferredLanguage = preferredAudio,
        secondaryFallback = AudioLanguage.ENGLISH,
    )
    private val prioritySubtitleTags = PlaybackLanguageManager.buildPriorityTags(
        rememberedCode = session.rememberedSubtitleCode,
        preferredLanguage = preferredAudio,
        secondaryFallback = AudioLanguage.ENGLISH,
    )

    @Volatile
    private var hasUserOverriddenAudio = false
    @Volatile
    private var hasUserOverriddenSubtitles = false

    private val trackSelector = DefaultTrackSelector(appContext).apply {
        val params = buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !effectiveSubtitlesOn)
            .setExceedRendererCapabilitiesIfNecessary(false)
            .setExceedVideoConstraintsIfNecessary(true)
            .setForceHighestSupportedBitrate(false)

        if (priorityAudioTags.isNotEmpty()) {
            params.setPreferredAudioLanguages(*priorityAudioTags.toTypedArray())
        }
        if (effectiveSubtitlesOn && prioritySubtitleTags.isNotEmpty()) {
            params.setPreferredTextLanguages(*prioritySubtitleTags.toTypedArray())
        }

        // Apply device hardware ceiling + user quality preference to prevent stutter/frame drops
        val (targetMaxW, targetMaxH, targetMaxBitrate) = when (preferredQuality) {
            QualityTarget.AUTO -> Triple(codecProfile.maxVideoWidth, codecProfile.maxVideoHeight, Int.MAX_VALUE)
            QualityTarget.HD_1080 -> Triple(
                minOf(1920, codecProfile.maxVideoWidth),
                minOf(1080, codecProfile.maxVideoHeight),
                20_000_000,
            )
            QualityTarget.HD_720 -> Triple(
                minOf(1280, codecProfile.maxVideoWidth),
                minOf(720, codecProfile.maxVideoHeight),
                8_000_000,
            )
            QualityTarget.DATA_SAVER -> Triple(
                minOf(854, codecProfile.maxVideoWidth),
                minOf(480, codecProfile.maxVideoHeight),
                2_500_000,
            )
        }
        params.setMaxVideoSize(targetMaxW, targetMaxH)
        if (targetMaxBitrate != Int.MAX_VALUE) {
            params.setMaxVideoBitrate(targetMaxBitrate)
        }
        setParameters(params)
    }

    private val renderersFactory = DefaultRenderersFactory(appContext)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        .setEnableDecoderFallback(true)

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ 15_000,
            /* maxBufferMs = */ 50_000,
            /* bufferForPlaybackMs = */ 1_500,
            /* bufferForPlaybackAfterRebufferMs = */ 3_000,
        )
        .setBackBuffer(
            /* backBufferDurationMs = */ 20_000,
            /* retainBackBufferFromKeyframe = */ true,
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    private val extractorsFactory = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)

    private val loadErrorHandlingPolicy = UtvLoadErrorHandlingPolicy()

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setTrackSelector(trackSelector)
        .setLoadControl(loadControl)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekParameters(SeekParameters.CLOSEST_SYNC)
        .build()

    private val mediaSession: MediaSession = MediaSession.Builder(appContext, exoPlayer)
        .setId("utv_player_${session.contentKey}_${System.nanoTime()}")
        .build()

    private val _hudState = MutableStateFlow(
        PlayerHudState(
            activeSourceIndex = 0,
            activeSource = session.sources.firstOrNull(),
            playbackSpeed = session.rememberedPlaybackSpeed ?: 1.0f,
            volumePercent = readSystemVolumePercent(),
        ),
    )
    val hudState: StateFlow<PlayerHudState> = _hudState.asStateFlow()

    private val _diagnostics = MutableStateFlow(
        PlaybackDiagnosticsSnapshot(
            contentTitle = session.displayTitle,
            providerName = session.mediaItem.providerName,
            providerId = session.mediaItem.providerId,
            surfaceType = surfaceTypeLabel,
        ),
    )
    val diagnostics: StateFlow<PlaybackDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    @Volatile
    private var isReleased = false
    private var wasPlayingBeforeHostPause = false
    private var lastKnownValidPositionMs = session.initialPositionMs.coerceAtLeast(0L)
    private var audioOnlyTicks = 0
    private var hasDetectedUnsupportedVideo = false
    private var sourceLoadStartedAtMs = 0L
    private var bufferingStartedAtMs: Long? = null

    private fun updateDiagnostics(transform: (PlaybackDiagnosticsSnapshot) -> PlaybackDiagnosticsSnapshot) {
        val updated = transform(_diagnostics.value)
        _diagnostics.value = updated
        PlaybackDiagnosticsStore.update(updated)
    }

    private fun appendDiagEvent(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val safeMsg = PlaybackLogRedactor.redactFreeText(message)
        Log.d(TAG, safeMsg)
        updateDiagnostics { cur ->
            val nextEvents = (cur.recentEvents + "[$ts] $safeMsg").takeLast(30)
            cur.copy(recentEvents = nextEvents)
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            if (isReleased) return
            updateDiagnostics { it.copy(videoDecoderName = decoderName) }
            appendDiagEvent("Video decoder initialized: $decoderName (${initializationDurationMs}ms)")
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            if (isReleased) return
            updateDiagnostics { it.copy(audioDecoderName = decoderName) }
            appendDiagEvent("Audio decoder initialized: $decoderName")
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long,
        ) {
            if (isReleased || droppedFrames <= 0) return
            updateDiagnostics { it.copy(droppedVideoFrames = it.droppedVideoFrames + droppedFrames) }
        }

        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean,
        ) {
            if (isReleased || wasCanceled) return
            val httpCode = (error as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            if (httpCode != null) {
                updateDiagnostics { it.copy(httpStatusCode = httpCode) }
            }
            val safeUrl = PlaybackLogRedactor.redactUrl(loadEventInfo.uri.toString())
            appendDiagEvent("Load error (${httpCode ?: error.javaClass.simpleName}): $safeUrl")
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isReleased) return
            _hudState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isReleased) return
            val now = SystemClock.elapsedRealtime()
            val buffering = playbackState == Player.STATE_BUFFERING
            val ended = playbackState == Player.STATE_ENDED
            val stateName = when (playbackState) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                else -> "UNKNOWN($playbackState)"
            }
            if (buffering) {
                if (bufferingStartedAtMs == null) {
                    bufferingStartedAtMs = now
                    updateDiagnostics {
                        it.copy(
                            exoPlayerState = stateName,
                            bufferingEventCount = it.bufferingEventCount + 1,
                        )
                    }
                } else {
                    updateDiagnostics { it.copy(exoPlayerState = stateName) }
                }
            } else {
                val extraBufMs = bufferingStartedAtMs?.let { (now - it).coerceAtLeast(0L) } ?: 0L
                bufferingStartedAtMs = null
                updateDiagnostics {
                    it.copy(
                        exoPlayerState = stateName,
                        totalBufferingMs = it.totalBufferingMs + extraBufMs,
                    )
                }
            }
            if (playbackState == Player.STATE_READY) {
                failoverTracker.markActiveHealthy()
            }
            appendDiagEvent("State -> $stateName")
            _hudState.update {
                it.copy(
                    isBuffering = buffering,
                    hasEnded = ended,
                    durationMs = exoPlayer.duration.coerceAtLeast(0L),
                    failedSourceIndices = failoverTracker.failedIndices,
                )
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (isReleased) return
            if (videoSize.width > 0 && videoSize.height > 0) {
                audioOnlyTicks = 0
                hasDetectedUnsupportedVideo = false
                val aspectLabel = PlaybackDiagnosticsSnapshot.formatAspectRatio(videoSize.width, videoSize.height)
                updateDiagnostics {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height,
                        aspectRatioLabel = aspectLabel,
                    )
                }
                _hudState.update {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height,
                    )
                }
            }
        }

        override fun onRenderedFirstFrame() {
            if (isReleased) return
            audioOnlyTicks = 0
            hasDetectedUnsupportedVideo = false
            failoverTracker.markActiveHealthy()
            val renderMs = if (sourceLoadStartedAtMs > 0L) {
                (SystemClock.elapsedRealtime() - sourceLoadStartedAtMs).coerceAtLeast(0L)
            } else {
                null
            }
            updateDiagnostics {
                it.copy(
                    firstFrameRenderMs = it.firstFrameRenderMs ?: renderMs,
                    errorCodeName = null,
                    errorMessage = null,
                )
            }
            appendDiagEvent("First video frame rendered${renderMs?.let { " in ${it}ms" } ?: ""}")
            _hudState.update {
                it.copy(
                    hasRenderedFirstFrame = true,
                    failoverNotice = null,
                    failedSourceIndices = failoverTracker.failedIndices,
                )
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isReleased) return
            applyRememberedOrPreferredTrackFallback(tracks)
            refreshTrackOptions(tracks)
            checkUnsupportedVideoTrack(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isReleased) return
            val errorCodeName = PlaybackException.getErrorCodeName(error.errorCode)
            val readable = formatReadableError(error)
            val httpCode = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            updateDiagnostics {
                it.copy(
                    httpStatusCode = httpCode ?: it.httpStatusCode,
                    errorCodeName = errorCodeName,
                    errorMessage = readable,
                )
            }
            appendDiagEvent("Player error [$errorCodeName]: $readable")
            handleSourceFailure(readable)
        }
    }

    init {
        exoPlayer.addListener(listener)
        exoPlayer.addAnalyticsListener(analyticsListener)
        session.rememberedPlaybackSpeed?.takeIf { it in 0.5f..2.0f && it != 1.0f }?.let { savedSpeed ->
            exoPlayer.playbackParameters = PlaybackParameters(savedSpeed)
        }
        exoPlayer.playWhenReady = true
        if (session.sources.isNotEmpty()) {
            loadSourceInternal(
                index = 0,
                seekPositionMs = session.initialPositionMs.coerceAtLeast(0L),
                failoverNotice = null,
            )
        } else {
            val noSrcMsg = "No verified playable stream URLs were returned for this title."
            updateDiagnostics {
                it.copy(
                    exoPlayerState = "IDLE",
                    errorCodeName = "NO_PLAYABLE_SOURCES",
                    errorMessage = noSrcMsg,
                )
            }
            appendDiagEvent(noSrcMsg)
            _hudState.update {
                it.copy(
                    isBuffering = false,
                    errorMessage = noSrcMsg,
                )
            }
        }
    }

    /**
     * Called once PlayerView attaches to exoPlayer so playback never remains stuck in IDLE.
     */
    fun onSurfaceAttached(surfaceLabel: String = surfaceTypeLabel) {
        if (isReleased) return
        updateDiagnostics { it.copy(surfaceType = surfaceLabel) }
        if (exoPlayer.playbackState == Player.STATE_IDLE && session.sources.isNotEmpty() && _hudState.value.errorMessage == null) {
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    /**
     * Explicit user-initiated source selection (clears any previous failure mark on the chosen source).
     */
    fun loadSource(index: Int, seekPositionMs: Long = currentSafePositionMs()) {
        if (isReleased) return
        if (!failoverTracker.selectManually(index)) return
        loadSourceInternal(index = index, seekPositionMs = seekPositionMs, failoverNotice = null)
    }

    private fun loadSourceInternal(
        index: Int,
        seekPositionMs: Long,
        failoverNotice: String?,
    ) {
        if (isReleased) return
        val source = session.sources.getOrNull(index) ?: return
        audioOnlyTicks = 0
        hasDetectedUnsupportedVideo = false
        sourceLoadStartedAtMs = SystemClock.elapsedRealtime()
        bufferingStartedAtMs = null

        val redactedUrl = PlaybackLogRedactor.redactUrl(source.url)
        updateDiagnostics { cur ->
            cur.copy(
                contentTitle = session.displayTitle,
                providerName = source.providerName,
                providerId = session.mediaItem.providerId,
                selectedSourceLabel = "${source.providerName} • ${source.qualityLabel}",
                selectedFormat = source.format.label,
                redactedUrl = redactedUrl,
                httpStatusCode = source.httpStatusCode,
                responseContentType = source.responseContentType,
                exoPlayerState = "BUFFERING",
                errorCodeName = null,
                errorMessage = null,
                videoDecoderName = null,
                audioDecoderName = null,
                videoWidth = 0,
                videoHeight = 0,
                aspectRatioLabel = "—",
                firstFrameRenderMs = null,
            )
        }
        appendDiagEvent("Loading source #${index + 1}/${session.sources.size}: ${source.providerName} [${source.format.label}] -> $redactedUrl")

        _hudState.update {
            it.copy(
                activeSourceIndex = index,
                activeSource = source,
                isBuffering = true,
                errorMessage = null,
                failoverNotice = failoverNotice,
                failedSourceIndices = failoverTracker.failedIndices,
                hasEnded = false,
                hasRenderedFirstFrame = false,
                videoWidth = 0,
                videoHeight = 0,
            )
        }

        // Build an isolated per-source HTTP data source factory so auth headers never leak across providers
        // and cross-protocol HTTPS -> HTTP downgrades are strictly blocked.
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("UTV-Android/1.0 (ExoPlayer; Media3)")
            .setAllowCrossProtocolRedirects(false)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(18_000)

        val requestHeaders = buildMap {
            put("Accept", "*/*")
            putAll(source.httpHeaders)
        }
        httpFactory.setDefaultRequestProperties(requestHeaders)

        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)

        val preferredSubIdx = source.subtitles.indexOfFirst { sub ->
            prioritySubtitleTags.any { tag -> PlaybackLanguageManager.matchesLanguage(sub.languageCode, sub.label, tag) }
        }.takeIf { it >= 0 } ?: 0

        val subtitleConfigs = source.subtitles.mapIndexed { subIdx, sub ->
            val builder = Media3Item.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(sub.mimeType)
                .setLanguage(sub.languageCode)
                .setLabel(sub.label)
            if (effectiveSubtitlesOn && subIdx == preferredSubIdx) {
                builder.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            }
            builder.build()
        }

        val mediaItemBuilder = Media3Item.Builder()
            .setUri(Uri.parse(source.url))
            .setSubtitleConfigurations(subtitleConfigs)

        // Only attach explicit MIME type when known; null lets Media3 extractors sniff container bytes accurately
        source.format.mimeType?.let { mime ->
            mediaItemBuilder.setMimeType(mime)
        }

        val mediaSource = mediaSourceFactory.createMediaSource(mediaItemBuilder.build())
        val safeSeek = seekPositionMs.coerceAtLeast(0L)
        if (safeSeek > 0L) {
            exoPlayer.setMediaSource(mediaSource, safeSeek)
        } else {
            exoPlayer.setMediaSource(mediaSource, true)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun handleSourceFailure(reason: String) {
        if (isReleased) return
        val failedIdx = failoverTracker.activeIndex
        val resumePos = currentSafePositionMs()
        val nextIdx = failoverTracker.recordFailureAndSelectNext(failedIdx, reason)
        if (nextIdx != null) {
            val nextSource = session.sources.getOrNull(nextIdx)
            val notice = nextSource?.let { "Switched to ${it.providerName} (${it.qualityLabel})" }
            loadSourceInternal(
                index = nextIdx,
                seekPositionMs = resumePos,
                failoverNotice = notice,
            )
        } else {
            _hudState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    failoverNotice = null,
                    failedSourceIndices = failoverTracker.failedIndices,
                    errorMessage = reason,
                )
            }
        }
    }

    /**
     * Detects when a container has video tracks that the device cannot decode (black screen + audio-only)
     * and triggers immediate failover if an alternative compatible stream (e.g., HLS transcode / MP4) exists.
     */
    private fun checkUnsupportedVideoTrack(tracks: Tracks) {
        val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        if (videoGroups.isEmpty()) return
        val anySupportedVideo = videoGroups.any { group ->
            (0 until group.length).any { idx -> group.isTrackSupported(idx) }
        }
        if (!anySupportedVideo && !hasDetectedUnsupportedVideo) {
            hasDetectedUnsupportedVideo = true
            if (failoverTracker.hasUntriedAlternatives()) {
                handleSourceFailure("Video codec not supported by this device's hardware decoder.")
            } else {
                _hudState.update {
                    it.copy(
                        failoverNotice = "Unsupported video codec detected — audio-only playback.",
                    )
                }
            }
        }
    }

    fun retryCurrentSource() {
        if (isReleased) return
        val targetIndex = failoverTracker.activeIndex.takeIf { it in session.sources.indices } ?: 0
        failoverTracker.selectManually(targetIndex)
        loadSourceInternal(
            index = targetIndex,
            seekPositionMs = currentSafePositionMs(),
            failoverNotice = null,
        )
    }

    fun togglePlayPause() {
        if (isReleased) return
        if (exoPlayer.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        if (isReleased) return
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.play()
    }

    fun pause() {
        if (isReleased) return
        exoPlayer.pause()
    }

    fun seekBy(deltaMs: Long) {
        if (isReleased) return
        val duration = exoPlayer.duration.coerceAtLeast(0L)
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, if (duration > 0L) duration else Long.MAX_VALUE)
        lastKnownValidPositionMs = target
        exoPlayer.seekTo(target)
        pollProgress()
    }

    fun seekTo(positionMs: Long) {
        if (isReleased) return
        val duration = exoPlayer.duration.coerceAtLeast(0L)
        val target = positionMs.coerceIn(0L, if (duration > 0L) duration else Long.MAX_VALUE)
        lastKnownValidPositionMs = target
        exoPlayer.seekTo(target)
        pollProgress()
    }

    fun setPlaybackSpeed(speed: Float) {
        if (isReleased) return
        exoPlayer.playbackParameters = PlaybackParameters(speed)
        _hudState.update { it.copy(playbackSpeed = speed) }
        onSpeedPreferenceChanged(speed)
    }

    fun cycleResizeMode() {
        val modes = VideoResizeMode.entries
        val next = modes[(_hudState.value.resizeMode.ordinal + 1) % modes.size]
        _hudState.update { it.copy(resizeMode = next) }
    }

    fun setResizeMode(mode: VideoResizeMode) {
        _hudState.update { it.copy(resizeMode = mode) }
    }

    fun toggleMute() {
        if (isReleased) return
        val nextMuted = !_hudState.value.isMuted
        exoPlayer.volume = if (nextMuted) 0f else 1f
        _hudState.update { it.copy(isMuted = nextMuted) }
    }

    fun adjustVolume(direction: Int) {
        val am = audioManager ?: return
        runCatching {
            val flag = if (direction == 0) 0 else AudioManager.ADJUST_RAISE.takeIf { direction > 0 } ?: AudioManager.ADJUST_LOWER
            if (flag != 0) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, flag, AudioManager.FLAG_SHOW_UI)
            }
            if (direction > 0 && _hudState.value.isMuted) {
                exoPlayer.volume = 1f
                _hudState.update { it.copy(isMuted = false) }
            }
            _hudState.update { it.copy(volumePercent = readSystemVolumePercent()) }
        }
    }

    fun onHostPause() {
        if (isReleased) return
        wasPlayingBeforeHostPause = exoPlayer.isPlaying || exoPlayer.playWhenReady
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    fun onHostResume() {
        if (isReleased) return
        _hudState.update { it.copy(volumePercent = readSystemVolumePercent()) }
        val state = exoPlayer.playbackState
        if (wasPlayingBeforeHostPause && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)) {
            exoPlayer.play()
        }
        wasPlayingBeforeHostPause = false
    }

    fun selectVideoQuality(option: TrackOption) {
        if (isReleased) return
        val paramsBuilder = trackSelector.buildUponParameters()
        if (option.id == "auto") {
            paramsBuilder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            paramsBuilder.setOverrideForType(
                TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)),
            )
        }
        trackSelector.setParameters(paramsBuilder)
        refreshTrackOptions(exoPlayer.currentTracks)
    }

    fun selectAudioTrack(option: TrackOption) {
        if (isReleased) return
        val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        hasUserOverriddenAudio = true
        val paramsBuilder = trackSelector.buildUponParameters()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        trackSelector.setParameters(paramsBuilder)
        refreshTrackOptions(exoPlayer.currentTracks)
        onAudioPreferenceChanged(PlaybackLanguageManager.normalizeToIso639_2(option.languageCode) ?: option.languageCode)
    }

    fun selectSubtitleTrack(option: TrackOption) {
        if (isReleased) return
        hasUserOverriddenSubtitles = true
        val paramsBuilder = trackSelector.buildUponParameters()
        if (option.id == "off") {
            paramsBuilder
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            trackSelector.setParameters(paramsBuilder)
            refreshTrackOptions(exoPlayer.currentTracks)
            onSubtitlePreferenceChanged(null, false)
        } else {
            val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            paramsBuilder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
            trackSelector.setParameters(paramsBuilder)
            refreshTrackOptions(exoPlayer.currentTracks)
            onSubtitlePreferenceChanged(
                PlaybackLanguageManager.normalizeToIso639_2(option.languageCode) ?: option.languageCode,
                true,
            )
        }
    }

    /**
     * Checks real container/manifest tracks against remembered per-series choices and
     * Telugu ("tel"/"te") priority. Selects an explicit TrackSelectionOverride only when a genuine
     * matching track exists (never fabricates tracks).
     */
    private fun applyRememberedOrPreferredTrackFallback(tracks: Tracks) {
        if (!hasUserOverriddenAudio && (session.rememberedAudioCode != null || preferredAudio != AudioLanguage.MULTI)) {
            val audioDescriptors = buildList {
                tracks.groups.forEachIndexed { groupIdx, group ->
                    if (group.type == C.TRACK_TYPE_AUDIO) {
                        for (trackIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(trackIdx)
                            add(
                                LanguageTrackDescriptor(
                                    groupIndex = groupIdx,
                                    trackIndex = trackIdx,
                                    language = fmt.language,
                                    label = fmt.label,
                                    isSupported = group.isTrackSupported(trackIdx),
                                ),
                            )
                        }
                    }
                }
            }
            val bestAudio = PlaybackLanguageManager.selectBestTrack(
                tracks = audioDescriptors,
                rememberedCode = session.rememberedAudioCode,
                preferredLanguage = preferredAudio,
                secondaryFallback = AudioLanguage.ENGLISH,
            )
            if (bestAudio != null) {
                val targetGroup = tracks.groups.getOrNull(bestAudio.groupIndex)
                if (targetGroup != null && !targetGroup.isTrackSelected(bestAudio.trackIndex)) {
                    val hasExplicitTag = priorityAudioTags.any {
                        PlaybackLanguageManager.matchesLanguage(bestAudio.language, bestAudio.label, it)
                    }
                    if (hasExplicitTag) {
                        trackSelector.setParameters(
                            trackSelector.buildUponParameters().setOverrideForType(
                                TrackSelectionOverride(targetGroup.mediaTrackGroup, listOf(bestAudio.trackIndex)),
                            ),
                        )
                    }
                }
            }
        }

        if (!hasUserOverriddenSubtitles && effectiveSubtitlesOn) {
            val textDescriptors = buildList {
                tracks.groups.forEachIndexed { groupIdx, group ->
                    if (group.type == C.TRACK_TYPE_TEXT) {
                        for (trackIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(trackIdx)
                            add(
                                LanguageTrackDescriptor(
                                    groupIndex = groupIdx,
                                    trackIndex = trackIdx,
                                    language = fmt.language,
                                    label = fmt.label,
                                    isSupported = group.isTrackSupported(trackIdx),
                                ),
                            )
                        }
                    }
                }
            }
            val bestSub = PlaybackLanguageManager.selectBestTrack(
                tracks = textDescriptors,
                rememberedCode = session.rememberedSubtitleCode,
                preferredLanguage = preferredAudio,
                secondaryFallback = AudioLanguage.ENGLISH,
            )
            if (bestSub != null) {
                val targetGroup = tracks.groups.getOrNull(bestSub.groupIndex)
                if (targetGroup != null && !targetGroup.isTrackSelected(bestSub.trackIndex)) {
                    val hasExplicitTag = prioritySubtitleTags.any {
                        PlaybackLanguageManager.matchesLanguage(bestSub.language, bestSub.label, it)
                    }
                    if (hasExplicitTag) {
                        trackSelector.setParameters(
                            trackSelector.buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(targetGroup.mediaTrackGroup, listOf(bestSub.trackIndex)),
                                ),
                        )
                    }
                }
            }
        }
    }

    fun currentSafePositionMs(): Long {
        if (isReleased) return lastKnownValidPositionMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (pos > 0L) lastKnownValidPositionMs = pos
        return lastKnownValidPositionMs
    }

    fun currentSafeDurationMs(): Long {
        if (isReleased) return _hudState.value.durationMs
        return exoPlayer.duration.coerceAtLeast(0L)
    }

    fun pollProgress() {
        if (isReleased) return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (pos > 0L) lastKnownValidPositionMs = pos
        val playing = exoPlayer.isPlaying
        val state = _hudState.value

        // Guard against silent black-screen / audio-only playback (playing for >5s with 0 rendered video frames)
        if (playing && !state.hasRenderedFirstFrame && exoPlayer.playbackState == Player.STATE_READY) {
            audioOnlyTicks++
            if (audioOnlyTicks == 5 && failoverTracker.hasUntriedAlternatives()) {
                handleSourceFailure("Video surface did not render frames on this source — switching to compatible fallback.")
                return
            }
        } else if (state.hasRenderedFirstFrame) {
            audioOnlyTicks = 0
        }

        _hudState.update {
            it.copy(
                positionMs = pos,
                durationMs = exoPlayer.duration.coerceAtLeast(0L),
                bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L),
                isPlaying = playing,
                volumePercent = readSystemVolumePercent(),
            )
        }
    }

    private fun readSystemVolumePercent(): Int {
        val am = audioManager ?: return 100
        return runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            ((cur * 100f) / max.toFloat()).toInt()
        }.getOrDefault(100)
    }

    private fun formatReadableError(error: PlaybackException): String {
        val cause = error.cause
        return when {
            cause is HttpDataSource.InvalidResponseCodeException -> when (cause.responseCode) {
                401, 403 -> "Stream authorization denied (HTTP ${cause.responseCode}). Verify provider or Jellyfin session permissions."
                404, 410 -> "Stream file is no longer available on the server (HTTP ${cause.responseCode})."
                429 -> "Provider rate-limited playback requests (HTTP 429). Please retry in a moment."
                in 500..599 -> "Media server encountered a temporary error (HTTP ${cause.responseCode})."
                else -> "Server rejected stream request (HTTP ${cause.responseCode})."
            }

            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Network timeout while loading stream. Check connectivity or switch source."

            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "Device video/audio decoder could not decode this stream format."

            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "Stream container or playlist format could not be parsed by Media3."

            else -> error.localizedMessage ?: "Unable to stream this source right now."
        }
    }

    private fun refreshTrackOptions(tracks: Tracks) {
        val hasVideoOverride = trackSelector.parameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        val qualities = mutableListOf(
            TrackOption(
                id = "auto",
                label = "Auto (Adaptive)",
                isSelected = !hasVideoOverride,
            ),
        )
        val audioTracks = mutableListOf<TrackOption>()
        val textDisabled = trackSelector.parameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val subtitles = mutableListOf(
            TrackOption(
                id = "off",
                label = "Off",
                isSelected = textDisabled,
            ),
        )

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val format = group.getTrackFormat(trackIdx)
                        if (format.height <= 0) continue
                        val fpsLabel = if (format.frameRate > 35f) " ${format.frameRate.toInt()}fps" else ""
                        val bitrateLabel = if (format.bitrate > 0) " • ${format.bitrate / 1000} kbps" else ""
                        qualities += TrackOption(
                            id = "v_${groupIdx}_$trackIdx",
                            label = "${format.height}p$fpsLabel$bitrateLabel",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = group.isTrackSelected(trackIdx) && hasVideoOverride,
                        )
                    }
                }

                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val format = group.getTrackFormat(trackIdx)
                        val rawBase = format.label
                            ?: format.language?.uppercase()
                            ?: "Audio ${audioTracks.size + 1}"
                        val baseLabel = PlaybackLanguageManager.displayNameWithIso(format.language, rawBase)
                        val chLabel = when (format.channelCount) {
                            6 -> " (5.1)"
                            8 -> " (7.1)"
                            2 -> " (Stereo)"
                            else -> ""
                        }
                        audioTracks += TrackOption(
                            id = "a_${groupIdx}_$trackIdx",
                            label = "$baseLabel$chLabel",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = group.isTrackSelected(trackIdx),
                            languageCode = format.language,
                        )
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val format = group.getTrackFormat(trackIdx)
                        val rawLabel = format.label
                            ?: format.language?.uppercase()
                            ?: "Subtitles ${subtitles.size}"
                        val label = PlaybackLanguageManager.displayNameWithIso(format.language, rawLabel)
                        subtitles += TrackOption(
                            id = "t_${groupIdx}_$trackIdx",
                            label = label,
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = !textDisabled && group.isTrackSelected(trackIdx),
                            languageCode = format.language,
                        )
                    }
                }
            }
        }

        val audioSummary = audioTracks.joinToString(", ") { it.label }.ifBlank { "None" }
        val subtitleSummary = subtitles.filter { it.id != "off" }.joinToString(", ") { it.label }.ifBlank { "None" }
        updateDiagnostics {
            it.copy(
                audioTracksSummary = audioSummary,
                subtitleTracksSummary = subtitleSummary,
            )
        }

        _hudState.update {
            it.copy(
                qualityOptions = qualities.distinctBy { q -> q.label },
                audioOptions = audioTracks,
                subtitleOptions = subtitles,
            )
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        runCatching { exoPlayer.removeListener(listener) }
        runCatching { exoPlayer.removeAnalyticsListener(analyticsListener) }
        runCatching { mediaSession.release() }
        runCatching { exoPlayer.stop() }
        runCatching { exoPlayer.release() }
    }

    companion object {
        private const val TAG = "UtvPlayerController"
    }
}
