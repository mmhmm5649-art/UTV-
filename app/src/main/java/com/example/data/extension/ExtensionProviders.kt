package com.example.data.extension

import com.example.R
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.ExternalSubtitle
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.Season
import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import com.example.domain.provider.ContentClassificationValidator
import com.example.domain.provider.MetadataProvider
import com.example.domain.provider.PlaybackLookupQuery
import com.example.domain.provider.ProviderDescriptor
import com.example.domain.provider.ProviderTrustTier
import com.example.domain.provider.StreamUrlValidator
import com.example.domain.provider.StreamingSourceAdapter
import com.example.domain.provider.TitleMatchVerifier
import java.util.Locale

/**
 * Modular capability interface exposed by every UTV Extension Provider.
 */
interface UtvExtensionProviderContract : MetadataProvider, StreamingSourceAdapter {
    val extensionId: String
    val manifest: UtvExtensionManifest
    val capabilities: Set<ExtensionCapability>

    fun supportsCapability(capability: ExtensionCapability): Boolean = capability in capabilities

    suspend fun discoverMovies(languageFilter: AudioLanguage? = null): List<MediaItem>
    suspend fun discoverTvSeries(languageFilter: AudioLanguage? = null): List<MediaItem>
    suspend fun fetchMovieDetails(mediaItem: MediaItem): MediaItem
    suspend fun fetchEpisodeDetails(mediaItem: MediaItem, seasonNumber: Int, episodeNumber: Int): Episode?
}

/**
 * Public-Domain & Open-Content Provider Integration Interface for legitimate open catalogues
 * (Blender Studio CC BY, Wikimedia Commons, NASA, Internet Archive open collections).
 */
interface PublicDomainExtensionProvider : UtvExtensionProviderContract {
    val openLicenseSummary: String
}

/**
 * Isolated Catalogue Provider for a validated UTV Declarative Extension Manifest.
 * - Converts declarative `catalog_items` into UTV [MediaItem] instances.
 * - Never marks an item as dubbed (`isDubbed = true`) unless `is_dubbed_verified == true` AND
 *   `verified_audio_languages` explicitly includes the target language alongside a distinct original language.
 * - DEMO extensions (`manifest.isDemo == true`) are strictly capped at `METADATA_ONLY` (`hasDirectPlayableStream = false`)
 *   and never emit playable streams.
 */
