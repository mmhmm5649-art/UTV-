package com.example.data.provider

import com.example.data.remote.PeerTubeApi
import com.example.data.remote.PeerTubeVideoDetailDto
import com.example.data.remote.PeerTubeVideoSummaryDto
import com.example.data.remote.stripHtmlTags
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.ExternalSubtitle
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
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
import com.example.player.PlaybackLanguageManager
import java.net.URI

/**
 * Modern Creative Commons & Open-Cinema Streaming Adapter backed by:
 * 1. Blender Studio official PeerTube instance (https://video.blender.org) — Films category ONLY
 * 2. Federated PeerTube SepiaSearch (https://sepiasearch.org) — Films category ONLY
 *
 * Strictly enforces:
 * - Excludes ALL livestreams, podcasts, Blender Today/Tomorrow talks, studio logs, tutorials,
 *   breakdowns, workshops, trailers, and developer videos via [ContentClassificationValidator].
 * - CC / Public Domain open-licence allowlist ONLY
 * - Commercial piracy-rip keyword filtering ([TitleMatchVerifier.isLikelyCommercialRip])
 * - Minimum duration >= 120 seconds
 * - Real HTTPS HLS (.m3u8) + 1080p/720p MP4 + VTT captions resolution via instance API.
 */
class ModernOpenCinemaProvider(
    private val blenderApi: PeerTubeApi,
    private val sepiaApi: PeerTubeApi,
) : MetadataProvider, StreamingSourceAdapter {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "Open Cinema (PeerTube)"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = PROVIDER_ID,
        providerName = providerName,
        licenceName = "Creative Commons (CC0 / CC BY / CC BY-SA)",
        apiTermsSummary = "Blender Studio & federated PeerTube Films-only HLS/MP4 API; livestream & tutorial filtered",
        supportedFormats = setOf(StreamFormat.HLS, StreamFormat.MP4),
        supportsCatalogSearch = true,
        supportsCrossProviderLookup = true,
        isUserExtension = false,
        trustTier = ProviderTrustTier.MODERN_OPEN_STREAM,
        priorityOrder = 12,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == PROVIDER_ID

    suspend fun fetchModernOpenFilms(limit: Int = 18): List<MediaItem> {
        // Query Blender Studio's official blender_open_movies channel first (with fallback to category 2 = Films)
        val blenderFilms = runCatching {
            val channelData = blenderApi.getChannelVideos(
                channelHandle = "blender_open_movies",
                count = 30,
                sort = "-publishedAt",
            ).data
            val summaries = channelData.ifEmpty {
                blenderApi.getVideos(
                    count = 30,
                    sort = "-publishedAt",
                    categoryOneOf = PEERTUBE_CATEGORY_FILMS,
                ).data
            }
            summaries.mapNotNull { summary ->
                summary.toMediaItemOrNull(
                    fallbackHost = "video.blender.org",
                    trustStudioChannel = true,
                    minDurationSec = 120,
                )
            }
        }.getOrDefault(emptyList())

        val sepiaFilms = runCatching {
            sepiaApi.searchVideos(
                search = "short film cinema animation",
                categoryOneOf = PEERTUBE_CATEGORY_FILMS,
                startDate = MODERN_START_DATE_ISO,
                count = 18,
                sort = "-publishedAt",
            ).data.mapNotNull { summary ->
                summary.toMediaItemOrNull(
                    fallbackHost = null,
                    trustStudioChannel = false,
                    minDurationSec = 180,
                )
            }
        }.getOrDefault(emptyList())

        return (blenderFilms + sepiaFilms)
            .filterNot { ContentClassificationValidator.isClassicOrArchival(it) }
            .distinctBy { it.id }
            .sortedByDescending { it.releaseDateIso ?: it.releaseYear?.toString().orEmpty() }
            .take(limit)
    }

    suspend fun fetchModernRegionalFilms(
        languageIso1: String,
        searchKeyword: String,
        limit: Int = 10,
    ): List<MediaItem> = runCatching {
        sepiaApi.searchVideos(
            search = searchKeyword,
            categoryOneOf = PEERTUBE_CATEGORY_FILMS,
            startDate = MODERN_START_DATE_ISO,
            languageOneOf = languageIso1,
            count = limit,
            sort = "-publishedAt",
        ).data.mapNotNull { summary ->
            summary.toMediaItemOrNull(
                fallbackHost = null,
                trustStudioChannel = false,
                minDurationSec = 120,
            )
        }.filterNot { ContentClassificationValidator.isClassicOrArchival(it) }
    }.getOrDefault(emptyList())

    override suspend fun search(query: String): List<MediaItem> = runCatching {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        sepiaApi.searchVideos(
            search = clean,
            categoryOneOf = PEERTUBE_CATEGORY_FILMS,
            count = 14,
            sort = "-publishedAt",
        ).data.mapNotNull { summary ->
            summary.toMediaItemOrNull(
                fallbackHost = null,
                trustStudioChannel = false,
                minDurationSec = 120,
            )
        }
    }.getOrDefault(emptyList())

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        val direct = StreamUrlValidator.filterValidSources(
            episode?.directStreams.orEmpty().ifEmpty { mediaItem.directStreams },
        )
        if (direct.isNotEmpty()) return direct

        val parsed = parseSourceIdentifier(episode?.sourceIdentifier ?: mediaItem.sourceIdentifier)
            ?: return emptyList()
        val (host, uuid) = parsed

        return runCatching {
            val detail = blenderApi.getVideoDetailsByUrl("https://$host/api/v1/videos/$uuid")
            val trustStudio = host.equals("video.blender.org", ignoreCase = true)
            if (!isAllowedOpenLicence(detail.licence?.label, host, trustStudioChannel = trustStudio)) {
                return emptyList()
            }
            if (TitleMatchVerifier.isLikelyCommercialRip(detail.name) ||
                ContentClassificationValidator.isLivestreamOrNonMovieVideo(
                    title = detail.name,
                    description = detail.description,
                )
            ) {
                return emptyList()
            }
            val captions = runCatching {
                blenderApi.getVideoCaptionsByUrl("https://$host/api/v1/videos/$uuid/captions")
                    .data
                    .mapNotNull { cap ->
                        val path = cap.captionPath?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val fullUrl = toAbsoluteHttpsUrl(host, path) ?: return@mapNotNull null
                        val lang = cap.language?.id?.takeIf { it.isNotBlank() } ?: "en"
                        ExternalSubtitle(
                            url = fullUrl,
                            languageCode = lang,
                            label = cap.language?.label ?: lang.uppercase(),
                            mimeType = if (fullUrl.lowercase().endsWith(".srt")) "application/x-subrip" else "text/vtt",
                        )
                    }
            }.getOrDefault(emptyList())

            extractStreamsFromDetail(
                detail = detail,
                host = host,
                subtitles = captions,
                fallbackLicence = mediaItem.licenceLabel,
            )
        }.getOrDefault(emptyList())
    }

    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        if (query.episode != null) return emptyList()
        val clean = query.mediaItem.title.replace(Regex("[^A-Za-z0-9 ]"), " ").trim()
        if (clean.length < 3) return emptyList()
        return runCatching {
            val candidates = search(clean)
            val match = candidates.firstOrNull { candidate ->
                TitleMatchVerifier.isStrictTitleMatch(
                    targetTitle = query.mediaItem.title,
                    candidateTitle = candidate.title,
                    targetYear = query.mediaItem.releaseYear,
                    candidateYear = candidate.releaseYear,
                )
            } ?: return emptyList()
            resolveStreams(match, null)
        }.getOrDefault(emptyList())
    }

    internal fun PeerTubeVideoSummaryDto.toMediaItemOrNull(
        fallbackHost: String?,
        trustStudioChannel: Boolean,
        minDurationSec: Int,
    ): MediaItem? {
        val videoUuid = uuid?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val title = name?.trim()?.stripHtmlTags()?.takeIf { it.isNotBlank() } ?: return null
        if (nsfw == true || isLive == true) return null
        val durSec = duration ?: 0
        if (durSec < minDurationSec) return null
        if (TitleMatchVerifier.isLikelyCommercialRip("$title ${description.orEmpty()}")) return null
        if (ContentClassificationValidator.isLivestreamOrNonMovieVideo(
                title = title,
                description = description,
                categoryLabel = category?.label,
                isLive = isLive == true,
            )
        ) {
            return null
        }

        val host = extractHost(embedUrl ?: url) ?: fallbackHost ?: return null
        val licenceLabel = licence?.label?.trim().orEmpty()
        if (!isAllowedOpenLicence(licenceLabel, host, trustStudioChannel)) return null

        val thumbRaw = previewPath ?: thumbnailPath ?: return null
        val thumbUrl = toAbsoluteHttpsUrl(host, thumbRaw) ?: return null
        val langIso1 = language?.id?.lowercase()?.trim()
        val primaryLang = when (langIso1?.take(2)) {
            "te" -> AudioLanguage.TELUGU
            "hi" -> AudioLanguage.HINDI
            "ta" -> AudioLanguage.TAMIL
            "ml" -> AudioLanguage.MALAYALAM
            "kn" -> AudioLanguage.KANNADA
            else -> AudioLanguage.ENGLISH
        }
        val audioCodes = listOfNotNull(
            langIso1?.let { PlaybackLanguageManager.normalizeToIso639_2(it) },
        ).ifEmpty { listOf(primaryLang.iso639_2) }.distinct()

        val pubDate = publishedAt?.take(10)
        val embeddedTitleYear = ContentClassificationValidator.extractEmbeddedTitleYear(title)
        val year = embeddedTitleYear ?: pubDate?.take(4)?.toIntOrNull()
        val displayProvider = if (host.equals("video.blender.org", ignoreCase = true)) {
            "Blender Open Movies (HLS)"
        } else {
            "Open Cinema (${host.substringBefore('.')})"
        }
        val safeLicence = if (licenceLabel.isBlank() || licenceLabel.equals("Unknown", ignoreCase = true)) {
            "Blender Open Movie Project"
        } else {
            "Creative Commons ($licenceLabel)"
        }
        val durationMins = (durSec / 60).coerceAtLeast(1)
        val provisionalClass = if (durationMins >= 45) {
            ContentClassification.FEATURE_FILM
        } else {
            ContentClassification.PUBLIC_DOMAIN_SHORT
        }
        val preliminaryItem = MediaItem(
            id = "pt_${host.replace('.', '_')}_$videoUuid",
            title = title,
            mediaType = MediaType.MOVIE,
            overview = description?.stripHtmlTags()?.takeIf { it.isNotBlank() }
                ?: "Open-licence short film streamed directly in UTV via $displayProvider ($safeLicence).",
            releaseYear = year,
            durationMinutes = durationMins,
            rating = null,
            qualityLabel = "1080p HLS / MP4",
            primaryLanguage = primaryLang,
            genres = listOfNotNull(category?.label?.takeIf { it.isNotBlank() }, "Open Cinema").distinct().take(3),
            directorOrCreator = channel?.displayName ?: account?.displayName ?: "Blender Studio",
            posterArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            backdropArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            providerId = PROVIDER_ID,
            providerName = displayProvider,
            sourceIdentifier = "$host|$videoUuid",
            licenceLabel = safeLicence,
            hasDirectPlayableStream = true,
            availableAudioLanguages = audioCodes,
            releaseDateIso = if (embeddedTitleYear != null && embeddedTitleYear < 2000) embeddedTitleYear.toString() else pubDate,
            availabilityStatus = PlaybackAvailabilityStatus.DIRECT_PLAYABLE,
            isArchivalClassic = (year != null && year < 2000),
            contentClassification = provisionalClass,
            isCommercialRelease = false,
        )
        val isClassic = ContentClassificationValidator.isClassicOrArchival(preliminaryItem)
        return if (isClassic) {
            preliminaryItem.copy(
                isArchivalClassic = true,
                contentClassification = ContentClassification.ARCHIVAL_CLASSIC,
            )
        } else {
            preliminaryItem
        }
    }

    private fun extractStreamsFromDetail(
        detail: PeerTubeVideoDetailDto,
        host: String,
        subtitles: List<ExternalSubtitle>,
        fallbackLicence: String,
    ): List<StreamSource> {
        val sources = mutableListOf<StreamSource>()

        detail.streamingPlaylists.forEach { playlist ->
            val playlistUrl = StreamUrlValidator.sanitizeUrl(playlist.playlistUrl)
            if (playlistUrl != null) {
                sources += StreamSource(
                    url = playlistUrl,
                    format = StreamFormat.HLS,
                    providerId = PROVIDER_ID,
                    providerName = if (host.contains("blender")) "Blender Studio HLS" else "PeerTube Open HLS",
                    qualityLabel = "Adaptive HLS",
                    licenceLabel = fallbackLicence,
                    subtitles = subtitles,
                )
            }
            playlist.files.forEach { file ->
                val url = StreamUrlValidator.sanitizeUrl(file.fileUrl ?: file.fileDownloadUrl) ?: return@forEach
                val res = file.resolution?.label?.takeIf { it.isNotBlank() } ?: "HD"
                sources += StreamSource(
                    url = url,
                    format = StreamUrlValidator.detectFormat(url),
                    providerId = "${PROVIDER_ID}_mp4",
                    providerName = "$providerName ($res)",
                    qualityLabel = "$res MP4",
                    licenceLabel = fallbackLicence,
                    subtitles = subtitles,
                )
            }
        }

        detail.files
            .sortedByDescending { file ->
                val h = file.resolution?.id ?: 0
                if (h in 480..1080) h else (h / 2)
            }
            .take(3)
            .forEach { file ->
                val url = StreamUrlValidator.sanitizeUrl(file.fileUrl ?: file.fileDownloadUrl) ?: return@forEach
                val res = file.resolution?.label?.takeIf { it.isNotBlank() } ?: "HD"
                sources += StreamSource(
                    url = url,
                    format = StreamUrlValidator.detectFormat(url),
                    providerId = "${PROVIDER_ID}_direct",
                    providerName = "$providerName ($res)",
                    qualityLabel = "$res MP4",
                    licenceLabel = fallbackLicence,
                    subtitles = subtitles,
                )
            }

        return StreamUrlValidator.filterValidSources(sources)
    }

    private fun parseSourceIdentifier(sourceIdentifier: String): Pair<String, String>? {
        val parts = sourceIdentifier.split('|')
        if (parts.size != 2) return null
        val host = parts[0].trim()
        val uuid = parts[1].trim()
        if (host.isBlank() || uuid.isBlank()) return null
        return host to uuid
    }

    private fun extractHost(url: String?): String? {
        val raw = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { URI(raw).host?.lowercase()?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun toAbsoluteHttpsUrl(host: String, pathOrUrl: String): String? {
        val candidate = when {
            pathOrUrl.startsWith("https://", ignoreCase = true) -> pathOrUrl
            pathOrUrl.startsWith("http://", ignoreCase = true) -> pathOrUrl.replace("http://", "https://")
            pathOrUrl.startsWith("/") -> "https://$host$pathOrUrl"
            else -> "https://$host/$pathOrUrl"
        }
        return StreamUrlValidator.sanitizeUrl(candidate)
    }

    private fun isAllowedOpenLicence(
        licenceLabel: String?,
        host: String,
        trustStudioChannel: Boolean = false,
    ): Boolean {
        val label = licenceLabel?.lowercase()?.trim().orEmpty()
        if (trustStudioChannel && host.equals("video.blender.org", ignoreCase = true)) {
            return label.isBlank() || label == "unknown" || ALLOWED_LICENCES.any { label.contains(it) }
        }
        if (label.isBlank() || label == "unknown") return false
        if (label.contains("non commercial") || label.contains("non-commercial")) return false
        return ALLOWED_LICENCES.any { label.contains(it) }
    }

    companion object {
        const val PROVIDER_ID = "modern_open_cinema"
        private const val PEERTUBE_CATEGORY_FILMS = 2
        private const val MODERN_START_DATE_ISO = "2020-01-01T00:00:00Z"

        private val ALLOWED_LICENCES = listOf(
            "public domain",
            "cc0",
            "free of known copyright",
            "attribution",
        )
    }
}
