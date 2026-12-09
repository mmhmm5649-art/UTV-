package com.example.data.provider

import com.example.data.remote.ArchiveDocDto
import com.example.data.remote.ArchiveFileDto
import com.example.data.remote.InternetArchiveApi
import com.example.data.remote.NasaVideoApi
import com.example.data.remote.TvMazeApi
import com.example.data.remote.TvMazeShowDto
import com.example.data.remote.asCleanString
import com.example.data.remote.asCleanStringList
import com.example.data.remote.stripHtmlTags
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentClassification
import com.example.domain.model.Episode
import com.example.domain.model.ExternalSubtitle
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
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
import com.example.domain.provider.StreamingSourceProvider
import com.example.domain.provider.TitleMatchVerifier
import java.net.URLEncoder

/**
 * Provider 1: Internet Archive (https://archive.org)
 * Public domain & open-licence feature films, Telugu/Hindi/English cinema, and Classic TV episodes.
 * Resolves real HTTPS .m3u8 (HLS) & .mp4 video streams and .vtt/.srt subtitles directly from metadata.
 */
class InternetArchiveProvider(
    private val api: InternetArchiveApi,
) : MetadataProvider, StreamingSourceAdapter {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "Internet Archive"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = PROVIDER_ID,
        providerName = providerName,
        licenceName = "Public Domain & Creative Commons (Archive.org)",
        apiTermsSummary = "Archive.org open JSON API; excludes access-restricted & dark items",
        supportedFormats = setOf(StreamFormat.MP4, StreamFormat.HLS),
        supportsCatalogSearch = true,
        supportsCrossProviderLookup = true,
        isUserExtension = false,
        trustTier = ProviderTrustTier.PUBLIC_DOMAIN_ARCHIVE,
        priorityOrder = 20,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == PROVIDER_ID

    suspend fun fetchFeatureFilms(
        sort: String = "downloads desc",
        rows: Int = 18,
    ): List<MediaItem> = runCatching {
        val resp = api.searchItems(
            query = "collection:(feature_films) AND mediatype:(movies) AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
            sort = sort,
            rows = rows,
        )
        resp.response?.docs.orEmpty().mapNotNull { doc ->
            doc.toMediaItem(MediaType.MOVIE, AudioLanguage.ENGLISH)
        }
    }.getOrDefault(emptyList())

    suspend fun fetchLanguageMovies(
        language: AudioLanguage,
        rows: Int = 16,
        dubbedOnly: Boolean = false,
        sort: String = "downloads desc",
    ): List<MediaItem> = runCatching {
        val langClause = when (language) {
            AudioLanguage.TELUGU -> "(language:(telugu OR tel) OR subject:(telugu) OR title:(telugu))"
            AudioLanguage.HINDI -> "(language:(hindi OR hin) OR subject:(hindi) OR title:(hindi))"
            AudioLanguage.TAMIL -> "(language:(tamil OR tam) OR subject:(tamil) OR title:(tamil))"
            AudioLanguage.MALAYALAM -> "(language:(malayalam OR mal) OR subject:(malayalam) OR title:(malayalam))"
            AudioLanguage.KANNADA -> "(language:(kannada OR kan) OR subject:(kannada) OR title:(kannada))"
            AudioLanguage.ENGLISH,
            AudioLanguage.MULTI,
            -> "collection:(feature_films OR film_noir OR sci_fi_horror) AND language:(eng OR english)"
        }
        val dubbedClause = if (dubbedOnly) {
            " AND (subject:(dubbed) OR title:(dubbed) OR description:(dubbed))"
        } else {
            ""
        }
        val clipExclusion = " AND -subject:(capcut OR template OR templates OR ringtone OR tiktok) AND -title:(capcut OR template OR templates OR status OR jukebox OR \"comedy scenes\" OR \"comedy videos\")"
        val baseQuery = "mediatype:(movies) AND $langClause$dubbedClause$clipExclusion AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true"
        val licensedDocs = if (!dubbedOnly && (language == AudioLanguage.TELUGU || language == AudioLanguage.HINDI)) {
            runCatching {
                api.searchItems(
                    query = "$baseQuery AND licenseurl:(*publicdomain* OR *creativecommons*)",
                    sort = sort,
                    rows = (rows / 2).coerceAtLeast(6),
                ).response?.docs.orEmpty()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val generalDocs = api.searchItems(query = baseQuery, sort = sort, rows = rows).response?.docs.orEmpty()
        (licensedDocs + generalDocs)
            .distinctBy { it.identifier }
            .mapNotNull { doc ->
                doc.toMediaItem(MediaType.MOVIE, language).let { item ->
                    if (item != null && dubbedOnly && !item.isDubbed) {
                        item.copy(
                            isDubbed = true,
                            dubbedLanguages = item.dubbedLanguages + language,
                        )
                    } else {
                        item
                    }
                }
            }
    }.getOrDefault(emptyList())

    suspend fun fetchClassicTvSeries(
        rows: Int = 16,
        sort: String = "downloads desc",
    ): List<MediaItem> = runCatching {
        val resp = api.searchItems(
            query = "collection:(classic_tv) AND mediatype:(movies) AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
            sort = sort,
            rows = rows,
        )
        resp.response?.docs.orEmpty().mapNotNull { doc ->
            doc.toMediaItem(MediaType.TV_SERIES, AudioLanguage.ENGLISH)
        }
    }.getOrDefault(emptyList())

    suspend fun fetchByGenre(genre: String, rows: Int = 18): List<MediaItem> = runCatching {
        val sanitized = genre.replace("\"", "").trim()
        val resp = api.searchItems(
            query = "mediatype:(movies) AND (subject:(\"$sanitized\") OR collection:(feature_films)) AND \"$sanitized\" AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
            sort = "downloads desc",
            rows = rows,
        )
        resp.response?.docs.orEmpty().mapNotNull { doc ->
            doc.toMediaItem(MediaType.MOVIE, inferLanguage(doc))
        }
    }.getOrDefault(emptyList())

    override suspend fun search(query: String): List<MediaItem> = runCatching {
        val sanitized = query.replace("\"", "").trim()
        if (sanitized.isBlank()) return emptyList()
        val resp = api.searchItems(
            query = "mediatype:(movies) AND (title:($sanitized) OR subject:($sanitized) OR description:($sanitized)) AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
            sort = "downloads desc",
            rows = 20,
        )
        resp.response?.docs.orEmpty().mapNotNull { doc ->
            val collections = doc.collection.asCleanStringList().map { it.lowercase() }
            val type = if ("classic_tv" in collections || "television" in collections) {
                MediaType.TV_SERIES
            } else {
                MediaType.MOVIE
            }
            doc.toMediaItem(type, inferLanguage(doc))
        }
    }.getOrDefault(emptyList())

    override suspend fun fetchSeasons(mediaItem: MediaItem): List<Season> {
        if (mediaItem.providerId != PROVIDER_ID) return emptyList()
        return runCatching {
            val metadata = api.getItemMetadata(mediaItem.sourceIdentifier)
            if (isItemRestricted(metadata)) return emptyList()
            val downloadBaseUrl = "https://archive.org/download/${mediaItem.sourceIdentifier}"
            val nodeBaseUrl = buildArchiveBaseUrl(mediaItem.sourceIdentifier, metadata.server, metadata.dir)
            val subtitles = extractSubtitles(metadata.files, downloadBaseUrl)
            val videoFiles = selectPlayableVideoFiles(metadata.files)
            if (videoFiles.isEmpty()) return emptyList()

            val episodes = videoFiles.mapIndexed { idx, file ->
                val rawName = file.name.orEmpty()
                val encodedName = encodeArchivePath(rawName)
                val primaryUrl = "$downloadBaseUrl/$encodedName"
                val nodeUrl = "$nodeBaseUrl/$encodedName"
                val cleanTitle = file.title?.takeIf { it.isNotBlank() }
                    ?: rawName
                        .substringAfterLast('/')
                        .substringBeforeLast('.')
                        .replace('_', ' ')
                        .replace('-', ' ')
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .ifBlank { "Episode ${idx + 1}" }
                val runtimeMins = file.length?.toDoubleOrNull()?.let { (it / 60.0).toInt().coerceAtLeast(1) }
                val quality = file.height?.toIntOrNull()?.let { "${it}p MP4" } ?: "MP4"
                val epSources = buildList {
                    add(
                        StreamSource(
                            url = primaryUrl,
                            format = StreamUrlValidator.detectFormat(primaryUrl),
                            providerId = PROVIDER_ID,
                            providerName = providerName,
                            qualityLabel = quality,
                            licenceLabel = mediaItem.licenceLabel,
                            subtitles = subtitles,
                        ),
                    )
                    if (nodeUrl != primaryUrl) {
                        add(
                            StreamSource(
                                url = nodeUrl,
                                format = StreamUrlValidator.detectFormat(nodeUrl),
                                providerId = "${PROVIDER_ID}_mirror",
                                providerName = "$providerName (Direct Node)",
                                qualityLabel = "Node Mirror MP4",
                                licenceLabel = mediaItem.licenceLabel,
                                subtitles = subtitles,
                            ),
                        )
                    }
                }
                Episode(
                    id = "${mediaItem.id}_ep_${idx + 1}",
                    seriesId = mediaItem.id,
                    seasonNumber = 1,
                    episodeNumber = idx + 1,
                    title = cleanTitle,
                    overview = mediaItem.overview.ifBlank { "Public domain archive episode (${file.format ?: "Video"})." },
                    runtimeMinutes = runtimeMins,
                    thumbnail = mediaItem.backdropArtwork,
                    providerId = PROVIDER_ID,
                    sourceIdentifier = mediaItem.sourceIdentifier,
                    directStreams = epSources,
                )
            }
            listOf(Season(seasonNumber = 1, title = "Season 1", episodes = episodes))
        }.getOrDefault(emptyList())
    }

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        if (episode != null && episode.directStreams.isNotEmpty()) {
            return StreamUrlValidator.filterValidSources(episode.directStreams)
        }
        val identifier = episode?.sourceIdentifier?.takeIf { it.isNotBlank() }
            ?: mediaItem.sourceIdentifier
        if (identifier.isBlank()) return emptyList()

        return runCatching {
            val metadata = api.getItemMetadata(identifier)
            if (isItemRestricted(metadata)) return emptyList()
            val nodeBaseUrl = buildArchiveBaseUrl(identifier, metadata.server, metadata.dir)
            val downloadBaseUrl = "https://archive.org/download/$identifier"
            val subtitles = extractSubtitles(metadata.files, downloadBaseUrl)
            val resolved = mutableListOf<StreamSource>()

            // 1. Direct H.264 / MPEG4 files via load-balanced archive.org/download endpoint first
            // (more resilient than pinned storage node hostnames and avoids flaky legacy IA HLS playlists)
            val mp4Files = selectPlayableVideoFiles(metadata.files)
            mp4Files.take(3).forEach { file ->
                val name = file.name ?: return@forEach
                val encoded = encodeArchivePath(name)
                val height = file.height?.toIntOrNull()
                val quality = when {
                    height != null && height >= 1080 -> "1080p MP4"
                    height != null && height >= 720 -> "720p MP4"
                    height != null && height >= 480 -> "480p MP4"
                    else -> file.format?.take(14) ?: "MP4"
                }
                resolved += StreamSource(
                    url = "$downloadBaseUrl/$encoded",
                    format = StreamFormat.MP4,
                    providerId = PROVIDER_ID,
                    providerName = providerName,
                    qualityLabel = quality,
                    licenceLabel = mediaItem.licenceLabel,
                    subtitles = subtitles,
                )
            }

            // 2. Direct storage-node mirror fallback for primary MP4
            mp4Files.firstOrNull()?.name?.let { primaryName ->
                val nodeUrl = "$nodeBaseUrl/${encodeArchivePath(primaryName)}"
                if (resolved.none { it.url == nodeUrl }) {
                    resolved += StreamSource(
                        url = nodeUrl,
                        format = StreamFormat.MP4,
                        providerId = "${PROVIDER_ID}_mirror",
                        providerName = "$providerName (Direct Node)",
                        qualityLabel = "Node Mirror MP4",
                        licenceLabel = mediaItem.licenceLabel,
                        subtitles = subtitles,
                    )
                }
            }

            // 3. Adaptive HLS (.m3u8) fallback if Internet Archive generated a public playlist
            metadata.files
                .filter { file ->
                    !file.private.equals("true", ignoreCase = true) &&
                        file.name?.lowercase()?.endsWith(".m3u8") == true
                }
                .take(2)
                .forEach { file ->
                    val name = file.name ?: return@forEach
                    resolved += StreamSource(
                        url = "$downloadBaseUrl/${encodeArchivePath(name)}",
                        format = StreamFormat.HLS,
                        providerId = "${PROVIDER_ID}_hls",
                        providerName = "$providerName (HLS)",
                        qualityLabel = "Adaptive HLS",
                        licenceLabel = mediaItem.licenceLabel,
                        subtitles = subtitles,
                    )
                }

            StreamUrlValidator.filterValidSources(resolved)
        }.getOrDefault(emptyList())
    }

    /**
     * Cross-provider public-domain search with strict title/year/episode verification
     * so source failover can discover authorized mirrors without substituting unrelated titles.
     */
    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        val searchTitle = query.episode?.let { "${query.mediaItem.title} ${it.title}".trim() }
            ?: query.mediaItem.title
        val clean = searchTitle.replace(Regex("[^A-Za-z0-9 ]"), " ").trim()
        if (clean.length < 3) return emptyList()
        return runCatching {
            val collectionFilter = if (query.mediaItem.mediaType == MediaType.TV_SERIES || query.episode != null) {
                "collection:(classic_tv OR television OR feature_films)"
            } else {
                "collection:(feature_films OR sci_fi_horror OR film_noir OR classic_tv OR opensource_movies)"
            }
            val search = api.searchItems(
                query = "mediatype:(movies) AND $collectionFilter AND title:(\"$clean\") AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
                sort = "downloads desc",
                rows = 5,
            )
            val matchedDocs = search.response?.docs.orEmpty()
                .filter { !it.identifier.isNullOrBlank() }
                .mapNotNull { doc ->
                    val candidateTitle = doc.title.asCleanString()?.stripHtmlTags() ?: return@mapNotNull null
                    val candidateYear = doc.year.asCleanString()?.take(4)?.toIntOrNull()
                        ?: doc.publicdate?.take(4)?.toIntOrNull()
                    if (!TitleMatchVerifier.isStrictTitleMatch(
                            targetTitle = query.mediaItem.title,
                            candidateTitle = candidateTitle,
                            targetYear = query.mediaItem.releaseYear,
                            candidateYear = candidateYear,
                            targetEpisode = query.episode,
                        )
                    ) {
                        return@mapNotNull null
                    }
                    doc.toMediaItem(query.mediaItem.mediaType, query.preferredLanguage)
                }
            val bestItem = matchedDocs.firstOrNull() ?: return emptyList()
            resolveStreams(bestItem, null)
        }.getOrDefault(emptyList())
    }

    suspend fun findAuthorizedMatchByTitle(title: String): List<StreamSource> {
        val clean = title.replace(Regex("[^A-Za-z0-9 ]"), " ").trim()
        if (clean.length < 3) return emptyList()
        return runCatching {
            val search = api.searchItems(
                query = "mediatype:(movies) AND collection:(classic_tv OR feature_films) AND title:(\"$clean\") AND format:(MPEG4 OR \"h.264\") AND NOT access-restricted-item:true",
                sort = "downloads desc",
                rows = 3,
            )
            val bestDoc = search.response?.docs?.firstOrNull { doc ->
                val candidate = doc.title.asCleanString()?.stripHtmlTags() ?: return@firstOrNull false
                !doc.identifier.isNullOrBlank() && TitleMatchVerifier.isStrictTitleMatch(clean, candidate)
            } ?: return emptyList()
            val item = bestDoc.toMediaItem(MediaType.TV_SERIES, AudioLanguage.ENGLISH) ?: return emptyList()
            resolveStreams(item)
        }.getOrDefault(emptyList())
    }

    private fun ArchiveDocDto.toMediaItem(
        type: MediaType,
        defaultLanguage: AudioLanguage,
    ): MediaItem? {
        val id = identifier?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanTitle = title.asCleanString()?.stripHtmlTags() ?: return null
        val cleanDesc = description.asCleanString().stripHtmlTags()
            .ifBlank { "Public-domain archival release hosted by Internet Archive." }
        val rawSubjectsText = subject.asCleanStringList().joinToString(" ")
        if (TitleMatchVerifier.isLikelyCommercialRip("$id $cleanTitle $cleanDesc $rawSubjectsText") ||
            TitleMatchVerifier.isTrailerOrNonFeature(cleanTitle) ||
            ContentClassificationValidator.isLivestreamOrNonMovieVideo(cleanTitle, cleanDesc, rawSubjectsText) ||
            Regex("\\b(sex|porn|erotic|nudist|burlesque|exploitation)\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleanTitle)
        ) {
            return null
        }
        // Only use doc.year for releaseYear so vintage films uploaded recently never impersonate new releases
        val parsedYear = year.asCleanString()?.take(4)?.toIntOrNull()
        val releaseIso = parsedYear?.toString()
        val parsedRuntime = parseArchiveRuntimeMinutes(runtime.asCleanString())
        val parsedRating = avgRating.asCleanString()?.toDoubleOrNull()?.let { String.format("%.1f", it) }
        val rawSubjects = subject.asCleanStringList()
        val subjects = rawSubjects
            .filter { it.length in 3..24 }
            .distinct()
            .take(3)
            .ifEmpty { listOf(if (type == MediaType.TV_SERIES) "Classic TV" else "Classic Archive") }
        val rawLanguages = language.asCleanStringList()
        val normalizedIsoLangs = rawLanguages
            .mapNotNull { com.example.player.PlaybackLanguageManager.normalizeToIso639_2(it) }
            .ifEmpty { listOf(defaultLanguage.iso639_2) }
            .distinct()
        val combinedTextLower = "$cleanTitle ${rawSubjects.joinToString(" ")} $cleanDesc".lowercase()
        val genuinelyDubbed = Regex("\\b(dubbed|dubbing)\\b").containsMatchIn(combinedTextLower)
        val dubbedLangs: Set<AudioLanguage> = if (genuinelyDubbed && defaultLanguage != AudioLanguage.MULTI) {
            setOf(defaultLanguage)
        } else {
            emptySet()
        }
        val thumbUrl = "https://archive.org/services/img/$id"
        val rawLicenceUrl = licenseurl.asCleanString().orEmpty()
        val hasExplicitOpenLicence = rawLicenceUrl.contains("publicdomain", ignoreCase = true) ||
            rawLicenceUrl.contains("creativecommons", ignoreCase = true)
        val isModernLicensedRelease = parsedYear != null &&
            parsedYear >= 2000 &&
            type == MediaType.MOVIE &&
            hasExplicitOpenLicence &&
            !ContentClassificationValidator.isClassicTitle(cleanTitle)
        val licence = rawLicenceUrl.takeIf { it.isNotBlank() }?.let {
            when {
                it.contains("publicdomain", ignoreCase = true) -> "Public Domain"
                it.contains("creativecommons", ignoreCase = true) -> "Creative Commons"
                else -> "Open Archive"
            }
        } ?: "Public Domain / Open Archive"

        return MediaItem(
            id = "ia_$id",
            title = cleanTitle,
            mediaType = type,
            overview = cleanDesc,
            releaseYear = parsedYear,
            durationMinutes = parsedRuntime,
            rating = parsedRating,
            qualityLabel = "HD / MP4",
            primaryLanguage = defaultLanguage,
            genres = subjects,
            cast = creator.asCleanStringList().take(4),
            directorOrCreator = creator.asCleanString(),
            posterArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            backdropArtwork = ArtworkSource.RemoteUrl(thumbUrl),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = id,
            licenceLabel = licence,
            hasDirectPlayableStream = true,
            isDubbed = genuinelyDubbed,
            dubbedLanguages = dubbedLangs,
            availableAudioLanguages = normalizedIsoLangs,
            releaseDateIso = releaseIso,
            isArchivalClassic = !isModernLicensedRelease,
            contentClassification = if (isModernLicensedRelease) {
                ContentClassification.FEATURE_FILM
            } else {
                ContentClassification.ARCHIVAL_CLASSIC
            },
            isCommercialRelease = false,
        )
    }

    private fun inferLanguage(doc: ArchiveDocDto): AudioLanguage {
        val raw = (doc.language.asCleanStringList() + doc.subject.asCleanStringList())
            .joinToString(" ")
            .lowercase()
        return when {
            "telugu" in raw || Regex("\\btel\\b").containsMatchIn(raw) -> AudioLanguage.TELUGU
            "hindi" in raw || Regex("\\bhin\\b").containsMatchIn(raw) -> AudioLanguage.HINDI
            "tamil" in raw || Regex("\\btam\\b").containsMatchIn(raw) -> AudioLanguage.TAMIL
            "malayalam" in raw || Regex("\\bmal\\b").containsMatchIn(raw) -> AudioLanguage.MALAYALAM
            "kannada" in raw || Regex("\\bkan\\b").containsMatchIn(raw) -> AudioLanguage.KANNADA
            else -> AudioLanguage.ENGLISH
        }
    }

    private fun isItemRestricted(metadata: com.example.data.remote.ArchiveMetadataResponse): Boolean {
        if (metadata.isDark == true) return true
        val restrictedFlag = metadata.metadata?.get("access-restricted-item")?.toString()
        return restrictedFlag.equals("true", ignoreCase = true)
    }

    private fun selectPlayableVideoFiles(files: List<ArchiveFileDto>): List<ArchiveFileDto> {
        return files
            .filter { file ->
                if (file.private.equals("true", ignoreCase = true)) return@filter false
                val name = file.name?.lowercase() ?: return@filter false
                val isMp4 = name.endsWith(".mp4") || name.endsWith(".m4v")
                val notPreviewOrTrailer = !TitleMatchVerifier.isTrailerOrNonFeature(name) &&
                    !TitleMatchVerifier.isTrailerOrNonFeature(file.title) &&
                    !TitleMatchVerifier.isLikelyCommercialRip(name) &&
                    !TitleMatchVerifier.isLikelyCommercialRip(file.title)
                val sizeBytes = file.size?.toLongOrNull()
                val notTinyStub = sizeBytes == null || sizeBytes >= 250_000L
                isMp4 && notPreviewOrTrailer && notTinyStub
            }
            .sortedWith(
                compareBy<ArchiveFileDto> { file ->
                    // Prioritize Internet Archive's hardware-friendly H.264/MPEG4 derivations
                    val fmt = file.format?.lowercase().orEmpty()
                    val name = file.name?.lowercase().orEmpty()
                    when {
                        name.endsWith("_512kb.mp4") -> 4
                        fmt.contains("h.264") && !name.endsWith(".ia.mp4") -> 0
                        fmt.contains("h.264") || name.endsWith(".ia.mp4") -> 1
                        fmt.contains("mpeg4") -> 2
                        else -> 3
                    }
                }.thenByDescending { file ->
                    val h = file.height?.toIntOrNull() ?: 0
                    // Cap preference at 1080p for smooth playback across TV sticks & phones
                    if (h in 480..1080) h else (h / 2)
                }.thenByDescending { it.size?.toLongOrNull() ?: 0L },
            )
    }

    private fun extractSubtitles(
        files: List<ArchiveFileDto>,
        baseUrl: String,
    ): List<ExternalSubtitle> {
        return files
            .filter { file ->
                val name = file.name?.lowercase() ?: return@filter false
                name.endsWith(".vtt") || name.endsWith(".srt")
            }
            .take(5)
            .mapNotNull { file ->
                val name = file.name ?: return@mapNotNull null
                val mime = if (name.lowercase().endsWith(".vtt")) "text/vtt" else "application/x-subrip"
                val label = name.substringAfterLast('/').substringBeforeLast('.').take(28)
                ExternalSubtitle(
                    url = "$baseUrl/${encodeArchivePath(name)}",
                    languageCode = "en",
                    label = label.ifBlank { "Subtitles" },
                    mimeType = mime,
                )
            }
    }

    private fun buildArchiveBaseUrl(identifier: String, server: String?, dir: String?): String {
        if (!server.isNullOrBlank() && !dir.isNullOrBlank()) {
            val cleanDir = if (dir.startsWith("/")) dir else "/$dir"
            return "https://$server$cleanDir"
        }
        return "https://archive.org/download/$identifier"
    }

    private fun encodeArchivePath(path: String): String {
        return path.split("/").joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
    }

    private fun parseArchiveRuntimeMinutes(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 60 + parts[1]
            2 -> parts[0]
            else -> raw.filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..400 }
        }
    }

    companion object {
        const val PROVIDER_ID = "internet_archive"
    }
}

