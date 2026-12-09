package com.example.domain.provider

import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.Season
import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import java.net.URI

/**
 * Trust & licensing classification for every registered UTV provider or adapter extension.
 */
enum class ProviderTrustTier(val label: String) {
    FIRST_PARTY_OPEN("Open Cinema (CC BY)"),
    MODERN_OPEN_STREAM("Modern Open Cinema (HLS/MP4)"),
    PUBLIC_DOMAIN_ARCHIVE("Public Domain / Open Archive"),
    USER_PRIVATE_SERVER("User-Authorized Media Server"),
    REGISTERED_EXTENSION("Authorized Adapter Extension"),
}

/**
 * Self-describing provider/extension manifest (inspired by addon/extension registries)
 * tracking content licensing, API terms compliance, and supported container formats.
 */
data class ProviderDescriptor(
    val providerId: String,
    val providerName: String,
    val licenceName: String,
    val apiTermsSummary: String,
    val supportedFormats: Set<StreamFormat>,
    val supportsCatalogSearch: Boolean = true,
    val supportsCrossProviderLookup: Boolean = false,
    val isUserExtension: Boolean = false,
    val trustTier: ProviderTrustTier = ProviderTrustTier.PUBLIC_DOMAIN_ARCHIVE,
    val priorityOrder: Int = 50,
)

/**
 * Runtime state of a registered provider adapter exposed to Settings & diagnostics.
 */
data class ProviderAdapterState(
    val descriptor: ProviderDescriptor,
    val isEnabled: Boolean = true,
)

/**
 * Query passed across independent streaming adapters when resolving sources for a movie or episode.
 */
data class PlaybackLookupQuery(
    val mediaItem: MediaItem,
    val episode: Episode? = null,
    val preferredLanguage: AudioLanguage = AudioLanguage.ENGLISH,
    val maxVideoHeight: Int = 2160,
)

/**
 * Modular metadata catalogue contract.
 * Additional legal metadata catalogues can be added without modifying UI or ViewModel code.
 */
interface MetadataProvider {
    val providerId: String
    val providerName: String

    suspend fun search(query: String): List<MediaItem>
    suspend fun fetchSeasons(mediaItem: MediaItem): List<Season> = mediaItem.seasons
}

/**
 * Modular authorized streaming source provider contract.
 * Resolves verified HTTPS HLS (.m3u8), DASH (.mpd), or MP4/WebM streams + optional subtitles.
 */
interface StreamingSourceProvider {
    val providerId: String
    val providerName: String

    fun canHandle(mediaItem: MediaItem): Boolean

    suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode? = null,
    ): List<StreamSource>
}

/**
 * Extended pluggable adapter contract supporting:
 * - Self-describing licensing & format metadata ([descriptor])
 * - Parallel cross-provider lookup for an already-selected movie or episode ([searchAuthorizedSources])
 */
interface StreamingSourceAdapter : StreamingSourceProvider {
    val descriptor: ProviderDescriptor

    suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> = emptyList()
}

/**
 * Strict title, year, episode, and non-trailer verification utility so source discovery & failover
 * across multiple providers NEVER substitute unrelated titles or serve trailers as full features.
 */
object TitleMatchVerifier {

    private val NON_FEATURE_KEYWORDS = listOf(
        "trailer",
        "teaser",
        "promo",
        "preview",
        "featurette",
        "behind the scenes",
        "making of",
        "tv spot",
        "sneak peek",
        "deleted scene",
        "_sample",
        "thumb",
    )

    private val STOP_WORDS = setOf("the", "a", "an", "of", "and", "in", "on", "at", "to", "for")

