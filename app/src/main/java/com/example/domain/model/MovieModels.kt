package com.example.domain.model

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable

@Immutable
enum class MediaType(val label: String) {
    MOVIE("Movie"),
    TV_SERIES("TV Series"),
}

@Immutable
enum class ContentClassification(val label: String) {
    FEATURE_FILM("Feature Film"),
    TV_SERIES("TV Series"),
    PUBLIC_DOMAIN_SHORT("Open Short Film"),
    DOCUMENTARY("Documentary"),
    ARCHIVAL_CLASSIC("Classic Archive"),
}

@Immutable
enum class AudioLanguage(
    val displayName: String,
    val shortCode: String,
    val iso639_2: String,
    val iso639_1: String,
) {
    ENGLISH("English", "EN", "eng", "en"),
    TELUGU("Telugu", "TEL", "tel", "te"),
    HINDI("Hindi", "HIN", "hin", "hi"),
    TAMIL("Tamil", "TAM", "tam", "ta"),
    MALAYALAM("Malayalam", "MAL", "mal", "ml"),
    KANNADA("Kannada", "KAN", "kan", "kn"),
    MULTI("Multi", "MUL", "mul", "mul"),
}

@Immutable
enum class LanguageDiscoveryFilter(
    val label: String,
    val language: AudioLanguage?,
    val dubbedOnly: Boolean = false,
) {
    ALL("All Languages", null, false),
    TELUGU("Telugu", AudioLanguage.TELUGU, false),
    TELUGU_DUBBED("Telugu Dubbed", AudioLanguage.TELUGU, true),
    HINDI("Hindi", AudioLanguage.HINDI, false),
    HINDI_DUBBED("Hindi Dubbed", AudioLanguage.HINDI, true),
    ENGLISH("English", AudioLanguage.ENGLISH, false),
    ENGLISH_DUBBED("English Dubbed", AudioLanguage.ENGLISH, true),
    TAMIL("Tamil", AudioLanguage.TAMIL, false),
    TAMIL_DUBBED("Tamil Dubbed", AudioLanguage.TAMIL, true),
    MALAYALAM("Malayalam", AudioLanguage.MALAYALAM, false),
    KANNADA("Kannada", AudioLanguage.KANNADA, false),
}

@Immutable
enum class StreamFormat(val label: String, val mimeType: String?) {
    HLS("HLS", "application/x-mpegURL"),
    DASH("DASH", "application/dash+xml"),
    MP4("MP4", "video/mp4"),
    MKV("MKV", "video/x-matroska"),
    WEBM("WebM", "video/webm"),
    MPEG_TS("TS", "video/mp2t"),
    AUTO("Stream", null),
}

@Immutable
enum class AppSection(val label: String) {
    HOME("Home"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    CLASSICS("Classics"),
    GENRES("Genres"),
    SEARCH("Search"),
    WATCHLIST("Watchlist"),
    JELLYFIN("Jellyfin"),
    EXTENSIONS("Extensions"),
    PROFILE("Profile"),
    SETTINGS("Settings"),
}

@Immutable
enum class UiPlatformMode(val label: String, val description: String) {
    AUTO("Auto Detect", "Automatically adapts between Android TV landscape and phone portrait/landscape"),
    ANDROID_TV("Android TV UI", "Force 10-foot landscape D-pad interface"),
    ANDROID_PHONE("Android Phone UI", "Force touch-first phone interface"),
}

@Immutable
sealed interface ArtworkSource {
    data class RemoteUrl(
        val url: String,
        @DrawableRes val fallbackRes: Int? = null,
        val headers: Map<String, String> = emptyMap(),
    ) : ArtworkSource