/**
 * Provider 2: NASA Image & Video Library (https://images-api.nasa.gov)
 * U.S. Public Domain documentaries & episodic space series with multi-resolution MP4 + VTT/SRT captions.
 */
class NasaVideoProvider(
    private val api: NasaVideoApi,
) : MetadataProvider, StreamingSourceAdapter {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "NASA Public Media"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = PROVIDER_ID,
        providerName = providerName,
        licenceName = "U.S. Public Domain (NASA Media Guidelines)",
        apiTermsSummary = "Keyless NASA Image & Video API; web H.264 derivatives + VTT/SRT captions",
        supportedFormats = setOf(StreamFormat.MP4),
        supportsCatalogSearch = true,
        supportsCrossProviderLookup = true,
        isUserExtension = false,
        trustTier = ProviderTrustTier.PUBLIC_DOMAIN_ARCHIVE,
        priorityOrder = 30,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == PROVIDER_ID

    suspend fun fetchDocumentaries(query: String = "earth"): List<MediaItem> = runCatching {
        val primaryResp = api.searchVideos(query = query)
        val primaryItems = primaryResp.collection?.items.orEmpty()
        val effectiveItems = if (primaryItems.isEmpty() && query.equals("earth", ignoreCase = true)) {
            api.searchVideos(query = "apollo").collection?.items.orEmpty()
        } else {
            primaryItems
        }
        effectiveItems.take(14).mapNotNull { item ->
            val data = item.data.firstOrNull() ?: return@mapNotNull null
            val nasaId = data.nasaId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val thumb = item.links
                .firstOrNull { link ->
                    val href = link.href.orEmpty().lowercase()
                    !link.href.isNullOrBlank() && (
                        link.rel.equals("preview", ignoreCase = true) ||
                            href.endsWith(".jpg") || href.endsWith(".jpeg") || href.endsWith(".png")
                        )
                }?.href?.replace("http://", "https://")
                ?: return@mapNotNull null
            val title = data.title?.trim() ?: nasaId
            val cleanDesc = data.description.stripHtmlTags().ifBlank { "NASA Public Domain video documentary." }
            if (ContentClassificationValidator.isLivestreamOrNonMovieVideo(title, cleanDesc)) {
                return@mapNotNull null
            }
            val year = data.dateCreated?.take(4)?.toIntOrNull()
                ?: ContentClassificationValidator.extractEmbeddedTitleYear(title)
            val isPre2000 = year != null && year < 2000
            MediaItem(
                id = "nasa_$nasaId",
                title = title,
                mediaType = MediaType.MOVIE,
                overview = cleanDesc,
                releaseYear = year,
                durationMinutes = null,
                rating = null,
                qualityLabel = "HD MP4",
                primaryLanguage = AudioLanguage.ENGLISH,
                genres = data.keywords.filter { it.length in 3..20 }.take(3).ifEmpty { listOf("Documentary", "Space") },
                directorOrCreator = data.center ?: "NASA",
                posterArtwork = ArtworkSource.RemoteUrl(thumb),
                backdropArtwork = ArtworkSource.RemoteUrl(thumb),
                providerId = PROVIDER_ID,
                providerName = providerName,
                sourceIdentifier = nasaId,
                licenceLabel = "U.S. Public Domain (NASA)",
                hasDirectPlayableStream = true,
                isArchivalClassic = isPre2000,
                contentClassification = if (isPre2000) ContentClassification.ARCHIVAL_CLASSIC else ContentClassification.DOCUMENTARY,
                isCommercialRelease = false,
            )
        }
    }.getOrDefault(emptyList())

    override suspend fun search(query: String): List<MediaItem> = fetchDocumentaries(query)

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        val nasaId = episode?.sourceIdentifier?.takeIf { it.isNotBlank() } ?: mediaItem.sourceIdentifier
        if (nasaId.isBlank()) return emptyList()
        return runCatching {
            val manifest = api.getAssetManifest(nasaId)
            val hrefs = manifest.collection?.items.orEmpty()
                .mapNotNull { it.href?.replace("http://", "https://") }
                .mapNotNull { StreamUrlValidator.sanitizeUrl(it) }

            val subtitles = hrefs
                .filter { it.lowercase().endsWith(".vtt") || it.lowercase().endsWith(".srt") }
                .take(3)
                .map { url ->
                    ExternalSubtitle(
                        url = url,
                        languageCode = "en",
                        label = "English Captions",
                        mimeType = if (url.lowercase().endsWith(".vtt")) "text/vtt" else "application/x-subrip",
                    )
                }

            // Prefer web-encoded H.264 ~large (1080p) and ~medium (720p) before ~orig,
            // because NASA ~orig.mp4 studio masters often use high-bitrate 4:2:2 profiles
            // that cause black screens or heavy stuttering on Android hardware decoders.
            // Strictly exclude metadata (.json/.xml) and image assets (.jpg/.png/.tif).
            val mp4s = hrefs
                .filter { url ->
                    val path = url.substringBefore('?').lowercase()
                    (path.endsWith(".mp4") || path.endsWith(".m4v")) &&
                        !path.contains("~thumb") &&
                        !path.contains("metadata") &&
                        !TitleMatchVerifier.isTrailerOrNonFeature(path)
                }
                .sortedBy { url ->
                    when {
                        url.contains("~large", ignoreCase = true) -> 0
                        url.contains("~medium", ignoreCase = true) -> 1
                        url.contains("~mobile", ignoreCase = true) -> 2
                        url.contains("~orig", ignoreCase = true) -> 3
                        else -> 4
                    }
                }
                .map { url ->
                    val quality = when {
                        url.contains("~large", ignoreCase = true) -> "1080p H.264"
                        url.contains("~medium", ignoreCase = true) -> "720p H.264"
                        url.contains("~mobile", ignoreCase = true) -> "480p H.264"
                        url.contains("~orig", ignoreCase = true) -> "Original Master"
                        else -> "HD MP4"
                    }
                    StreamSource(
                        url = url,
                        format = StreamFormat.MP4,
                        providerId = PROVIDER_ID,
                        providerName = providerName,
                        qualityLabel = quality,
                        licenceLabel = "U.S. Public Domain (NASA)",
                        subtitles = subtitles,
                    )
                }

            StreamUrlValidator.filterValidSources(mp4s)
        }.getOrDefault(emptyList())
    }

    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        val clean = query.mediaItem.title.replace(Regex("[^A-Za-z0-9 ]"), " ").trim()
        if (clean.length < 3 || query.episode != null) return emptyList()
        return runCatching {
            val candidates = fetchDocumentaries(clean)
            val matched = candidates.firstOrNull { candidate ->
                TitleMatchVerifier.isStrictTitleMatch(
                    targetTitle = query.mediaItem.title,
                    candidateTitle = candidate.title,
                    targetYear = query.mediaItem.releaseYear,
                    candidateYear = candidate.releaseYear,
                )
            } ?: return emptyList()
            resolveStreams(matched, null)
        }.getOrDefault(emptyList())
    }

    companion object {
        const val PROVIDER_ID = "nasa_video"
    }
}