class ExtensionCatalogProvider(
    val manifest: UtvExtensionManifest,
) {
    fun getCatalogItems(): List<MediaItem> {
        return manifest.catalogItems.mapNotNull { dto ->
            dto.toMediaItem(manifest)
        }
    }

    fun discoverMovies(languageFilter: AudioLanguage? = null): List<MediaItem> {
        return getCatalogItems()
            .filter { it.mediaType == MediaType.MOVIE }
            .filter { item ->
                languageFilter == null || item.primaryLanguage == languageFilter || item.hasVerifiedAudioLanguage(languageFilter)
            }
    }

    fun discoverTvSeries(languageFilter: AudioLanguage? = null): List<MediaItem> {
        return getCatalogItems()
            .filter { it.mediaType == MediaType.TV_SERIES }
            .filter { item ->
                languageFilter == null || item.primaryLanguage == languageFilter || item.hasVerifiedAudioLanguage(languageFilter)
            }
    }

    fun search(query: String): List<MediaItem> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        return getCatalogItems().filter { item ->
            item.title.contains(clean, ignoreCase = true) ||
                item.overview.contains(clean, ignoreCase = true) ||
                item.genres.any { it.contains(clean, ignoreCase = true) }
        }
    }

    private fun ExtensionCatalogItemDto.toMediaItem(manifest: UtvExtensionManifest): MediaItem? {
        val rawTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!manifest.isDemo && ContentClassificationValidator.isLivestreamOrNonMovieVideo(rawTitle, overview)) {
            return null
        }

        val itemId = id?.trim()?.takeIf { it.isNotEmpty() }
            ?: "${manifest.id}_${TitleMatchVerifier.normalizeTitle(rawTitle).replace(' ', '_')}"

        val resolvedType = when (mediaType?.trim()?.uppercase(Locale.US)) {
            "TV_SERIES", "TV", "SERIES" -> MediaType.TV_SERIES
            else -> MediaType.MOVIE
        }

        val primaryLang = parseAudioLanguage(primaryLanguage)
        val verifiedAudioCodes = verifiedAudioLanguages.orEmpty()
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        val verifiedSubtitleCodes = verifiedSubtitleLanguages.orEmpty()
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }

        val validStreams = if (manifest.isDemo) {
            emptyList() // DEMO extensions never expose playable video streams
        } else {
            streams.orEmpty().mapNotNull { it.toStreamSource(manifest) }
        }

        val parsedEpisodes = episodes.orEmpty().mapIndexedNotNull { idx, epDto ->
            val epTitle = epDto.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Episode ${idx + 1}"
            val epStreams = if (manifest.isDemo) {
                emptyList()
            } else {
                epDto.streams.orEmpty().mapNotNull { it.toStreamSource(manifest) }
            }
            val stillArt = epDto.stillUrl?.takeIf { StreamUrlValidator.isValidPlayableUrl(it) }?.let {
                ArtworkSource.RemoteUrl(it, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
            }
            Episode(
                id = epDto.id?.takeIf { it.isNotBlank() } ?: "${itemId}_s${epDto.seasonNumber ?: 1}_e${epDto.episodeNumber ?: (idx + 1)}",
                seriesId = itemId,
                seasonNumber = epDto.seasonNumber ?: 1,
                episodeNumber = epDto.episodeNumber ?: (idx + 1),
                title = epTitle,
                overview = epDto.overview?.trim().orEmpty().ifBlank { "Authorized extension episode." },
                runtimeMinutes = epDto.runtimeMinutes,
                thumbnail = stillArt,
                providerId = manifest.id,
                sourceIdentifier = itemId,
                directStreams = epStreams,
            )
        }

        val seasons = if (parsedEpisodes.isNotEmpty()) {
            parsedEpisodes.groupBy { it.seasonNumber }.entries
                .sortedBy { it.key }
                .map { (seasonNum, eps) ->
                    Season(
                        seasonNumber = seasonNum,
                        title = "Season $seasonNum",
                        episodes = eps.sortedBy { it.episodeNumber },
                    )
                }
        } else {
            emptyList()
        }

        val hasPlayableStream = !manifest.isDemo &&
            ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION in manifest.capabilities &&
            (validStreams.isNotEmpty() || parsedEpisodes.any { it.directStreams.isNotEmpty() })

        // Dubbed honesty: only label as dubbed when is_dubbed_verified is true AND verified audio tracks exist
        val verifiedAudioEnums = verifiedAudioCodes.mapNotNull { code ->
            when (code) {
                "tel", "te", "telugu" -> AudioLanguage.TELUGU
                "hin", "hi", "hindi" -> AudioLanguage.HINDI
                "eng", "en", "english" -> AudioLanguage.ENGLISH
                "tam", "ta", "tamil" -> AudioLanguage.TAMIL
                "mal", "ml", "malayalam" -> AudioLanguage.MALAYALAM
                "kan", "kn", "kannada" -> AudioLanguage.KANNADA
                else -> null
            }
        }.toSet()
        val nonPrimaryDubbedLanguages = verifiedAudioEnums - primaryLang
        val honestIsDubbed = isDubbedVerified == true && hasPlayableStream && nonPrimaryDubbedLanguages.isNotEmpty()

        val posterArt = posterUrl?.takeIf { StreamUrlValidator.isValidPlayableUrl(it) }?.let {
            ArtworkSource.RemoteUrl(it, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
        } ?: ArtworkSource.LocalDrawable(R.drawable.img_hero_obsidian_horizon_1796727327870)

        val backdropArt = backdropUrl?.takeIf { StreamUrlValidator.isValidPlayableUrl(it) }?.let {
            ArtworkSource.RemoteUrl(it, fallbackRes = R.drawable.img_hero_obsidian_horizon_1796727327870)
        } ?: posterArt

        return MediaItem(
            id = itemId,
            title = if (manifest.isDemo && !rawTitle.startsWith("[DEMO]")) "[DEMO] $rawTitle" else rawTitle,
            mediaType = resolvedType,
            overview = overview?.trim().orEmpty().ifBlank { manifest.description },
            releaseYear = releaseYear,
            durationMinutes = durationMinutes,
            rating = null,
            qualityLabel = if (manifest.isDemo) "DEMO METADATA" else (validStreams.firstOrNull()?.qualityLabel ?: "HD"),
            primaryLanguage = primaryLang,
            genres = genres.orEmpty().ifEmpty { listOf("Open Cinema") },
            posterArtwork = posterArt,
            backdropArtwork = backdropArt,
            providerId = manifest.id,
            providerName = if (manifest.isDemo) "DEMO • ${manifest.providerName}" else manifest.providerName,
            sourceIdentifier = tmdbId?.let { "tmdb:$it" } ?: itemId,
            licenceLabel = licenseLabel?.takeIf { it.isNotBlank() } ?: "${manifest.licenseSpdx} (${manifest.providerName})",
            hasDirectPlayableStream = hasPlayableStream,
            directStreams = validStreams,
            seasons = seasons,
            isDubbed = honestIsDubbed,
            dubbedLanguages = if (honestIsDubbed) nonPrimaryDubbedLanguages else emptySet(),
            availableAudioLanguages = if (hasPlayableStream) verifiedAudioCodes else emptyList(),
            availableSubtitleLanguages = verifiedSubtitleCodes,
            availabilityStatus = if (hasPlayableStream) {
                PlaybackAvailabilityStatus.DIRECT_PLAYABLE
            } else {
                PlaybackAvailabilityStatus.METADATA_ONLY
            },
            contentClassification = if (resolvedType == MediaType.TV_SERIES) {
                ContentClassification.TV_SERIES
            } else {
                ContentClassification.FEATURE_FILM
            },
        )
    }

    companion object {
        fun parseAudioLanguage(raw: String?): AudioLanguage {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "tel", "te", "telugu" -> AudioLanguage.TELUGU
                "hin", "hi", "hindi" -> AudioLanguage.HINDI
                "tam", "ta", "tamil" -> AudioLanguage.TAMIL
                "mal", "ml", "malayalam" -> AudioLanguage.MALAYALAM
                "kan", "kn", "kannada" -> AudioLanguage.KANNADA
                else -> AudioLanguage.ENGLISH
            }
        }
    }
}