    data class LocalDrawable(
        @DrawableRes val drawableRes: Int,
    ) : ArtworkSource
}

@Immutable
data class ExternalSubtitle(
    val url: String,
    val languageCode: String,
    val label: String,
    val mimeType: String = "text/vtt",
)

@Immutable
data class StreamSource(
    val url: String,
    val format: StreamFormat,
    val providerId: String,
    val providerName: String,
    val qualityLabel: String = "Auto",
    val licenceLabel: String = "Public Domain / Open Licence",
    val subtitles: List<ExternalSubtitle> = emptyList(),
    val httpHeaders: Map<String, String> = emptyMap(),
    val playMethodLabel: String? = null,
    val httpStatusCode: Int? = null,
    val responseContentType: String? = null,
)

@Immutable
data class Episode(
    val id: String,
    val seriesId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val overview: String,
    val runtimeMinutes: Int? = null,
    val airDate: String? = null,
    val thumbnail: ArtworkSource? = null,
    val providerId: String = "",
    val sourceIdentifier: String = "",
    val directStreams: List<StreamSource> = emptyList(),
    val watchProgress: Float? = null,
    val resumePositionMs: Long = 0L,
) {
    val episodeCode: String
        get() = "S${seasonNumber.toString().padStart(2, '0')}E${episodeNumber.toString().padStart(2, '0')}"
}

@Immutable
data class Season(
    val seasonNumber: Int,
    val title: String = "Season $seasonNumber",
    val episodes: List<Episode> = emptyList(),
)

@Immutable
enum class PlaybackAvailabilityStatus(val badgeLabel: String) {
    DIRECT_PLAYABLE("PLAYABLE IN UTV"),
    METADATA_ONLY("UNPLAYABLE"),
    UNAVAILABLE("UNAVAILABLE"),
}

@Immutable
data class MediaItem(
    val id: String,
    val title: String,
    val mediaType: MediaType,
    val overview: String,
    val releaseYear: Int?,
    val durationMinutes: Int?,
    val rating: String?,
    val qualityLabel: String,
    val primaryLanguage: AudioLanguage,
    val genres: List<String>,
    val cast: List<String> = emptyList(),
    val directorOrCreator: String? = null,
    val posterArtwork: ArtworkSource,
    val backdropArtwork: ArtworkSource,
    val providerId: String,
    val providerName: String,
    val sourceIdentifier: String,
    val licenceLabel: String,
    val hasDirectPlayableStream: Boolean = true,
    val directStreams: List<StreamSource> = emptyList(),
    val seasons: List<Season> = emptyList(),
    val resumePositionMs: Long = 0L,
    val isDubbed: Boolean = false,
    val dubbedLanguages: Set<AudioLanguage> = emptySet(),
    val availableAudioLanguages: List<String> = emptyList(),
    val availableSubtitleLanguages: List<String> = emptyList(),
    val releaseDateIso: String? = null,
    val availabilityStatus: PlaybackAvailabilityStatus = if (hasDirectPlayableStream) {
        PlaybackAvailabilityStatus.DIRECT_PLAYABLE
    } else {
        PlaybackAvailabilityStatus.METADATA_ONLY
    },
    val isArchivalClassic: Boolean = false,
    val contentClassification: ContentClassification = when {
        isArchivalClassic -> ContentClassification.ARCHIVAL_CLASSIC
        mediaType == MediaType.TV_SERIES -> ContentClassification.TV_SERIES
        else -> ContentClassification.FEATURE_FILM
    },
    val isCommercialRelease: Boolean = false,
    val hasVerifiedBackdrop: Boolean = true,
) {
    val resolvedAvailability: PlaybackAvailabilityStatus
        get() = when {
            availabilityStatus == PlaybackAvailabilityStatus.UNAVAILABLE -> PlaybackAvailabilityStatus.UNAVAILABLE
            hasDirectPlayableStream -> PlaybackAvailabilityStatus.DIRECT_PLAYABLE
            else -> PlaybackAvailabilityStatus.METADATA_ONLY
        }

    val hasVerifiedTeluguAudio: Boolean
        get() = hasVerifiedAudioLanguage(AudioLanguage.TELUGU)

    val hasVerifiedTeluguSubtitles: Boolean
        get() = hasVerifiedSubtitleLanguage(AudioLanguage.TELUGU)

    fun hasVerifiedAudioLanguage(language: AudioLanguage): Boolean {
        if (availableAudioLanguages.isNotEmpty()) {
            return availableAudioLanguages.any { code ->
                code.equals(language.iso639_2, ignoreCase = true) ||
                    code.equals(language.iso639_1, ignoreCase = true) ||
                    code.equals(language.displayName, ignoreCase = true)
            }
        }
        return primaryLanguage == language && hasDirectPlayableStream
    }

    fun hasVerifiedSubtitleLanguage(language: AudioLanguage): Boolean {
        return availableSubtitleLanguages.any { code ->
            code.equals(language.iso639_2, ignoreCase = true) ||
                code.equals(language.iso639_1, ignoreCase = true) ||
                code.equals(language.displayName, ignoreCase = true)
        }
    }

    val formattedDuration: String?
        get() {
            val mins = durationMinutes ?: return null
            if (mins <= 0) return null
            val h = mins / 60
            val m = mins % 60
            return if (h > 0) "${h}h ${m}m" else "${m}m"
        }

    val metadataSummary: String
        get() = buildList {
            releaseYear?.let { add(it.toString()) }
            formattedDuration?.let { add(it) }
            rating?.let { add("★ $it") }
            if (genres.isNotEmpty()) add(genres.take(2).joinToString(" / "))
        }.joinToString("  •  ")

    fun matchesLanguageFilter(filter: LanguageDiscoveryFilter): Boolean {
        if (filter == LanguageDiscoveryFilter.ALL) return true
        val targetLang = filter.language ?: return true
        val audioMatch = if (availableAudioLanguages.isNotEmpty()) {
            hasVerifiedAudioLanguage(targetLang)
        } else {
            primaryLanguage == targetLang
        }
        if (!audioMatch) return false
        return if (filter.dubbedOnly) {
            // Strictly dubbed ONLY: never classify an original-language title as dubbed in its own language
            isDubbed && targetLang in dubbedLanguages && targetLang != primaryLanguage
        } else {
            true
        }
    }
}

@Immutable
enum class RailStyle {
    POSTER_PORTRAIT,
    SPOTLIGHT_WIDE,
    CONTINUE_WATCHING_WIDE,
}

@Immutable
data class ContentRail(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val style: RailStyle = RailStyle.POSTER_PORTRAIT,
    val items: List<MediaItem>,
)

@Immutable
data class ContinueWatchingEntry(
    val contentKey: String,
    val mediaId: String,
    val mediaType: MediaType,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val artworkHeaders: Map<String, String> = emptyMap(),
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val episodeTitle: String?,
    val positionMs: Long,
    val durationMs: Long,
    val providerId: String,
    val sourceIdentifier: String,
    val streamUrl: String?,
    val updatedAt: Long,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0.02f, 0.99f) else 0.05f