/**
 * Provider 3: TVmaze Metadata Catalogue (https://api.tvmaze.com) — CC BY-SA 4.0, No API Key.
 * Supplies rich TV Series, Seasons, Episodes, Cast, Thumbnails & Search.
 * Strictly marks broadcast shows without authorized free streams as metadata-only unless
 * StreamResolver locates an authorized public-domain match.
 */
class TvMazeMetadataProvider(
    private val api: TvMazeApi,
) : MetadataProvider {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "TVmaze (CC BY-SA)"

    suspend fun fetchPopularShows(limit: Int = 18): List<MediaItem> = runCatching {
        api.getShows(page = 0)
            .sortedByDescending { it.rating?.average ?: 0.0 }
            .take(limit)
            .mapNotNull { it.toMediaItem() }
    }.getOrDefault(emptyList())

    suspend fun fetchLatestShows(limit: Int = 16): List<MediaItem> = runCatching {
        api.getShows(page = 0)
            .sortedByDescending { it.premiered.orEmpty() }
            .take(limit)
            .mapNotNull { it.toMediaItem() }
    }.getOrDefault(emptyList())

    suspend fun fetchModernWebSeries(limit: Int = 18): List<MediaItem> {
        val webScheduleShows = runCatching {
            api.getWebSchedule(country = null)
                .mapNotNull { entry -> entry.embedded?.show?.toMediaItem() }
                .filter { (it.releaseYear ?: 0) >= 2018 }
        }.getOrDefault(emptyList())

        val catalogRecent = runCatching {
            api.getShows(page = 1)
                .mapNotNull { it.toMediaItem() }
                .filter { (it.releaseYear ?: 0) >= 2018 }
        }.getOrDefault(emptyList())

        return (webScheduleShows + catalogRecent)
            .distinctBy { it.id }
            .sortedByDescending { it.releaseDateIso ?: it.releaseYear?.toString().orEmpty() }
            .take(limit)
    }

    override suspend fun search(query: String): List<MediaItem> = runCatching {
        if (query.isBlank()) return emptyList()
        api.searchShows(query)
            .mapNotNull { it.show?.toMediaItem() }
            .take(16)
    }.getOrDefault(emptyList())

    suspend fun enrichShowDetails(mediaItem: MediaItem): MediaItem {
        val showId = mediaItem.sourceIdentifier.toIntOrNull() ?: return mediaItem
        return runCatching {
            val detail = api.getShowWithEmbeds(showId)
            val episodesDto = api.getShowEpisodes(showId)
            val castNames = detail.embedded?.cast.orEmpty()
                .mapNotNull { it.person?.name }
                .distinct()
                .take(8)
            val seasons = episodesDto
                .groupBy { it.season ?: 1 }
                .toSortedMap()
                .map { (seasonNum, eps) ->
                    Season(
                        seasonNumber = seasonNum,
                        title = "Season $seasonNum",
                        episodes = eps.map { ep ->
                            val epThumb = ep.image?.original ?: ep.image?.medium
                            Episode(
                                id = "tvmaze_ep_${ep.id}",
                                seriesId = mediaItem.id,
                                seasonNumber = seasonNum,
                                episodeNumber = ep.number ?: 1,
                                title = ep.name ?: "Episode ${ep.number ?: 1}",
                                overview = ep.summary.stripHtmlTags().ifBlank { "Episode metadata provided by TVmaze." },
                                runtimeMinutes = ep.runtime,
                                airDate = ep.airdate,
                                thumbnail = epThumb?.let { ArtworkSource.RemoteUrl(it) } ?: mediaItem.backdropArtwork,
                                providerId = PROVIDER_ID,
                                sourceIdentifier = "${mediaItem.title} ${ep.name.orEmpty()}".trim(),
                            )
                        },
                    )
                }

            mediaItem.copy(
                cast = castNames.ifEmpty { mediaItem.cast },
                seasons = seasons,
            )
        }.getOrDefault(mediaItem)
    }

    override suspend fun fetchSeasons(mediaItem: MediaItem): List<Season> {
        return enrichShowDetails(mediaItem).seasons
    }

    private fun TvMazeShowDto.toMediaItem(): MediaItem? {
        val title = name?.takeIf { it.isNotBlank() } ?: return null
        val posterUrl = image?.original ?: image?.medium ?: return null
        val lang = when (language?.lowercase()) {
            "telugu" -> AudioLanguage.TELUGU
            "hindi" -> AudioLanguage.HINDI
            "tamil" -> AudioLanguage.TAMIL
            "malayalam" -> AudioLanguage.MALAYALAM
            "kannada" -> AudioLanguage.KANNADA
            else -> AudioLanguage.ENGLISH
        }
        return MediaItem(
            id = "tvmaze_$id",
            title = title,
            mediaType = MediaType.TV_SERIES,
            overview = summary.stripHtmlTags().ifBlank { "Series details provided by TVmaze." },
            releaseYear = premiered?.take(4)?.toIntOrNull(),
            durationMinutes = averageRuntime ?: runtime,
            rating = rating?.average?.let { String.format("%.1f", it) },
            qualityLabel = "TV SERIES",
            primaryLanguage = lang,
            genres = genres.take(3).ifEmpty { listOf("Series") },
            posterArtwork = ArtworkSource.RemoteUrl(posterUrl),
            backdropArtwork = ArtworkSource.RemoteUrl(image?.original ?: posterUrl),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = id.toString(),
            licenceLabel = "Metadata: TVmaze (CC BY-SA 4.0)",
            hasDirectPlayableStream = false,
            availableAudioLanguages = listOf(lang.iso639_2),
            releaseDateIso = premiered?.take(10),
        )
    }

    companion object {
        const val PROVIDER_ID = "tvmaze"
    }
}