/**
 * Isolated Playback Source Resolver for a validated UTV Declarative Extension Manifest.
 * - Supports authorized HTTPS HLS (.m3u8), MPEG-DASH (.mpd), and MP4/WebM streams.
 * - Filters out expired streams (`expires_at_epoch_sec` in the past).
 * - Filters out unsupported formats or non-HTTPS URLs.
 * - Passes declared HTTP headers securely when authorized.
 * - Never fabricates streams for DEMO or metadata-only extensions.
 */
class ExtensionPlaybackResolver(
    override val manifest: UtvExtensionManifest,
    private val catalogProvider: ExtensionCatalogProvider = ExtensionCatalogProvider(manifest),
) : UtvExtensionProviderContract, PublicDomainExtensionProvider {

    override val extensionId: String = manifest.id
    override val providerId: String = manifest.id
    override val providerName: String = manifest.providerName
    override val capabilities: Set<ExtensionCapability> = manifest.capabilities
    override val openLicenseSummary: String = "${manifest.licenseSpdx} • ${manifest.authorizationType}"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = manifest.id,
        providerName = if (manifest.isDemo) "DEMO • ${manifest.providerName}" else manifest.providerName,
        licenceName = "${manifest.licenseSpdx} (${manifest.githubRepositoryUrl})",
        apiTermsSummary = manifest.description,
        supportedFormats = manifest.supportedStreamFormats,
        supportsCatalogSearch = ExtensionCapability.SEARCH in manifest.capabilities,
        supportsCrossProviderLookup = !manifest.isDemo &&
            ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION in manifest.capabilities,
        isUserExtension = !manifest.isBuiltIn,
        trustTier = if (manifest.isBuiltIn) {
            ProviderTrustTier.FIRST_PARTY_OPEN
        } else {
            ProviderTrustTier.REGISTERED_EXTENSION
        },
        priorityOrder = if (manifest.isBuiltIn) 18 else 65,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == manifest.id

    override suspend fun discoverMovies(languageFilter: AudioLanguage?): List<MediaItem> {
        if (!supportsCapability(ExtensionCapability.MOVIE_DISCOVERY)) return emptyList()
        return catalogProvider.discoverMovies(languageFilter)
    }

    override suspend fun discoverTvSeries(languageFilter: AudioLanguage?): List<MediaItem> {
        if (!supportsCapability(ExtensionCapability.TV_SERIES_DISCOVERY)) return emptyList()
        return catalogProvider.discoverTvSeries(languageFilter)
    }

    override suspend fun search(query: String): List<MediaItem> {
        if (!supportsCapability(ExtensionCapability.SEARCH)) return emptyList()
        return catalogProvider.search(query)
    }

    override suspend fun fetchMovieDetails(mediaItem: MediaItem): MediaItem = mediaItem

    override suspend fun fetchEpisodeDetails(
        mediaItem: MediaItem,
        seasonNumber: Int,
        episodeNumber: Int,
    ): Episode? {
        return mediaItem.seasons
            .firstOrNull { it.seasonNumber == seasonNumber }
            ?.episodes
            ?.firstOrNull { it.episodeNumber == episodeNumber }
    }

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        if (manifest.isDemo || !supportsCapability(ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION)) {
            return emptyList()
        }
        val rawCandidates = episode?.directStreams?.takeIf { it.isNotEmpty() }
            ?: mediaItem.directStreams.takeIf { it.isNotEmpty() }
            ?: catalogProvider.getCatalogItems()
                .firstOrNull { it.id == mediaItem.id }
                ?.let { item ->
                    if (episode != null) {
                        item.seasons.flatMap { it.episodes }
                            .firstOrNull { it.seasonNumber == episode.seasonNumber && it.episodeNumber == episode.episodeNumber }
                            ?.directStreams
                    } else {
                        item.directStreams
                    }
                }
                .orEmpty()

        return StreamUrlValidator.filterValidSources(rawCandidates)
    }

    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        if (manifest.isDemo || !supportsCapability(ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION)) {
            return emptyList()
        }
        val target = query.mediaItem
        val match = catalogProvider.getCatalogItems().firstOrNull { candidate ->
            // Match either by explicit TMDB ID or strict verified title + release year
            val sameTmdbId = target.sourceIdentifier.isNotBlank() &&
                candidate.sourceIdentifier == "tmdb:${target.sourceIdentifier}"
            sameTmdbId || TitleMatchVerifier.isStrictTitleMatch(
                targetTitle = target.title,
                candidateTitle = candidate.title,
                targetYear = target.releaseYear,
                candidateYear = candidate.releaseYear,
                targetEpisode = query.episode,
            )
        } ?: return emptyList()

        return resolveStreams(match, query.episode)
    }
}