    val remainingLabel: String
        get() {
            if (durationMs <= 0L) return "Resume"
            val remainingMins = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L).toInt()
            return if (remainingMins >= 60) {
                "${remainingMins / 60}h ${remainingMins % 60}m left"
            } else if (remainingMins > 0) {
                "${remainingMins}m left"
            } else {
                "Almost finished"
            }
        }
}

@Immutable
data class PlaybackSession(
    val mediaItem: MediaItem,
    val episode: Episode? = null,
    val allEpisodes: List<Episode> = emptyList(),
    val sources: List<StreamSource>,
    val initialPositionMs: Long = 0L,
    val jellyfinContext: com.example.data.jellyfin.JellyfinPlaybackContext? = null,
    val rememberedAudioCode: String? = null,
    val rememberedSubtitleCode: String? = null,
    val rememberedSubtitlesEnabled: Boolean? = null,
    val rememberedPlaybackSpeed: Float? = null,
) {
    val contentKey: String
        get() = if (episode != null) "${mediaItem.id}_s${episode.seasonNumber}_e${episode.episodeNumber}" else mediaItem.id

    val seriesPreferenceKey: String
        get() = mediaItem.id

    val displayTitle: String
        get() = if (episode != null) "${mediaItem.title} — ${episode.episodeCode}: ${episode.title}" else mediaItem.title

    val nextEpisode: Episode?
        get() {
            val current = episode ?: return null
            val idx = allEpisodes.indexOfFirst { it.id == current.id }
            return if (idx in 0 until allEpisodes.lastIndex) allEpisodes[idx + 1] else null
        }

    val previousEpisode: Episode?
        get() {
            val current = episode ?: return null
            val idx = allEpisodes.indexOfFirst { it.id == current.id }
            return if (idx > 0) allEpisodes[idx - 1] else null
        }
}

@Immutable
data class UserProfile(
    val id: String,
    val name: String,
    val roleLabel: String,
    val initials: String,
    val preferredLanguage: AudioLanguage,
)