/**
 * Provider 4: Authorized Open-Licence Cinema (Blender Studio CC BY 3.0 / 4.0).
 * Supplies real, verified adaptive HLS (.m3u8), DASH (.mpd), and MP4 streams with
 * multi-resolution quality tracks and provider fallback mirrors.
 */
class OpenCinemaProvider : StreamingSourceAdapter {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "Open Cinema (CC BY)"

    override val descriptor: ProviderDescriptor = ProviderDescriptor(
        providerId = PROVIDER_ID,
        providerName = providerName,
        licenceName = "Creative Commons Attribution 2.5 / 3.0 (Blender Foundation)",
        apiTermsSummary = "Authorized open-movie CDN mirrors (Mux, Akamai, Unified Streaming, Blender)",
        supportedFormats = setOf(StreamFormat.HLS, StreamFormat.DASH, StreamFormat.MP4),
        supportsCatalogSearch = true,
        supportsCrossProviderLookup = true,
        isUserExtension = false,
        trustTier = ProviderTrustTier.FIRST_PARTY_OPEN,
        priorityOrder = 10,
    )

    override fun canHandle(mediaItem: MediaItem): Boolean = mediaItem.providerId == PROVIDER_ID

    fun getAuthorizedOpenCinemaItems(): List<MediaItem> = listOf(
        MediaItem(
            id = "open_tears_of_steel",
            title = "Tears of Steel",
            mediaType = MediaType.MOVIE,
            overview = "In a dystopian future Amsterdam, a group of warriors and scientists gather at the Oude Kerk to stage a desperate experiment in hopes of saving the world from destructive robots. Produced by Blender Foundation.",
            releaseYear = 2012,
            durationMinutes = 12,
            rating = "8.4",
            qualityLabel = "4K HLS/DASH",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Sci-Fi", "Action"),
            cast = listOf("Derek de Lint", "Sergio Hasselbaink", "Rogier Schippers", "Vanja Rukavina"),
            directorOrCreator = "Ian Hubert (Blender Foundation)",
            posterArtwork = ArtworkSource.RemoteUrl("https://mango.blender.org/wp-content/uploads/2012/09/01_thom_celia_bridge.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://mango.blender.org/wp-content/uploads/2012/09/01_thom_celia_bridge.jpg"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "tears_of_steel",
            licenceLabel = "Creative Commons Attribution 3.0 (Blender Foundation)",
            hasDirectPlayableStream = true,
            contentClassification = ContentClassification.PUBLIC_DOMAIN_SHORT,
            isCommercialRelease = false,
            directStreams = listOf(
                StreamSource(
                    url = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
                    format = StreamFormat.HLS,
                    providerId = PROVIDER_ID,
                    providerName = "Unified Streaming Open HLS",
                    qualityLabel = "Adaptive HLS",
                    licenceLabel = "CC BY 3.0 (Blender Foundation)",
                ),
                StreamSource(
                    url = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.mpd",
                    format = StreamFormat.DASH,
                    providerId = "${PROVIDER_ID}_dash",
                    providerName = "Unified Streaming Open DASH",
                    qualityLabel = "Adaptive DASH",
                    licenceLabel = "CC BY 3.0 (Blender Foundation)",
                ),
            ),
        ),
        MediaItem(
            id = "open_sintel",
            title = "Sintel",
            mediaType = MediaType.MOVIE,
            overview = "A lonely young woman named Sintel searches across harsh lands for a baby dragon she once rescued and named Scales. An award-winning open fantasy short film created by the Blender Foundation.",
            releaseYear = 2010,
            durationMinutes = 15,
            rating = "8.7",
            qualityLabel = "HD MP4",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Fantasy", "Adventure", "Animation"),
            cast = listOf("Halina Reijn", "Thom Hoffman"),
            directorOrCreator = "Colin Levy (Blender Foundation)",
            posterArtwork = ArtworkSource.RemoteUrl("https://durian.blender.org/wp-content/uploads/2010/06/05.4b_comp_000272.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://durian.blender.org/wp-content/uploads/2010/06/05.4b_comp_000272.jpg"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "sintel",
            licenceLabel = "Creative Commons Attribution 3.0 (Blender Foundation)",
            hasDirectPlayableStream = true,
            contentClassification = ContentClassification.PUBLIC_DOMAIN_SHORT,
            isCommercialRelease = false,
            directStreams = listOf(
                StreamSource(
                    url = "https://archive.org/download/Sintel/sintel-2048-stereo.mp4",
                    format = StreamFormat.MP4,
                    providerId = PROVIDER_ID,
                    providerName = "Open Cinema Archive Mirror",
                    qualityLabel = "1080p HD MP4",
                    licenceLabel = "CC BY 3.0 (Blender Foundation)",
                ),
                StreamSource(
                    url = "https://archive.org/download/Sintel/sintel-2048-surround_512kb.mp4",
                    format = StreamFormat.MP4,
                    providerId = "${PROVIDER_ID}_sd",
                    providerName = "Open Cinema Backup MP4",
                    qualityLabel = "480p MP4",
                    licenceLabel = "CC BY 3.0 (Blender Foundation)",
                ),
            ),
        ),
        MediaItem(
            id = "open_big_buck_bunny",
            title = "Big Buck Bunny",
            mediaType = MediaType.MOVIE,
            overview = "A gentle giant rabbit's peaceful morning in the forest is disrupted by three mischievous rodents, leading to an unforgettable animated showdown. Produced by Blender Institute.",
            releaseYear = 2008,
            durationMinutes = 10,
            rating = "8.1",
            qualityLabel = "HD HLS/DASH",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Animation", "Comedy", "Family"),
            directorOrCreator = "Sacha Goedegebure (Blender Institute)",
            posterArtwork = ArtworkSource.RemoteUrl("https://peach.blender.org/wp-content/uploads/title_anouncement.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://peach.blender.org/wp-content/uploads/title_anouncement.jpg"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "big_buck_bunny",
            licenceLabel = "Creative Commons Attribution 3.0 (Blender Institute)",
            hasDirectPlayableStream = true,
            contentClassification = ContentClassification.PUBLIC_DOMAIN_SHORT,
            isCommercialRelease = false,
            directStreams = listOf(
                StreamSource(
                    url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
                    format = StreamFormat.HLS,
                    providerId = PROVIDER_ID,
                    providerName = "Mux Open HLS",
                    qualityLabel = "Adaptive HLS",
                    licenceLabel = "CC BY 3.0 (Blender Institute)",
                ),
                StreamSource(
                    url = "https://dash.akamaized.net/akamai/bbb_30fps/bbb_30fps.mpd",
                    format = StreamFormat.DASH,
                    providerId = "${PROVIDER_ID}_dash",
                    providerName = "Akamai Open DASH",
                    qualityLabel = "Adaptive DASH",
                    licenceLabel = "CC BY 3.0 (Blender Institute)",
                ),
            ),
        ),
        MediaItem(
            id = "open_elephants_dream",
            title = "Elephants Dream",
            mediaType = MediaType.MOVIE,
            overview = "Two travelers named Proog and Emo journey through the surreal, endlessly shifting interior of a colossal mechanical world. The world's first open-licence animated film.",
            releaseYear = 2006,
            durationMinutes = 11,
            rating = "7.9",
            qualityLabel = "HD MP4",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Sci-Fi", "Animation", "Surreal"),
            cast = listOf("Tygo Gernandt", "Cas Jansen"),
            directorOrCreator = "Bassam Kurdali (Orange Open Movie Project)",
            posterArtwork = ArtworkSource.RemoteUrl("https://orange.blender.org/wp-content/themes/orange/images/media/gallery/s1_proog.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://orange.blender.org/wp-content/themes/orange/images/media/gallery/s1_proog.jpg"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "elephants_dream",
            licenceLabel = "Creative Commons Attribution 2.5 (Blender Foundation)",
            hasDirectPlayableStream = true,
            contentClassification = ContentClassification.PUBLIC_DOMAIN_SHORT,
            isCommercialRelease = false,
            directStreams = listOf(
                StreamSource(
                    url = "https://archive.org/download/ElephantsDream/ed_hd.mp4",
                    format = StreamFormat.MP4,
                    providerId = PROVIDER_ID,
                    providerName = "Open Cinema Archive Mirror",
                    qualityLabel = "1080p HD MP4",
                    licenceLabel = "CC BY 2.5",
                ),
                StreamSource(
                    url = "https://archive.org/download/ElephantsDream/ed_1024.mp4",
                    format = StreamFormat.MP4,
                    providerId = "${PROVIDER_ID}_backup",
                    providerName = "Open Cinema Backup MP4",
                    qualityLabel = "720p MP4",
                    licenceLabel = "CC BY 2.5",
                ),
            ),
        ),
        MediaItem(
            id = "open_cosmos_laundromat",
            title = "Cosmos Laundromat",
            mediaType = MediaType.MOVIE,
            overview = "On a desolate island, a suicidal sheep named Franck meets his fate in a quirky salesman who offers him the gift of a lifetime. Produced by Blender Institute.",
            releaseYear = 2015,
            durationMinutes = 12,
            rating = "8.3",
            qualityLabel = "1080p MP4",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Animation", "Sci-Fi", "Comedy"),
            directorOrCreator = "Mathieu Auvray (Blender Institute)",
            posterArtwork = ArtworkSource.RemoteUrl("https://archive.org/services/img/CosmosLaundromatFirstCycle"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://archive.org/services/img/CosmosLaundromatFirstCycle"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "cosmos_laundromat",
            licenceLabel = "Creative Commons Attribution 4.0 (Blender Institute)",
            hasDirectPlayableStream = true,
            contentClassification = ContentClassification.PUBLIC_DOMAIN_SHORT,
            isCommercialRelease = false,
            directStreams = listOf(
                StreamSource(
                    url = "https://archive.org/download/CosmosLaundromatFirstCycle/Cosmos%20Laundromat%20-%20First%20Cycle%20(1080p).mp4",
                    format = StreamFormat.MP4,
                    providerId = PROVIDER_ID,
                    providerName = "Open Cinema Archive Mirror",
                    qualityLabel = "1080p MP4",
                    licenceLabel = "CC BY 4.0 (Blender Institute)",
                ),
            ),
        ),
    )

    fun getAuthorizedOpenWebSeriesItems(): List<MediaItem> = listOf(
        MediaItem(
            id = "open_caminandes_series",
            title = "Caminandes: The Llama Chronicles",
            mediaType = MediaType.TV_SERIES,
            overview = "Koro the Patagonian llama braves treacherous highways, electric fences, and icy mountains in search of fresh grass and berries across Patagonia. An official Creative Commons animated web series produced by Blender Studio.",
            releaseYear = 2016,
            durationMinutes = 3,
            rating = "8.5",
            qualityLabel = "1080p HD MP4",
            primaryLanguage = AudioLanguage.ENGLISH,
            genres = listOf("Animation", "Comedy", "Family"),
            directorOrCreator = "Pablo Vazquez (Blender Studio)",
            posterArtwork = ArtworkSource.RemoteUrl("https://video.blender.org/lazy-static/previews/e8b2517d-18aa-4475-875d-3fb529f6197b.jpg"),
            backdropArtwork = ArtworkSource.RemoteUrl("https://video.blender.org/lazy-static/previews/e8b2517d-18aa-4475-875d-3fb529f6197b.jpg"),
            providerId = PROVIDER_ID,
            providerName = providerName,
            sourceIdentifier = "caminandes_series",
            licenceLabel = "Creative Commons Attribution 4.0 (Blender Studio)",
            hasDirectPlayableStream = true,
            isArchivalClassic = false,
            contentClassification = ContentClassification.TV_SERIES,
            isCommercialRelease = false,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Season 1",
                    episodes = listOf(
                        Episode(
                            id = "open_caminandes_s01e01",
                            seriesId = "open_caminandes_series",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "Gran Dillama",
                            overview = "Koro the llama encounters an electric fence standing between him and the greener side of Patagonia.",
                            runtimeMinutes = 3,
                            airDate = "2013-11-18",
                            thumbnail = ArtworkSource.RemoteUrl("https://video.blender.org/lazy-static/previews/fd21abbd-8038-4510-8980-4aa4790888b1.jpg"),
                            providerId = PROVIDER_ID,
                            sourceIdentifier = "video.blender.org|fb70d459-48d2-4db5-adba-813c84f9200a",
                            directStreams = listOf(
                                StreamSource(
                                    url = "https://video.blender.org/object-storage/web_videos/fb70d459-48d2-4db5-adba-813c84f9200a-1080.mp4",
                                    format = StreamFormat.MP4,
                                    providerId = PROVIDER_ID,
                                    providerName = "Blender Studio 1080p",
                                    qualityLabel = "1080p HD MP4",
                                    licenceLabel = "CC BY 3.0 (Blender Studio)",
                                ),
                                StreamSource(
                                    url = "https://video.blender.org/object-storage/web_videos/fb70d459-48d2-4db5-adba-813c84f9200a-720.mp4",
                                    format = StreamFormat.MP4,
                                    providerId = "${PROVIDER_ID}_720p",
                                    providerName = "Blender Studio 720p",
                                    qualityLabel = "720p MP4",
                                    licenceLabel = "CC BY 3.0 (Blender Studio)",
                                ),
                            ),
                        ),
                        Episode(
                            id = "open_caminandes_s01e02",
                            seriesId = "open_caminandes_series",
                            seasonNumber = 1,
                            episodeNumber = 2,
                            title = "Llamigos",
                            overview = "In the freezing Patagonian winter, Koro and Oti the penguin battle over the last delicious red berry.",
                            runtimeMinutes = 3,
                            airDate = "2016-02-12",
                            thumbnail = ArtworkSource.RemoteUrl("https://video.blender.org/lazy-static/previews/e8b2517d-18aa-4475-875d-3fb529f6197b.jpg"),
                            providerId = PROVIDER_ID,
                            sourceIdentifier = "video.blender.org|23f3ef79-15dc-44c5-aa45-cf92e78a4509",
                            directStreams = listOf(
                                StreamSource(
                                    url = "https://video.blender.org/object-storage/web_videos/23f3ef79-15dc-44c5-aa45-cf92e78a4509-1080.mp4",
                                    format = StreamFormat.MP4,
                                    providerId = PROVIDER_ID,
                                    providerName = "Blender Studio 1080p",
                                    qualityLabel = "1080p HD MP4",
                                    licenceLabel = "CC BY 4.0 (Blender Studio)",
                                ),
                                StreamSource(
                                    url = "https://video.blender.org/object-storage/web_videos/23f3ef79-15dc-44c5-aa45-cf92e78a4509-720.mp4",
                                    format = StreamFormat.MP4,
                                    providerId = "${PROVIDER_ID}_720p",
                                    providerName = "Blender Studio 720p",
                                    qualityLabel = "720p MP4",
                                    licenceLabel = "CC BY 4.0 (Blender Studio)",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            directStreams = listOf(
                StreamSource(
                    url = "https://video.blender.org/object-storage/web_videos/fb70d459-48d2-4db5-adba-813c84f9200a-1080.mp4",
                    format = StreamFormat.MP4,
                    providerId = PROVIDER_ID,
                    providerName = "Blender Studio 1080p",
                    qualityLabel = "1080p HD MP4",
                    licenceLabel = "CC BY 4.0 (Blender Studio)",
                ),
            ),
        ),
    )

    override suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode?,
    ): List<StreamSource> {
        val allAuthorized = getAuthorizedOpenCinemaItems() + getAuthorizedOpenWebSeriesItems()
        val candidate = episode?.directStreams?.takeIf { it.isNotEmpty() }
            ?: mediaItem.directStreams.takeIf { it.isNotEmpty() }
            ?: allAuthorized.firstOrNull { it.id == mediaItem.id }?.directStreams
            ?: emptyList()
        return StreamUrlValidator.filterValidSources(candidate)
    }

    override suspend fun searchAuthorizedSources(query: PlaybackLookupQuery): List<StreamSource> {
        if (query.episode != null) return emptyList()
        val match = getAuthorizedOpenCinemaItems().firstOrNull { item ->
            TitleMatchVerifier.isStrictTitleMatch(
                targetTitle = query.mediaItem.title,
                candidateTitle = item.title,
                targetYear = query.mediaItem.releaseYear,
                candidateYear = item.releaseYear,
            )
        } ?: return emptyList()
        return StreamUrlValidator.filterValidSources(match.directStreams)
    }

    companion object {
        const val PROVIDER_ID = "open_cinema_cc"
    }
}

/**
 * Multi-provider stream orchestrator with HTTPS validation, parallel authorized lookup,
 * scoring, and failover ordering.
 * Strictly refuses to fabricate or fuzzy-guess streams for metadata-only providers (e.g., TVmaze).
 */
class StreamResolver(
    providers: List<StreamingSourceProvider>,
) {
    private val engine = StreamingEngine(
        registry = ProviderAdapterRegistry(providers),
        preflightValidator = null,
    )

    suspend fun resolvePlayableStreams(
        mediaItem: MediaItem,
        episode: Episode? = null,
    ): List<StreamSource> = engine.resolveSources(
        mediaItem = mediaItem,
        episode = episode,
    )
}
