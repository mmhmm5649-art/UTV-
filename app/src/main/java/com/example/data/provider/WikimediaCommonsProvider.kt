package com.example.data.provider

import com.example.data.remote.WikimediaCommonsApi
import com.example.data.remote.WikimediaDerivativeDto
import com.example.data.remote.WikimediaPageDto
import com.example.data.remote.WikimediaVideoInfoDto
import com.example.data.remote.stripHtmlTags
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.ExternalSubtitle
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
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

/**
 * Provider 5: Wikimedia Commons Open Video Library (https://commons.wikimedia.org)
 * Keyless MediaWiki Action API returning verified Public Domain, CC0, and CC BY / CC BY-SA
 * feature films, archival newsreels, documentaries, and Blender/open cinema mirrors.
 *
 * Every file's `extmetadata.LicenseShortName` is verified before returning either catalogue entries
 * or playable stream sources; missing, copyrighted, or non-commercial-only entries are rejected.
 */
class WikimediaCommonsProvider(
    private val api: WikimediaCommonsApi,
) : MetadataProvider, StreamingSourceAdapter {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "Wikimedia Commons"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = PROVIDER_ID,
        providerName = providerName,
        licenceName = "Public Domain / CC0 / CC BY / CC BY-SA (Per-File Verified)",
        apiTermsSummary = "Wikimedia MediaWiki Action API; strict per-file extmetadata licence allowlist",
        supportedFormats = setOf(StreamFormat.MP4, StreamFormat.WEBM),
        supportsCatalogSearch = true,
        supportsCrossProviderLookup = true,
        isUserExtension = false,
        trustTier = ProviderTrustTier.PUBLIC_DOMAIN_ARCHIVE,
        priorityOrder = 40,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == PROVIDER_ID

    suspend fun fetchOpenArchiveFilms(
        query: String = "filetype:video (film OR documentary OR animation OR cinema)",
        limit: Int = 14,
    ): List<MediaItem> = runCatching {
        val resp = api.searchVideos(search = query, limit = limit)
        resp.query?.pages.orEmpty().mapNotNull { it.toMediaItemOrNull() }
    }.getOrDefault(emptyList())

    override suspend fun search(query: String): List<MediaItem> = runCatching {
        val clean = query.replace("\"", "").trim()
        if (clean.length < 2) return emptyList()
        val resp = api.searchVideos(search = "filetype:video $clean", limit = 14)
        resp.query?.pages.orEmpty().mapNotNull { it.toMediaItemOrNull() }
    }.getOrDefault(emptyList())

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        val direct = episode?.directStreams.orEmpty().ifEmpty { mediaItem.directStreams }
        if (direct.isNotEmpty()) {
            return StreamUrlValidator.filterValidSources(direct)
        }
        val fileTitle = mediaItem.sourceIdentifier.trim()
        if (fileTitle.isBlank()) return emptyList()
        return runCatching {
            val normalizedTitle = if (fileTitle.startsWith("File:", ignoreCase = true)) fileTitle else "File:$fileTitle"
            val resp = api.getVideoByTitle(titles = normalizedTitle)
            val page = resp.query?.pages?.firstOrNull() ?: return emptyList()
            val info = page.videoinfo.firstOrNull() ?: return emptyList()
            val licence = extractVerifiedOpenLicence(info) ?: return emptyList()
            extractStreamsFromVideoInfo(page.title.orEmpty(), info, licence)
        }.getOrDefault(emptyList())
    }

    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        val targetTitle = query.episode?.let { "${query.mediaItem.title} ${it.title}".trim() }
            ?: query.mediaItem.title
        val clean = targetTitle.replace(Regex("[^A-Za-z0-9 ]"), " ").trim()
        if (clean.length < 3) return emptyList()

        return runCatching {
            val resp = api.searchVideos(search = "filetype:video \"$clean\"", limit = 6)
            val collected = mutableListOf<StreamSource>()
            resp.query?.pages.orEmpty().forEach { page ->
                val info = page.videoinfo.firstOrNull() ?: return@forEach
                val licence = extractVerifiedOpenLicence(info) ?: return@forEach
                val candidateTitle = extractDisplayTitle(page, info)
                val candidateYear = extractReleaseYear(info)
                val matches = TitleMatchVerifier.isStrictTitleMatch(
                    targetTitle = query.mediaItem.title,
                    candidateTitle = candidateTitle,
                    targetYear = query.mediaItem.releaseYear,
                    candidateYear = candidateYear,
                    targetEpisode = query.episode,
                )
                if (matches) {
                    collected += extractStreamsFromVideoInfo(page.title.orEmpty(), info, licence)
                }
            }
            StreamUrlValidator.filterValidSources(collected)
        }.getOrDefault(emptyList())
    }

    private fun WikimediaPageDto.toMediaItemOrNull(): MediaItem? {
        val pageTitle = title?.takeIf { it.isNotBlank() } ?: return null
        if (TitleMatchVerifier.isTrailerOrNonFeature(pageTitle)) return null
        val info = videoinfo.firstOrNull() ?: return null
        // Skip tiny clips shorter than 60 seconds
        val durationSec = info.duration ?: 0.0
        if (durationSec in 0.1..59.9) return null
        val licence = extractVerifiedOpenLicence(info) ?: return null
        val displayTitle = extractDisplayTitle(this, info)
        if (TitleMatchVerifier.isTrailerOrNonFeature(displayTitle)) return null

        val streams = extractStreamsFromVideoInfo(pageTitle, info, licence)
        if (streams.isEmpty()) return null

        val description = info.extmetadata?.get("ImageDescription")?.value
            ?.toString()
            .stripHtmlTags()
            .ifBlank { "Open-licence video hosted by Wikimedia Commons ($licence)." }
        val creator = info.extmetadata?.get("Artist")?.value?.toString().stripHtmlTags().take(60).ifBlank { null }
        val year = extractReleaseYear(info) ?: ContentClassificationValidator.extractEmbeddedTitleYear(displayTitle)
        val thumbUrl = (info.thumburl ?: info.url)
            ?.replace("http://", "https://")
            ?.let { StreamUrlValidator.sanitizeUrl(it) }
            ?: return null
        if (ContentClassificationValidator.isLivestreamOrNonMovieVideo(displayTitle, description)) return null
        val durationMins = if (durationSec >= 60.0) (durationSec / 60.0).toInt().coerceAtLeast(1) else null
        val isPre2000 = year != null && year < 2000

        val base = MediaItem(
            id = "wm_${pageid ?: pageTitle.hashCode()}",
            title = displayTitle,
            mediaType = MediaType.MOVIE,
            overview = description,
            releaseYear = year,
            durationMinutes = durationMins,
            rating = null,
            qualityLabel = streams.first().qualityLabel,
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = if (isPre2000) listOf("Classic Archive", "Open Cinema") else listOf("Open Cinema", "Documentary"),
            directorOrCreator = creator,
            posterArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            backdropArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = pageTitle,
            licenceLabel = licence,
            hasDirectPlayableStream = true,
            directStreams = streams,
            isArchivalClassic = isPre2000,
            contentClassification = if (isPre2000) ContentClassification.ARCHIVAL_CLASSIC else ContentClassification.DOCUMENTARY,
            isCommercialRelease = false,
        )
        return if (ContentClassificationValidator.isClassicOrArchival(base)) {
            base.copy(isArchivalClassic = true, contentClassification = ContentClassification.ARCHIVAL_CLASSIC)
        } else {
            base
        }
    }

    private fun extractStreamsFromVideoInfo(
        pageTitle: String,
        info: WikimediaVideoInfoDto,
        verifiedLicence: String,
    ): List<StreamSource> {
        if (TitleMatchVerifier.isTrailerOrNonFeature(pageTitle)) return emptyList()

        val subtitles = info.timedtext.mapNotNull { tt ->
            val src = StreamUrlValidator.sanitizeUrl(tt.src?.replace("http://", "https://")) ?: return@mapNotNull null
            val mime = when {
                src.lowercase().endsWith(".vtt") -> "text/vtt"
                src.lowercase().endsWith(".srt") -> "application/x-subrip"
                else -> return@mapNotNull null
            }
            ExternalSubtitle(
                url = src,
                languageCode = tt.lang?.take(5)?.ifBlank { "en" } ?: "en",
                label = tt.label?.takeIf { it.isNotBlank() } ?: tt.lang?.uppercase() ?: "Captions",
                mimeType = mime,
            )
        }.take(4)

        val candidates = mutableListOf<StreamSource>()

        // Prefer H.264 MP4 derivatives first, then VP9/VP8 WebM derivatives capped cleanly at 1080p
        val sortedDerivatives = info.derivatives
            .filter { deriv ->
                val src = deriv.src?.lowercase().orEmpty()
                val mime = deriv.type?.lowercase().orEmpty()
                (src.endsWith(".mp4") || mime.contains("mp4") || src.endsWith(".webm") || mime.contains("webm")) &&
                    !TitleMatchVerifier.isTrailerOrNonFeature(src)
            }
            .sortedWith(
                compareBy<WikimediaDerivativeDto> { deriv ->
                    val src = deriv.src?.lowercase().orEmpty()
                    val mime = deriv.type?.lowercase().orEmpty()
                    if (src.endsWith(".mp4") || mime.contains("mp4")) 0 else 1
                }.thenByDescending { deriv ->
                    val h = deriv.height ?: 0
                    if (h in 360..1080) h else (h / 2)
                },
            )

        sortedDerivatives.take(4).forEach { deriv ->
            val cleanUrl = StreamUrlValidator.sanitizeUrl(deriv.src?.replace("http://", "https://")) ?: return@forEach
            val mimeLower = deriv.type?.lowercase().orEmpty()
            val fmt = when {
                mimeLower.contains("mp4") || cleanUrl.lowercase().endsWith(".mp4") -> StreamFormat.MP4
                mimeLower.contains("webm") || cleanUrl.lowercase().endsWith(".webm") -> StreamFormat.WEBM
                else -> StreamUrlValidator.detectFormat(cleanUrl)
            }
            val heightLabel = deriv.height?.takeIf { it > 0 }?.let { "${it}p " } ?: ""
            candidates += StreamSource(
                url = cleanUrl,
                format = fmt,
                providerId = PROVIDER_ID,
                providerName = providerName,
                qualityLabel = "$heightLabel${fmt.label}".trim(),
                licenceLabel = verifiedLicence,
                subtitles = subtitles,
            )
        }

        // Include original uploaded file when container is MP4 or WebM
        val origUrl = StreamUrlValidator.sanitizeUrl(info.url?.replace("http://", "https://"))
        val origMime = info.mime?.lowercase().orEmpty()
        if (origUrl != null && (origMime.contains("mp4") || origMime.contains("webm") ||
                origUrl.lowercase().endsWith(".mp4") || origUrl.lowercase().endsWith(".webm"))
        ) {
            val fmt = if (origMime.contains("mp4") || origUrl.lowercase().endsWith(".mp4")) {
                StreamFormat.MP4
            } else {
                StreamFormat.WEBM
            }
            val h = info.height?.takeIf { it > 0 }?.let { "${it}p " } ?: ""
            candidates += StreamSource(
                url = origUrl,
                format = fmt,
                providerId = PROVIDER_ID,
                providerName = providerName,
                qualityLabel = "${h}Original ${fmt.label}".trim(),
                licenceLabel = verifiedLicence,
                subtitles = subtitles,
            )
        }

        return StreamUrlValidator.filterValidSources(candidates)
    }

    private fun extractDisplayTitle(page: WikimediaPageDto, info: WikimediaVideoInfoDto): String {
        val objectName = info.extmetadata?.get("ObjectName")?.value?.toString()?.stripHtmlTags()
            ?.takeIf { it.length in 3..80 }
        if (!objectName.isNullOrBlank()) return objectName
        return page.title.orEmpty()
            .removePrefix("File:")
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Wikimedia Open Video" }
    }

    private fun extractReleaseYear(info: WikimediaVideoInfoDto): Int? {
        val rawDate = info.extmetadata?.get("DateTimeOriginal")?.value?.toString() ?: return null
        return Regex("\\b(19\\d{2}|20\\d{2})\\b").find(rawDate)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    companion object {
        const val PROVIDER_ID = "wikimedia_commons"

        private val BLOCKED_LICENCE_TERMS = listOf(
            "non-commercial",
            "nc",
            "copyrighted",
            "fair use",
            "all rights reserved",
            "proprietary",
        )

        private val ALLOWED_LICENCE_TERMS = listOf(
            "public domain",
            "pd",
            "cc0",
            "cc-zero",
            "cc by",
            "cc-by",
            "no restrictions",
            "fal",
            "free art",
        )

        fun extractVerifiedOpenLicence(info: WikimediaVideoInfoDto): String? {
            val shortName = info.extmetadata?.get("LicenseShortName")?.value?.toString().stripHtmlTags()
            val usageTerms = info.extmetadata?.get("UsageTerms")?.value?.toString().stripHtmlTags()
            val combined = "$shortName $usageTerms".lowercase().trim()
            if (combined.isBlank()) return null

            if (BLOCKED_LICENCE_TERMS.any { term ->
                    if (term == "nc") Regex("\\bcc[-\\s]by[-\\s]nc\\b|-nc\\b").containsMatchIn(combined)
                    else combined.contains(term)
                }
            ) {
                return null
            }

            val isAllowed = ALLOWED_LICENCE_TERMS.any { combined.contains(it) }
            if (!isAllowed) return null
            return shortName.ifBlank { "Open Licence (Wikimedia)" }
        }
    }
}
