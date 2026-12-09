package com.example.data.provider

import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import com.example.domain.provider.StreamUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class StreamProbeResult(
    val source: StreamSource,
    val isPlayable: Boolean,
    val httpStatusCode: Int? = null,
    val contentType: String? = null,
    val finalUrl: String? = null,
    val contentLengthBytes: Long? = null,
    val detectedFormat: StreamFormat? = null,
    val failureReason: String? = null,
)

data class StreamPreflightOutcome(
    val prioritizedSources: List<StreamSource>,
    val rejectedReasons: List<String>,
)

/**
 * Deep HTTPS stream & container preflight validator.
 *
 * Strictly NEVER treats a successful HTTP HEAD response as proof of playback:
 * - Always executes a Range GET (`Range: bytes=0-4095`) on candidate streams.
 * - Enforces HTTPS even across 301/302/307/308 redirects (blocks cleartext HTTP downgrades).
 * - Rejects HTML error/login pages, JSON errors, XML errors, or images masquerading as media.
 * - Validates real manifest/container signatures from the fetched payload bytes:
 *   - HLS (.m3u8 -> `#EXTM3U` + playlist directive)
 *   - DASH (.mpd -> `<MPD`)
 *   - MP4/M4V (ISO BMFF `ftyp`/`moov`/`mdat`/`moof`/`styp`/`free`/`wide` box)
 *   - WebM/MKV (EBML magic bytes `0x1A 0x45 0xDF 0xA3`)
 *   - MPEG-TS (`0x47` sync byte)
 * - Rejects tiny broken stub progressive files (< 32 KB).
 */