internal fun ExtensionStreamDto.toStreamSource(manifest: UtvExtensionManifest): StreamSource? {
    val cleanUrl = StreamUrlValidator.sanitizeUrl(url) ?: return null
    if (!StreamUrlValidator.isValidPlayableUrl(cleanUrl)) return null

    // Reject expired stream tokens
    val nowEpochSec = System.currentTimeMillis() / 1000L
    if (expiresAtEpochSec != null && expiresAtEpochSec > 0L && expiresAtEpochSec < nowEpochSec) {
        return null
    }

    val detectedFormat = StreamUrlValidator.detectFormat(cleanUrl, format)
    if (detectedFormat !in setOf(StreamFormat.HLS, StreamFormat.DASH, StreamFormat.MP4, StreamFormat.WEBM, StreamFormat.MKV)) {
        return null
    }

    val mergedHeaders = (manifest.requiredHeaders + headers.orEmpty())
        .filterKeys { key ->
            val lower = key.lowercase(Locale.US)
            lower in setOf("user-agent", "referer", "origin", "accept", "accept-language", "authorization", "x-extension-client")
        }

    val cleanSubtitles = subtitles.orEmpty().mapNotNull { sub ->
        val subUrl = StreamUrlValidator.sanitizeUrl(sub.url) ?: return@mapNotNull null
        if (!StreamUrlValidator.isValidPlayableUrl(subUrl)) return@mapNotNull null
        ExternalSubtitle(
            url = subUrl,
            languageCode = sub.languageCode?.trim().orEmpty().ifBlank { "eng" },
            label = sub.label?.trim().orEmpty().ifBlank { "Subtitle" },
            mimeType = sub.mimeType?.trim().orEmpty().ifBlank { "text/vtt" },
        )
    }

    return StreamSource(
        url = cleanUrl,
        format = detectedFormat,
        providerId = manifest.id,
        providerName = manifest.providerName,
        qualityLabel = qualityLabel?.trim().orEmpty().ifBlank { detectedFormat.label },
        licenceLabel = licenseLabel?.trim().orEmpty().ifBlank { "${manifest.licenseSpdx} (${manifest.providerName})" },
        subtitles = cleanSubtitles,
        httpHeaders = mergedHeaders,
    )
}
