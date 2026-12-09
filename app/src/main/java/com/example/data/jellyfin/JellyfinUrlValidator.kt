package com.example.data.jellyfin

import java.net.URI

/**
 * Security & URL utility for Jellyfin server connections:
 * - Enforces HTTPS for all remote servers (matching AndroidManifest usesCleartextTraffic="false")
 * - Normalizes base URLs cleanly and rejects userinfo / dangerous schemes
 * - Builds RFC-safe official Jellyfin `Authorization: MediaBrowser` headers
 * - Safely resolves server-relative playback, subtitle, and image URLs against the connected origin
 */
object JellyfinUrlValidator {

    const val TICKS_PER_MILLISECOND = 10_000L
    const val TICKS_PER_MINUTE = 600_000_000L
    private const val CLIENT_NAME = "UTV"
    private const val CLIENT_VERSION = "1.0.0"

    /**
     * Validates and normalizes a user-supplied Jellyfin server address.
     * Adds `https://` when omitted, strips trailing slashes, and rejects non-HTTPS schemes.
     */
    fun normalizeAndValidateServerUrl(rawInput: String): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return Result.failure(JellyfinApiException.InvalidUrl("Enter your Jellyfin server URL (e.g., https://media.example.com)."))
        }

        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> {
                return Result.failure(
                    JellyfinApiException.InvalidUrl(
                        "HTTPS is required for secure connections. Use an https:// address (e.g., https://${trimmed.substringAfter("://")}).",
                    ),
                )
            }
            trimmed.contains("://") -> {
                return Result.failure(
                    JellyfinApiException.InvalidUrl("Unsupported URL scheme. Only https:// Jellyfin servers are supported."),
                )
            }
            else -> "https://$trimmed"
        }

        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            if (scheme != "https" || host.isNullOrBlank()) {
                return Result.failure(JellyfinApiException.InvalidUrl("Invalid server address. Enter a valid https:// hostname."))
            }
            if (!uri.userInfo.isNullOrBlank()) {
                return Result.failure(JellyfinApiException.InvalidUrl("Do not include credentials inside the server URL."))
            }
            if (uri.query != null || uri.fragment != null) {
                return Result.failure(JellyfinApiException.InvalidUrl("Server URL should not include query parameters or fragments."))
            }

            val portPart = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
            val cleanPath = (uri.rawPath ?: "").trimEnd('/')
            Result.success("https://$host$portPart$cleanPath")
        } catch (_: Exception) {
            Result.failure(JellyfinApiException.InvalidUrl("Malformed server URL. Example: https://jellyfin.yourdomain.com"))
        }
    }

    /**
     * Builds the official Jellyfin `Authorization: MediaBrowser ...` header.
     * Escapes quotes and strips control characters to prevent header injection.
     */
    fun buildAuthorizationHeader(
        deviceName: String,
        deviceId: String,
        accessToken: String? = null,
    ): String {
        val safeDevice = sanitizeHeaderValue(deviceName).ifBlank { "Android" }
        val safeDeviceId = sanitizeHeaderValue(deviceId).ifBlank { "utv-device" }
        val base = "MediaBrowser Client=\"$CLIENT_NAME\", Device=\"$safeDevice\", DeviceId=\"$safeDeviceId\", Version=\"$CLIENT_VERSION\""
        return if (!accessToken.isNullOrBlank()) {
            val safeToken = sanitizeHeaderValue(accessToken)
            "$base, Token=\"$safeToken\""
        } else {
            base
        }
    }

    /**
     * Resolves a Jellyfin server-relative path (such as `TranscodingUrl`, `DirectStreamUrl`, or `DeliveryUrl`)
     * strictly against the authenticated server's origin. Blocks non-HTTPS and cross-origin URLs.
     */
    fun resolveServerRelativeUrl(baseUrl: String, relativeOrAbsolute: String): String? {
        val raw = relativeOrAbsolute.trim()
        if (raw.isBlank() || raw.startsWith("//")) return null
        val normalizedBase = baseUrl.trimEnd('/')
        return try {
            val baseUri = URI("$normalizedBase/")
            val basePath = (baseUri.rawPath ?: "").trimEnd('/')
            val resolved = if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
                URI(raw)
            } else {
                val path = if (raw.startsWith("/")) raw else "/$raw"
                if (basePath.isNotEmpty() && (path == basePath || path.startsWith("$basePath/"))) {
                    val portPart = if (baseUri.port != -1 && baseUri.port != 443) ":${baseUri.port}" else ""
                    URI("https://${baseUri.host}$portPart$path")
                } else {
                    URI("$normalizedBase$path")
                }
            }

            if (resolved.scheme?.lowercase() != "https") return null
            if (!resolved.host.equals(baseUri.host, ignoreCase = true)) return null
            if (effectivePort(resolved) != effectivePort(baseUri)) return null
            resolved.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun buildPrimaryImageUrl(baseUrl: String, itemId: String, tag: String? = null, maxWidth: Int = 480): String {
        val base = baseUrl.trimEnd('/')
        val tagParam = if (!tag.isNullOrBlank()) "&tag=$tag" else ""
        return "$base/Items/$itemId/Images/Primary?fillWidth=$maxWidth&quality=88$tagParam"
    }

    fun buildBackdropImageUrl(baseUrl: String, itemId: String, tag: String? = null, maxWidth: Int = 1280): String {
        val base = baseUrl.trimEnd('/')
        val tagParam = if (!tag.isNullOrBlank()) "&tag=$tag" else ""
        return "$base/Items/$itemId/Images/Backdrop/0?maxWidth=$maxWidth&quality=88$tagParam"
    }

    fun ticksToMillis(ticks: Long?): Long {
        if (ticks == null || ticks <= 0L) return 0L
        return ticks / TICKS_PER_MILLISECOND
    }

    fun millisToTicks(millis: Long): Long {
        return millis.coerceAtLeast(0L) * TICKS_PER_MILLISECOND
    }

    fun ticksToMinutes(ticks: Long?): Int? {
        if (ticks == null || ticks <= 0L) return null
        return (ticks / TICKS_PER_MINUTE).toInt().takeIf { it > 0 }
    }

    private fun effectivePort(uri: URI): Int = if (uri.port != -1) uri.port else 443

    private fun sanitizeHeaderValue(value: String): String {
        return value
            .replace("\r", "")
            .replace("\n", "")
            .replace("\"", "")
            .trim()
    }
}