class StreamPreflightValidator(
    baseClient: OkHttpClient? = null,
) {
    private val probeClient: OkHttpClient = (baseClient ?: OkHttpClient())
        .newBuilder()
        .followRedirects(true)
        .followSslRedirects(false)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun validateAndPrioritize(
        sources: List<StreamSource>,
        maxSourcesToProbe: Int = 4,
    ): StreamPreflightOutcome = withContext(Dispatchers.IO) {
        val validSyntax = StreamUrlValidator.filterValidSources(sources)
        if (validSyntax.isEmpty()) {
            return@withContext StreamPreflightOutcome(
                prioritizedSources = emptyList(),
                rejectedReasons = listOf("No valid HTTPS stream URLs were provided."),
            )
        }

        val confirmedPlayable = mutableListOf<StreamSource>()
        val uncertainFallback = mutableListOf<StreamSource>()
        val definitiveRejects = mutableListOf<String>()
        val rejectedUrls = mutableSetOf<String>()

        val toProbe = validSyntax.take(maxSourcesToProbe)
        val remaining = validSyntax.drop(maxSourcesToProbe)

        for (src in toProbe) {
            val probe = probeSingleSource(src)
            if (probe.isPlayable) {
                val updatedFormat = probe.detectedFormat
                    ?: refineFormatFromContentType(src.format, probe.contentType, probe.finalUrl ?: src.url)
                confirmedPlayable += src.copy(
                    format = updatedFormat,
                    httpStatusCode = probe.httpStatusCode,
                    responseContentType = probe.contentType,
                )
                if (confirmedPlayable.size >= 2) break
            } else if (isPermanentRejection(probe)) {
                rejectedUrls += src.url
                definitiveRejects += "${src.providerName} (${src.qualityLabel}): ${probe.failureReason ?: "HTTP ${probe.httpStatusCode}"}"
            } else {
                uncertainFallback += src.copy(
                    httpStatusCode = probe.httpStatusCode,
                    responseContentType = probe.contentType,
                )
                probe.failureReason?.let { definitiveRejects += "${src.providerName}: $it" }
            }
        }

        val confirmedUrls = confirmedPlayable.map { it.url }.toSet()
        val unprobedAfterConfirm = toProbe.filter {
            it.url !in confirmedUrls && it.url !in rejectedUrls && it !in uncertainFallback
        }

        val ordered = (confirmedPlayable + unprobedAfterConfirm + remaining + uncertainFallback)
            .distinctBy { it.url }

        StreamPreflightOutcome(
            prioritizedSources = ordered,
            rejectedReasons = definitiveRejects,
        )
    }

    private fun isPermanentRejection(probe: StreamProbeResult): Boolean {
        val code = probe.httpStatusCode
        if (code == 429 || code == 502 || code == 503 || code == 504) {
            return false
        }
        if (code != null && code in listOf(400, 401, 403, 404, 410, 451)) {
            return true
        }
        if (isNonMediaContentType(probe.contentType)) return true
        val reason = probe.failureReason?.lowercase().orEmpty()
        return reason.contains("insecure redirect") ||
            reason.contains("html page") ||
            reason.contains("invalid hls") ||
            reason.contains("invalid dash") ||
            reason.contains("invalid mp4") ||
            reason.contains("invalid webm") ||
            reason.contains("invalid mkv") ||
            reason.contains("invalid mpeg-ts") ||
            reason.contains("unrecognized media") ||
            reason.contains("empty media") ||
            reason.contains("stub media")
    }

    /**
     * Always executes an actual Range GET (`bytes=0-4095`) and inspects payload bytes.
     * Never trusts HTTP HEAD alone as proof of media playability.
     */
    fun probeSingleSource(source: StreamSource): StreamProbeResult {
        return executeProbe(source)
    }

    private fun executeProbe(source: StreamSource): StreamProbeResult {
        val builder = Request.Builder()
            .url(source.url)
            .header("User-Agent", "UTV-Android/1.0 (ExoPlayer; Media3)")
            .header("Accept", "*/*")
            .header("Range", "bytes=0-4095")
            .get()

        source.httpHeaders.forEach { (k, v) ->
            builder.header(k, v)
        }

        return try {
            probeClient.newCall(builder.build()).execute().use { response ->
                val code = response.code
                val finalUrl = response.request.url.toString()
                val contentType = response.header("Content-Type")?.substringBefore(';')?.trim()
                val totalLength = parseTotalContentLength(
                    contentLengthHeader = response.header("Content-Length"),
                    contentRangeHeader = response.header("Content-Range"),
                )

                if (!finalUrl.startsWith("https://", ignoreCase = true)) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        failureReason = "Blocked insecure redirect to non-HTTPS destination.",
                    )
                }

                if (code !in 200..299) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        failureReason = "HTTP $code from media server.",
                    )
                }

                if (isNonMediaContentType(contentType)) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        failureReason = "Unsupported non-media Content-Type ($contentType).",
                    )
                }

                val rawBytes = response.body?.let { body ->
                    val stream = body.byteStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (total < buf.size) {
                        val read = stream.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    buf.copyOf(total)
                } ?: ByteArray(0)

                if (rawBytes.isEmpty()) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        failureReason = "Empty media response body.",
                    )
                }

                val textSnippet = String(rawBytes, 0, minOf(rawBytes.size, 2048), Charsets.UTF_8)
                if (looksLikeHtmlDocument(textSnippet)) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        failureReason = "HTML page returned instead of media stream.",
                    )
                }

                val refinedFormat = refineFormatFromContentType(source.format, contentType, finalUrl)
                val resolvedFormat = if (refinedFormat == StreamFormat.AUTO) {
                    inferFormatFromBytes(rawBytes, textSnippet) ?: StreamFormat.AUTO
                } else {
                    refinedFormat
                }

                val isProgressiveMedia = resolvedFormat in setOf(StreamFormat.MP4, StreamFormat.MKV, StreamFormat.WEBM)
                if (isProgressiveMedia && totalLength != null && totalLength in 0 until MIN_PROGRESSIVE_MEDIA_BYTES) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        contentLengthBytes = totalLength,
                        failureReason = "Stub media payload rejected ($totalLength bytes).",
                    )
                }

                val signatureError = validatePayloadSignature(resolvedFormat, rawBytes, textSnippet)
                if (signatureError != null) {
                    return StreamProbeResult(
                        source = source,
                        isPlayable = false,
                        httpStatusCode = code,
                        contentType = contentType,
                        finalUrl = finalUrl,
                        contentLengthBytes = totalLength,
                        failureReason = signatureError,
                    )
                }

                StreamProbeResult(
                    source = source,
                    isPlayable = true,
                    httpStatusCode = code,
                    contentType = contentType,
                    finalUrl = finalUrl,
                    contentLengthBytes = totalLength,
                    detectedFormat = resolvedFormat,
                )
            }
        } catch (e: IOException) {
            StreamProbeResult(
                source = source,
                isPlayable = false,
                failureReason = e.message ?: "Network error while probing stream.",
            )
        } catch (e: Exception) {
            StreamProbeResult(
                source = source,
                isPlayable = false,
                failureReason = e.message ?: "Unexpected probe error.",
            )
        }
    }

    companion object {
        private const val MIN_PROGRESSIVE_MEDIA_BYTES = 32_768L

        fun isNonMediaContentType(contentType: String?): Boolean {
            if (contentType.isNullOrBlank()) return false
            val lower = contentType.lowercase()
            return lower.startsWith("text/html") ||
                lower.startsWith("image/") ||
                lower.startsWith("application/xhtml") ||
                lower.startsWith("application/json")
        }

        fun looksLikeHtmlDocument(snippet: String): Boolean {
            val trimmed = snippet.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
            return trimmed.startsWith("<!doctype html") ||
                trimmed.startsWith("<html") ||
                trimmed.startsWith("<head") ||
                trimmed.startsWith("<body")
        }

        fun validatePlaylistSignature(format: StreamFormat, bodySnippet: String): Boolean {
            val trimmed = bodySnippet.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            if (trimmed.isBlank() || looksLikeHtmlDocument(trimmed)) return false
            return when (format) {
                StreamFormat.HLS -> {
                    val upper = trimmed.uppercase()
                    upper.startsWith("#EXTM3U") && (
                        upper.contains("#EXT-X-STREAM-INF") ||
                            upper.contains("#EXTINF") ||
                            upper.contains("#EXT-X-TARGETDURATION") ||
                            upper.contains("#EXT-X-MEDIA")
                        )
                }
                StreamFormat.DASH -> trimmed.contains("<MPD", ignoreCase = true)
                else -> true
            }
        }

        fun hasValidMp4ContainerSignature(bytes: ByteArray): Boolean {
            if (bytes.size < 8) return false
            val headText = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1)
            return listOf("ftyp", "moov", "mdat", "moof", "styp", "free", "wide").any { box ->
                headText.contains(box)
            }
        }

        fun hasValidEbmlSignature(bytes: ByteArray): Boolean {
            return bytes.size >= 4 &&
                bytes[0] == 0x1A.toByte() &&
                bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() &&
                bytes[3] == 0xA3.toByte()
        }

        fun hasValidMpegTsSignature(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            return bytes[0] == 0x47.toByte() || bytes[4] == 0x47.toByte()
        }

        fun inferFormatFromBytes(bytes: ByteArray, textSnippet: String): StreamFormat? {
            if (validatePlaylistSignature(StreamFormat.HLS, textSnippet)) return StreamFormat.HLS
            if (validatePlaylistSignature(StreamFormat.DASH, textSnippet)) return StreamFormat.DASH
            if (hasValidMp4ContainerSignature(bytes)) return StreamFormat.MP4
            if (hasValidEbmlSignature(bytes)) return StreamFormat.WEBM
            if (hasValidMpegTsSignature(bytes)) return StreamFormat.MPEG_TS
            return null
        }

        fun validatePayloadSignature(
            format: StreamFormat,
            bytes: ByteArray,
            textSnippet: String,
        ): String? {
            if (looksLikeHtmlDocument(textSnippet)) {
                return "HTML page returned instead of media stream."
            }
            return when (format) {
                StreamFormat.HLS -> if (validatePlaylistSignature(StreamFormat.HLS, textSnippet)) null else {
                    "Invalid HLS manifest (missing #EXTM3U header)."
                }
                StreamFormat.DASH -> if (validatePlaylistSignature(StreamFormat.DASH, textSnippet)) null else {
                    "Invalid DASH manifest (missing <MPD> root element)."
                }
                StreamFormat.MP4 -> if (hasValidMp4ContainerSignature(bytes)) null else {
                    "Invalid MP4 container signature (missing ISO BMFF box header)."
                }
                StreamFormat.WEBM -> if (hasValidEbmlSignature(bytes)) null else {
                    "Invalid WebM container signature (missing EBML header)."
                }
                StreamFormat.MKV -> if (hasValidEbmlSignature(bytes)) null else {
                    "Invalid MKV container signature (missing EBML header)."
                }
                StreamFormat.MPEG_TS -> if (hasValidMpegTsSignature(bytes)) null else {
                    "Invalid MPEG-TS stream (missing sync byte 0x47)."
                }
                StreamFormat.AUTO -> if (inferFormatFromBytes(bytes, textSnippet) != null) null else {
                    "Unrecognized media container or manifest signature."
                }
            }
        }

        fun parseTotalContentLength(
            contentLengthHeader: String?,
            contentRangeHeader: String?,
        ): Long? {
            if (!contentRangeHeader.isNullOrBlank()) {
                val totalPart = contentRangeHeader.substringAfter('/', missingDelimiterValue = "").trim()
                totalPart.toLongOrNull()?.let { return it }
            }
            return contentLengthHeader?.trim()?.toLongOrNull()
        }

        fun refineFormatFromContentType(
            declared: StreamFormat,
            contentType: String?,
            finalUrl: String,
        ): StreamFormat {
            val lower = contentType?.lowercase().orEmpty()
            return when {
                lower.contains("mpegurl") || lower.contains("vnd.apple.mpegurl") -> StreamFormat.HLS
                lower.contains("dash+xml") -> StreamFormat.DASH
                lower == "video/x-matroska" -> StreamFormat.MKV
                lower == "video/webm" -> StreamFormat.WEBM
                lower == "video/mp2t" -> StreamFormat.MPEG_TS
                lower == "video/mp4" -> StreamFormat.MP4
                declared != StreamFormat.AUTO -> declared
                else -> StreamUrlValidator.detectFormat(finalUrl)
            }
        }
    }
}
