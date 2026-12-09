package com.example.player

import com.example.domain.model.AudioLanguage

data class LanguageTrackDescriptor(
    val groupIndex: Int,
    val trackIndex: Int,
    val language: String?,
    val label: String?,
    val isSupported: Boolean = true,
)

/**
 * Pure, testable audio and subtitle track language selector.
 *
 * Key rules:
 * - Recognizes both ISO-639-2 ("tel", "hin", "tam", "mal", "kan", "eng") and ISO-639-1 ("te", "hi", etc.)
 *   plus human-readable track labels ("Telugu", " తెలుగు", etc.).
 * - Prioritizes Telugu ("tel" / "te") whenever preferred or remembered ONLY when an actual
 *   matching track exists; otherwise cleanly falls back to secondary user preference -> English -> first track.
 * - Never fabricates fake Telugu tracks when none are present in the container/manifest.
 */
object PlaybackLanguageManager {

    private val canonicalAliases: Map<String, Set<String>> = mapOf(
        "tel" to setOf("tel", "te", "telugu", "తెలుగు"),
        "hin" to setOf("hin", "hi", "hindi", "हिन्दी"),
        "eng" to setOf("eng", "en", "english"),
        "tam" to setOf("tam", "ta", "tamil", "தமிழ்"),
        "mal" to setOf("mal", "ml", "malayalam", "മലയാളം"),
        "kan" to setOf("kan", "kn", "kannada", "ಕನ್ನಡ"),
    )

    fun normalizeToIso639_2(raw: String?): String? {
        val clean = raw?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_') ?: return null
        if (clean.isBlank() || clean == "und") return null
        for ((canonical, aliases) in canonicalAliases) {
            if (clean in aliases) return canonical
        }
        return canonicalAliases.entries.firstOrNull { (_, aliases) ->
            aliases.any { alias -> alias.length >= 4 && clean.contains(alias) }
        }?.key ?: clean
    }

    fun fromRawLanguageCode(raw: String?): AudioLanguage? {
        return when (normalizeToIso639_2(raw)) {
            "tel" -> AudioLanguage.TELUGU
            "hin" -> AudioLanguage.HINDI
            "eng" -> AudioLanguage.ENGLISH
            "tam" -> AudioLanguage.TAMIL
            "mal" -> AudioLanguage.MALAYALAM
            "kan" -> AudioLanguage.KANNADA
            else -> null
        }
    }

    fun aliasesFor(language: AudioLanguage): List<String> = when (language) {
        AudioLanguage.TELUGU -> listOf("tel", "te", "telugu")
        AudioLanguage.HINDI -> listOf("hin", "hi", "hindi")
        AudioLanguage.ENGLISH -> listOf("eng", "en", "english")
        AudioLanguage.TAMIL -> listOf("tam", "ta", "tamil")
        AudioLanguage.MALAYALAM -> listOf("mal", "ml", "malayalam")
        AudioLanguage.KANNADA -> listOf("kan", "kn", "kannada")
        AudioLanguage.MULTI -> emptyList()
    }

    /**
     * Ordered ISO language tags for ExoPlayer TrackSelectionParameters.
     * Supports both ISO-639-2 ("tel") and ISO-639-1 ("te") so HLS, DASH, MKV, MP4, and Jellyfin
     * manifests all match reliably.
     */
    fun buildPriorityTags(
        rememberedCode: String?,
        preferredLanguage: AudioLanguage,
        secondaryFallback: AudioLanguage = AudioLanguage.ENGLISH,
    ): List<String> {
        val ordered = linkedSetOf<String>()
        normalizeToIso639_2(rememberedCode)?.let { canonical ->
            ordered += canonical
            canonicalAliases[canonical]?.filter { it.length <= 3 }?.forEach { ordered += it }
        }
        if (preferredLanguage != AudioLanguage.MULTI) {
            aliasesFor(preferredLanguage).filter { it.length <= 3 }.forEach { ordered += it }
        }
        if (secondaryFallback != AudioLanguage.MULTI) {
            aliasesFor(secondaryFallback).filter { it.length <= 3 }.forEach { ordered += it }
        }
        if (AudioLanguage.ENGLISH !in listOf(preferredLanguage, secondaryFallback)) {
            ordered += "eng"
            ordered += "en"
        }
        return ordered.toList()
    }

    fun matchesLanguage(trackLanguage: String?, trackLabel: String?, targetCodeOrName: String): Boolean {
        val targetCanonical = normalizeToIso639_2(targetCodeOrName) ?: return false
        val aliases = canonicalAliases[targetCanonical] ?: setOf(targetCanonical)

        val langClean = trackLanguage?.trim()?.lowercase().orEmpty()
        val langPrefix = langClean.substringBefore('-').substringBefore('_')
        if (langPrefix in aliases || normalizeToIso639_2(langClean) == targetCanonical) {
            return true
        }
        val labelClean = trackLabel?.trim()?.lowercase().orEmpty()
        return aliases.any { alias ->
            if (alias.length <= 2) {
                Regex("\\b${Regex.escape(alias)}\\b").containsMatchIn(labelClean)
            } else {
                labelClean.contains(alias)
            }
        }
    }

    /**
     * Picks the best genuinely available track matching the priority list.
     * Returns null when no track exists in [tracks].
     */
    fun selectBestTrack(
        tracks: List<LanguageTrackDescriptor>,
        rememberedCode: String?,
        preferredLanguage: AudioLanguage,
        secondaryFallback: AudioLanguage = AudioLanguage.ENGLISH,
    ): LanguageTrackDescriptor? {
        val supported = tracks.filter { it.isSupported }
        if (supported.isEmpty()) return null

        val candidateCodes = buildPriorityTags(
            rememberedCode = rememberedCode,
            preferredLanguage = preferredLanguage,
            secondaryFallback = secondaryFallback,
        )
        for (code in candidateCodes) {
            val match = supported.firstOrNull { track ->
                matchesLanguage(track.language, track.label, code)
            }
            if (match != null) return match
        }
        return supported.firstOrNull()
    }

    fun displayNameWithIso(languageCode: String?, fallbackLabel: String): String {
        val canonical = normalizeToIso639_2(languageCode)
        val pretty = fromRawLanguageCode(languageCode)?.displayName
        return when {
            pretty != null && canonical != null -> "$pretty [$canonical]"
            canonical != null && !fallbackLabel.contains(canonical, ignoreCase = true) -> "$fallbackLabel [$canonical]"
            else -> fallbackLabel
        }
    }
}
