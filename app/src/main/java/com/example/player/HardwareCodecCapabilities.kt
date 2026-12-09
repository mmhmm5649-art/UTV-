package com.example.player

import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

/**
 * Snapshot of actual video & audio decoders available on the current Android TV or phone.
 * Used to build accurate Jellyfin Direct Play DeviceProfiles and prevent black-screen or
 * audio-only playback caused by unsupported hardware codecs.
 */
data class DeviceCodecProfile(
    val supportedVideoCodecs: Set<String>,
    val supportedAudioCodecs: Set<String>,
    val maxVideoWidth: Int,
    val maxVideoHeight: Int,
) {
    fun jellyfinVideoCodecList(allowed: List<String>): String {
        val matched = allowed.filter { it in supportedVideoCodecs }
        return if (matched.isNotEmpty()) matched.joinToString(",") else "h264"
    }

    fun jellyfinAudioCodecList(allowed: List<String>): String {
        val matched = allowed.filter { it in supportedAudioCodecs }
        return if (matched.isNotEmpty()) matched.joinToString(",") else "aac,mp3"
    }
}

object HardwareCodecCapabilities {

    @Volatile
    private var cachedProfile: DeviceCodecProfile? = null

    fun detect(): DeviceCodecProfile {
        cachedProfile?.let { return it }
        val profile = runCatching { inspectMediaCodecList() }.getOrElse { conservativeFallback() }
        cachedProfile = profile
        return profile
    }

    private fun inspectMediaCodecList(): DeviceCodecProfile {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val videoCodecs = linkedSetOf("h264")
        val audioCodecs = linkedSetOf("aac", "mp3")
        var maxWidth = 1920
        var maxHeight = 1080

        for (info in codecList.codecInfos) {
            if (info.isEncoder) continue
            val isSoftwareOnly = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isSoftwareOnly
            } else {
                val lowerName = info.name.lowercase()
                lowerName.startsWith("omx.google.") || lowerName.startsWith("c2.android.")
            }

            for (type in info.supportedTypes) {
                val mime = type.lowercase()
                when (mime) {
                    MediaFormat.MIMETYPE_VIDEO_AVC -> {
                        videoCodecs += "h264"
                        if (!isSoftwareOnly) {
                            updateMaxDimensions(info, type) { w, h ->
                                if (w > maxWidth) maxWidth = w
                                if (h > maxHeight) maxHeight = h
                            }
                        }
                    }

                    MediaFormat.MIMETYPE_VIDEO_HEVC -> {
                        // Only advertise HEVC Direct Play when a hardware decoder is present
                        if (!isSoftwareOnly) {
                            videoCodecs += "hevc"
                            videoCodecs += "h265"
                            updateMaxDimensions(info, type) { w, h ->
                                if (w > maxWidth) maxWidth = w
                                if (h > maxHeight) maxHeight = h
                            }
                        }
                    }

                    MediaFormat.MIMETYPE_VIDEO_VP9 -> {
                        if (!isSoftwareOnly) videoCodecs += "vp9"
                    }

                    MediaFormat.MIMETYPE_VIDEO_VP8 -> videoCodecs += "vp8"

                    "video/av01" -> {
                        if (!isSoftwareOnly) videoCodecs += "av1"
                    }

                    MediaFormat.MIMETYPE_VIDEO_MPEG2 -> {
                        if (!isSoftwareOnly) videoCodecs += "mpeg2video"
                    }

                    MediaFormat.MIMETYPE_AUDIO_AAC -> audioCodecs += "aac"
                    MediaFormat.MIMETYPE_AUDIO_MPEG -> audioCodecs += "mp3"
                    MediaFormat.MIMETYPE_AUDIO_OPUS -> audioCodecs += "opus"
                    MediaFormat.MIMETYPE_AUDIO_VORBIS -> audioCodecs += "vorbis"
                    MediaFormat.MIMETYPE_AUDIO_FLAC -> audioCodecs += "flac"
                    MediaFormat.MIMETYPE_AUDIO_AC3 -> audioCodecs += "ac3"
                    MediaFormat.MIMETYPE_AUDIO_EAC3 -> audioCodecs += "eac3"
                    "audio/vnd.dts", "audio/vnd.dts.hd" -> audioCodecs += "dts"
                }
            }
        }

        return DeviceCodecProfile(
            supportedVideoCodecs = videoCodecs,
            supportedAudioCodecs = audioCodecs,
            maxVideoWidth = maxWidth.coerceAtMost(3840),
            maxVideoHeight = maxHeight.coerceAtMost(2160),
        )
    }

    private fun updateMaxDimensions(
        info: android.media.MediaCodecInfo,
        mimeType: String,
        onFound: (width: Int, height: Int) -> Unit,
    ) {
        runCatching {
            val caps = info.getCapabilitiesForType(mimeType).videoCapabilities ?: return
            onFound(caps.supportedWidths.upper, caps.supportedHeights.upper)
        }
    }

    fun conservativeFallback(): DeviceCodecProfile = DeviceCodecProfile(
        supportedVideoCodecs = setOf("h264", "vp8", "vp9"),
        supportedAudioCodecs = setOf("aac", "mp3", "opus", "vorbis", "flac"),
        maxVideoWidth = 1920,
        maxVideoHeight = 1080,
    )
}