    fun normalizeTitle(raw: String): String {
        return raw
            .lowercase()
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private val COMMERCIAL_RIP_KEYWORDS = listOf(
        "hdrip",
        "hd-rip",
        "hdtvrip",
        "bluray",
        "blu ray",
        "blu-ray",
        "brrip",
        "dvdrip",
        "dvdscr",
        "web-dl",
        "webdl",
        "webrip",
        "camrip",
        "hdcam",
        "pre-dvd",
        "predvd",
        "x264",
        "x-264",
        "x265",
        "x-265",
        "esub",
        "esubs",
        "hevc",
        "dd+5.1",
        "dd 5.1",
        "192kbps",
        "dual audio",
        "z-flix",
        "zflix",
        "1kshay",
        "vegamovies",
        "aagmaal",
        "ullu",
        "hootzy",
        "primeshots",
        "nue-fliks",
        "saicord",
        "hand-brrrake",
        "untouched",
        "org-vers",
        "wyh-5p",
        "s-5rtu",
        "b-3chn",
        "w-7umc",
        "nf3xk",
        "pkmns17",
        "animal-v-2",
    )

    fun isLikelyCommercialRip(titleOrDescription: String?): Boolean {
        val lower = titleOrDescription?.lowercase()?.trim() ?: return false
        if (COMMERCIAL_RIP_KEYWORDS.any { lower.contains(it) }) return true
        return Regex("\\b\\d+(\\.\\d+)?\\s?(gb|mb)\\b").containsMatchIn(lower)
    }

    fun isTrailerOrNonFeature(titleOrFilename: String?): Boolean {
        val lower = titleOrFilename?.lowercase()?.trim() ?: return false
        return NON_FEATURE_KEYWORDS.any { keyword ->
            when {
                keyword.startsWith("_") -> lower.contains(keyword)
                else -> Regex("\\b${Regex.escape(keyword)}\\b").containsMatchIn(lower) ||
                    lower.contains("${keyword}_") ||
                    lower.contains("_${keyword}") ||
                    lower.contains("${keyword}-") ||
                    lower.contains("-${keyword}")
            }
        }
    }

    fun isStrictTitleMatch(
        targetTitle: String,
        candidateTitle: String,
        targetYear: Int? = null,
        candidateYear: Int? = null,
        targetEpisode: Episode? = null,
    ): Boolean {
        if (isTrailerOrNonFeature(candidateTitle)) return false

        val normTarget = normalizeTitle(targetTitle)
        val normCandidate = normalizeTitle(candidateTitle)
        if (normTarget.length < 3 || normCandidate.length < 3) return false

        // Year check when both titles expose a release year (allow +-2 yr archive cataloging variance)
        if (targetYear != null && candidateYear != null && kotlin.math.abs(targetYear - candidateYear) > 2) {
            return false
        }

        // Episode alignment check when looking up a specific TV episode
        if (targetEpisode != null) {
            val epNorm = normalizeTitle(targetEpisode.title)
            val codeLower = targetEpisode.episodeCode.lowercase()
            val candidateLower = candidateTitle.lowercase()
            val matchesCode = candidateLower.contains(codeLower)
            val matchesEpTitle = epNorm.length >= 4 && normCandidate.contains(epNorm)
            val hasEpisodeSignal = Regex("\\bs\\d{1,2}e\\d{1,2}\\b|\\bepisode\\s*\\d+").containsMatchIn(candidateLower)
            if (hasEpisodeSignal && !matchesCode && !matchesEpTitle) {
                return false
            }
            val seriesTokens = normTarget.split(" ").filter { it.isNotBlank() && it !in STOP_WORDS }.toSet()
            val candTokens = normCandidate.split(" ").filter { it.isNotBlank() && it !in STOP_WORDS }.toSet()
            val seriesMatched = seriesTokens.isNotEmpty() && seriesTokens.all { it in candTokens }
            if (seriesMatched && (matchesCode || matchesEpTitle)) {
                return true
            }
            if (!matchesCode && !matchesEpTitle && normTarget != normCandidate) {
                return false
            }
        }

        if (normTarget == normCandidate) return true

        val targetTokens = normTarget.split(" ").filter { it.isNotBlank() && it !in STOP_WORDS }.toSet()
        val candidateTokens = normCandidate.split(" ").filter { it.isNotBlank() && it !in STOP_WORDS }.toSet()
        if (targetTokens.isEmpty() || candidateTokens.isEmpty()) return false

        // Require substantial token overlap rather than partial substring coincidence
        val intersection = targetTokens.intersect(candidateTokens)
        if (targetTokens.size == 1) {
            return candidateTokens == targetTokens
        }
        val union = targetTokens.union(candidateTokens)
        val jaccard = intersection.size.toDouble() / union.size.toDouble()
        val targetCoverage = intersection.size.toDouble() / targetTokens.size.toDouble()
        return targetCoverage >= 0.85 && jaccard >= 0.65
    }
}

/**
 * Validates playable HTTPS URLs and infers streaming format cleanly.
 */
object StreamUrlValidator {

