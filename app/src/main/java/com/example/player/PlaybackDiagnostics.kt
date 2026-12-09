package com.example.player

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Redacts passwords, API keys, Jellyfin tokens, and authentication headers from URLs and log lines
 * before rendering or exporting playback diagnostics.
 */
object PlaybackLogRedactor {

    private val sensitiveQueryKeyRegex = Regex(
        pattern = "(?i)(^|&)(api_?key|token|access_?token|auth|authorization|password|pw|pass|secret|key|sig|signature|x-emby-token|x-mediabrowser-token)=([^&]*)",
    )

    private val headerSecretRegex = Regex(
        pattern = "(?i)(Authorization|X-Emby-Token|X-MediaBrowser-Token|Cookie|Set-Cookie|Password|Pw)\\s*[:=]\\s*[^\\r\\n]+",
    )

    private val tokenPairRegex = Regex(
        pattern = "(?i)(Token|Password|Pw|ApiKey|AccessToken)\\s*=\\s*\"?[^\",\\s\\r\\n]+\"?",
    )

    fun redactUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return "—"
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: return redactFreeText(trimmed)
            val portPart = if (uri.port != -1 && uri.port != 443 && uri.port != 80) ":${uri.port}" else ""
            val userInfoPart = if (!uri.rawUserInfo.isNullOrBlank()) "REDACTED@" else ""
            val pathPart = uri.rawPath.orEmpty()
            val rawQuery = uri.rawQuery
            val safeQuery = if (!rawQuery.isNullOrBlank()) {
                "?" + sensitiveQueryKeyRegex.replace(rawQuery) { m ->
                    "${m.groupValues[1]}${m.groupValues[2]}=REDACTED"
                }
            } else {
                ""
            }
            "$scheme://$userInfoPart$host$portPart$pathPart$safeQuery"
        } catch (_: Exception) {
            redactFreeText(trimmed)
        }
    }

    fun redactFreeText(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val step1 = headerSecretRegex.replace(text) { m -> "${m.groupValues[1]}: REDACTED" }
        return tokenPairRegex.replace(step1) { m -> "${m.groupValues[1]}=REDACTED" }
    }
}

@Immutable
data class PlaybackDiagnosticsSnapshot(
    val contentTitle: String = "",
    val providerName: String = "",
    val providerId: String = "",
    val selectedSourceLabel: String = "—",
    val selectedFormat: String = "—",
    val redactedUrl: String = "—",
    val httpStatusCode: Int? = null,
    val responseContentType: String? = null,
    val exoPlayerState: String = "IDLE",
    val errorCodeName: String? = null,
    val errorMessage: String? = null,
    val videoDecoderName: String? = null,
    val audioDecoderName: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val aspectRatioLabel: String = "—",
    val firstFrameRenderMs: Long? = null,
    val bufferingEventCount: Int = 0,
    val totalBufferingMs: Long = 0L,
    val droppedVideoFrames: Long = 0L,
    val audioTracksSummary: String = "None",
    val subtitleTracksSummary: String = "None",
    val surfaceType: String = "PlayerView",
    val recentEvents: List<String> = emptyList(),
) {
    fun formatExportableReport(deviceLabel: String = "Android"): String = buildString {
        appendLine("UTV PLAYBACK DIAGNOSTIC REPORT")
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())}")
        appendLine("Device: ${PlaybackLogRedactor.redactFreeText(deviceLabel)}")
        appendLine("Privacy: Passwords, API keys, Jellyfin tokens & Authorization headers redacted.")
        appendLine("------------------------------------------------------------")
        appendLine("Title: $contentTitle")
        appendLine("Provider: $providerName ($providerId)")
        appendLine("Selected Source: $selectedSourceLabel [$selectedFormat]")
        appendLine("Redacted URL: ${PlaybackLogRedactor.redactUrl(redactedUrl)}")
        appendLine("HTTP Status: ${httpStatusCode?.toString() ?: "Not reported"}")
        appendLine("Content-Type: ${responseContentType ?: "Not reported"}")
        appendLine("Surface: $surfaceType")
        appendLine("ExoPlayer State: $exoPlayerState")
        appendLine("Error Code: ${errorCodeName ?: "None"}")
        appendLine("Error Message: ${PlaybackLogRedactor.redactFreeText(errorMessage).ifBlank { "None" }}")
        appendLine("Video Decoder: ${videoDecoderName ?: "Not initialized"}")
        appendLine("Audio Decoder: ${audioDecoderName ?: "Not initialized"}")
        appendLine(
            "Video Resolution: " + if (videoWidth > 0 && videoHeight > 0) {
                "${videoWidth}x$videoHeight ($aspectRatioLabel)"
            } else {
                "Not rendered"
            },
        )
        appendLine("First-Frame Time: ${firstFrameRenderMs?.let { "${it} ms" } ?: "Pending / Not rendered"}")
        appendLine("Buffering Events: $bufferingEventCount (Total ${totalBufferingMs} ms)")
        appendLine("Dropped Video Frames: $droppedVideoFrames")
        appendLine("Audio Tracks: $audioTracksSummary")
        appendLine("Subtitle Tracks: $subtitleTracksSummary")
        if (recentEvents.isNotEmpty()) {
            appendLine("------------------------------------------------------------")
            appendLine("Recent Playback Events:")
            recentEvents.forEach { event ->
                appendLine("  • ${PlaybackLogRedactor.redactFreeText(event)}")
            }
        }
    }

    companion object {
        fun formatAspectRatio(width: Int, height: Int): String {
            if (width <= 0 || height <= 0) return "—"
            val ratio = width.toFloat() / height.toFloat()
            return when {
                abs(ratio - (16f / 9f)) < 0.05f -> "16:9"
                abs(ratio - (9f / 16f)) < 0.05f -> "9:16"
                abs(ratio - (4f / 3f)) < 0.05f -> "4:3"
                abs(ratio - (3f / 4f)) < 0.05f -> "3:4"
                abs(ratio - (21f / 9f)) < 0.08f -> "21:9"
                abs(ratio - 2.39f) < 0.08f -> "2.39:1"
                abs(ratio - 1.85f) < 0.06f -> "1.85:1"
                else -> String.format(Locale.US, "%.2f:1", ratio)
            }
        }
    }
}

/**
 * Process-scoped store retaining the latest playback diagnostic report so users can inspect
 * or export logs either inside the player or from UTV Settings after exiting playback.
 */
object PlaybackDiagnosticsStore {
    private val _latestReport = MutableStateFlow<PlaybackDiagnosticsSnapshot?>(null)
    val latestReport: StateFlow<PlaybackDiagnosticsSnapshot?> = _latestReport.asStateFlow()

    fun update(snapshot: PlaybackDiagnosticsSnapshot) {
        _latestReport.value = snapshot
    }

    fun clear() {
        _latestReport.value = null
    }
}