    /**
     * Safely encodes raw whitespace (common in NASA/Archive/Wikimedia filenames) without modifying
     * query delimiters or already-encoded sequences.
     */
    fun sanitizeUrl(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return trimmed.replace(" ", "%20")
    }

    fun isValidPlayableUrl(url: String?): Boolean {
        val sanitized = sanitizeUrl(url) ?: return false
        return try {
            val uri = URI(sanitized)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            scheme == "https" && !host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun detectFormat(url: String, containerHint: String? = null): StreamFormat {
        val lowerUrl = url.lowercase()
        val pathOnly = lowerUrl.substringBefore('?').substringBefore('#')
        val hint = containerHint?.lowercase()?.trim().orEmpty()
        return when {
            pathOnly.endsWith(".m3u8") || lowerUrl.contains(".m3u8?") || hint == "hls" || hint == "m3u8" -> StreamFormat.HLS
            pathOnly.endsWith(".mpd") || lowerUrl.contains(".mpd?") || hint == "dash" || hint == "mpd" -> StreamFormat.DASH
            pathOnly.endsWith(".mkv") || hint == "mkv" || hint == "matroska" -> StreamFormat.MKV
            pathOnly.endsWith(".webm") || hint == "webm" -> StreamFormat.WEBM
            pathOnly.endsWith(".ts") || pathOnly.endsWith(".m2ts") || hint == "ts" || hint == "mpegts" -> StreamFormat.MPEG_TS
            pathOnly.endsWith(".mp4") || pathOnly.endsWith(".m4v") || pathOnly.endsWith(".mov") ||
                hint == "mp4" || hint == "m4v" || hint == "mov" -> StreamFormat.MP4
            else -> StreamFormat.AUTO
        }
    }

    fun filterValidSources(sources: List<StreamSource>): List<StreamSource> {
        return sources
            .mapNotNull { source ->
                val sanitized = sanitizeUrl(source.url) ?: return@mapNotNull null
                if (!isValidPlayableUrl(sanitized)) return@mapNotNull null
                val cleanSubtitles = source.subtitles.mapNotNull { sub ->
                    val subUrl = sanitizeUrl(sub.url) ?: return@mapNotNull null
                    if (!isValidPlayableUrl(subUrl)) return@mapNotNull null
                    sub.copy(url = subUrl)
                }
                source.copy(url = sanitized, subtitles = cleanSubtitles)
            }
            .distinctBy { it.url }
    }
}

/**
 * Strict content-type classifier enforcing UTV catalogue hygiene:
 * - Rejects livestreams, podcasts, developer blogs, tutorials, workshops, talks, trailers & demos.
 * - Ensures Featured Hero contains ONLY verified recent commercial feature films with official backdrops.
 * - Ensures Movies contains genuine feature films and TV Shows contains genuine TV series.
 */
object ContentClassificationValidator {

    private val LIVESTREAM_OR_TALK_PATTERNS = listOf(
        Regex("\\blive\\b"),
        Regex("\\blive\\s*#\\d+"),
        Regex("\\blivestream(ing)?\\b"),
        Regex("\\blive\\s+stream\\b"),
        Regex("\\bblender\\s+today\\b"),
        Regex("\\bblender\\s+tomorrow\\b"),
        Regex("\\bstudio\\s+log\\b"),
        Regex("\\bpodcast\\b"),
        Regex("\\bwebinar\\b"),
        Regex("\\btown\\s+hall\\b"),
        Regex("\\bq\\s*&\\s*a\\b"),
        Regex("\\bask\\s+me\\s+anything\\b"),
        Regex("\\bkeynote\\b"),
        Regex("\\bconference\\b"),
        Regex("\\bsiggraph\\b"),
        Regex("\\bbcon\\d*\\b"),
        Regex("\\bpress\\s+(briefing|conference)\\b"),
    )

    private val TUTORIAL_OR_DEMO_PATTERNS = listOf(
        Regex("\\btutorial(s)?\\b"),
        Regex("\\bhow\\s+to\\b"),
        Regex("\\bwalkthrough\\b"),
        Regex("\\bworkshop\\b"),
        Regex("\\bcourse\\b"),
        Regex("\\blesson\\b"),
        Regex("\\btraining\\b"),
        Regex("\\bdev\\s*log\\b"),
        Regex("\\brelease\\s+notes\\b"),
        Regex("\\bfeatures\\s*\\+"),
        Regex("\\baudiometer\\b"),
        Regex("\\bbreakdown\\b"),
        Regex("\\btime\\s*-?lapse\\b"),
        Regex("\\bspeedpaint\\b"),
        Regex("\\bshowreel\\b"),
        Regex("\\bbenchmark\\b"),
        Regex("\\bgeometry\\s+nodes\\b"),
        Regex("\\bgrease\\s+pencil\\b"),
        Regex("\\brigging\\b"),
        Regex("\\bsculpting\\b"),
        Regex("\\bmodell?ing\\b"),
        Regex("\\bshading\\b"),
        Regex("\\brendering\\s+demo\\b"),
        Regex("\\btech\\s+demo\\b"),
        Regex("\\bepisode\\s*#\\d+"),
        Regex("\\b(film|movie)\\s+explained\\b"),
        Regex("\\bhebdo\\b"),
    )

    private val SOCIAL_CLIP_OR_TEMPLATE_PATTERN = Regex(
        "\\b(capcut|templates?|whatsapp\\s*status|status\\s*video|tiktok|youtube\\s*shorts|reels|jukebox|ringtones?|lyric(al)?\\s*videos?|mashup|comedy\\s*(scenes|videos)|video\\s*songs?|funny\\s*videos?)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun isLivestreamOrNonMovieVideo(
        title: String?,
        description: String? = null,
        categoryLabel: String? = null,
        isLive: Boolean = false,
    ): Boolean {
        if (isLive) return true
        val t = title?.trim().orEmpty()
        if (t.isBlank()) return true
        if (TitleMatchVerifier.isTrailerOrNonFeature(t)) return true

        val lowerTitle = t.lowercase()
        val combined = "$lowerTitle ${description.orEmpty().lowercase()} ${categoryLabel.orEmpty().lowercase()}"

        if (LIVESTREAM_OR_TALK_PATTERNS.any { it.containsMatchIn(lowerTitle) }) return true
        if (TUTORIAL_OR_DEMO_PATTERNS.any { it.containsMatchIn(lowerTitle) }) return true
        if (SOCIAL_CLIP_OR_TEMPLATE_PATTERN.containsMatchIn(lowerTitle) ||
            lowerTitle.contains("#shorts")
        ) {
            return true
        }

        val catLower = categoryLabel?.lowercase().orEmpty()
        if (catLower.contains("podcast") ||
            catLower.contains("education") ||
            catLower.contains("how to") ||
            catLower.contains("news & politics") ||
            catLower.contains("gaming")
        ) {
            return true
        }

        // Also block explicit livestream/tutorial tags in description lead lines
        if (Regex("\\b(this livestream|blender today live|weekly livestream|tutorial series)\\b")
                .containsMatchIn(combined)
        ) {
            return true
        }
        return false
    }

    private val CLASSIC_ARCHIVE_TITLE_PATTERN = Regex(
        "\\b(popeye|steamboat\\s+willie|betty\\s+boop|felix\\s+the\\s+cat|looney\\s+tunes|merrie\\s+melodies|mahabharat|mahabharata|lone\\s+ranger|hatim|omar\\s+series|alif\\s+laila|flash\\s+gordon|charlie\\s+chaplin|buster\\s+keaton|three\\s+stooges|nosferatu|metropolis|night\\s+of\\s+the\\s+living\\s+dead|ramayan|shaktimaan)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun isClassicTitle(title: String?): Boolean {
        val t = title?.trim().orEmpty()
        return t.isNotBlank() && CLASSIC_ARCHIVE_TITLE_PATTERN.containsMatchIn(t)
    }

    fun extractEmbeddedTitleYear(title: String?): Int? {
        val t = title?.trim() ?: return null
        val parenMatches = Regex("\\((19\\d{2}|20\\d{2})\\)").findAll(t).toList()
        parenMatches.lastOrNull()?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return Regex("\\b(19\\d{2})\\b").findAll(t).lastOrNull()?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun isClassicOrArchival(item: MediaItem): Boolean {
        if (item.isArchivalClassic) return true
        if (item.contentClassification == ContentClassification.ARCHIVAL_CLASSIC) return true
        if (CLASSIC_ARCHIVE_TITLE_PATTERN.containsMatchIn(item.title)) return true
        val effectiveYear = item.releaseYear ?: extractEmbeddedTitleYear(item.title)
        if (effectiveYear != null && effectiveYear < MODERN_CUTOFF_YEAR) return true
        if (item.providerId == "internet_archive" && (effectiveYear == null || effectiveYear < MODERN_CUTOFF_YEAR)) return true
        return false
    }

    fun isEligibleForMovieCatalog(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.MOVIE) return false
        if (!item.hasDirectPlayableStream || item.resolvedAvailability != PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
            return false
        }
        if (isLivestreamOrNonMovieVideo(
                title = item.title,
                description = item.overview,
                categoryLabel = item.genres.joinToString(" "),
            )
        ) {
            return false
        }
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    fun isEligibleForModernMovieCatalog(item: MediaItem): Boolean =
        isEligibleForMovieCatalog(item) && !isClassicOrArchival(item)

    /**
     * Validates modern movie discovery items (including TMDB metadata-only theatrical releases badged UNPLAYABLE
     * alongside directly playable open cinema movies), while strictly blocking livestreams, tutorials,
     * commercial rips, and pre-2000 classics.
     */
    fun isEligibleForModernMovieDirectory(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.MOVIE) return false
        if (item.resolvedAvailability == PlaybackAvailabilityStatus.UNAVAILABLE) return false
        if (isClassicOrArchival(item)) return false
        if (isLivestreamOrNonMovieVideo(
                title = item.title,
                description = item.overview,
                categoryLabel = item.genres.joinToString(" "),
            )
        ) {
            return false
        }
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    fun isEligibleForTvSeriesCatalog(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.TV_SERIES) return false
        if (!item.hasDirectPlayableStream || item.resolvedAvailability != PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
            return false
        }
        if (isLivestreamOrNonMovieVideo(
                title = item.title,
                description = item.overview,
                categoryLabel = item.genres.joinToString(" "),
            )
        ) {
            return false
        }
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    /**
     * Allows modern metadata-only TV series directories (e.g. TMDB & TVmaze recent shows)
     * strictly badged UNPLAYABLE alongside directly playable modern series, while excluding classics.
     */
    fun isEligibleForModernTvSeriesDirectory(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.TV_SERIES) return false
        if (item.resolvedAvailability == PlaybackAvailabilityStatus.UNAVAILABLE) return false
        if (isClassicOrArchival(item)) return false
        if (isLivestreamOrNonMovieVideo(
                title = item.title,
                description = item.overview,
                categoryLabel = item.genres.joinToString(" "),
            )
        ) {
            return false
        }
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    fun isEligibleForFeaturedHero(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.MOVIE) return false
        if (!item.hasDirectPlayableStream || item.resolvedAvailability != PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
            return false
        }
        if (isClassicOrArchival(item)) return false
        if (!item.hasVerifiedBackdrop) return false
        if (isLivestreamOrNonMovieVideo(item.title, item.overview, item.genres.joinToString(" "))) return false
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    fun isEligibleForTmdbFeaturedHero(item: MediaItem): Boolean {
        if (item.mediaType != MediaType.MOVIE) return false
        if (item.resolvedAvailability == PlaybackAvailabilityStatus.UNAVAILABLE) return false
        if (isClassicOrArchival(item)) return false
        if (!item.hasVerifiedBackdrop) return false
        if (isLivestreamOrNonMovieVideo(item.title, item.overview, item.genres.joinToString(" "))) return false
        if (TitleMatchVerifier.isLikelyCommercialRip("${item.title} ${item.overview}")) return false
        return true
    }

    private const val MODERN_CUTOFF_YEAR = 2000
}

