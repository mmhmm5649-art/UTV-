package com.example.data.extension

import com.example.data.local.InstalledExtensionEntity
import com.example.data.remote.UtvNetworkClient
import com.example.domain.model.MediaType
import com.example.domain.model.StreamFormat
import com.example.domain.provider.StreamUrlValidator
import com.squareup.moshi.Moshi
import java.util.Locale

sealed interface ManifestParseResult {
    data class Success(val manifest: UtvExtensionManifest) : ManifestParseResult
    data class Incompatible(
        val status: ExtensionCompatibilityStatus,
        val reason: String,
    ) : ManifestParseResult
}

/**
 * Parses and validates untrusted JSON extension manifests with strict security rules:
 * - Enforces max payload size (`256 KB`).
 * - Rejects any manifest referencing executable payloads (`code_payload_url`, `apk_url`, `dex_url`, `.apk`, `.dex`, `.jar`).
 * - Validates semantic version (`major.minor.patch`), SPDX license, HTTPS endpoints, and UTV API compatibility.
 * - Redacts any sensitive token/key pattern if encountered in error messages.
 */
class ExtensionManifestParser(
    private val moshi: Moshi = UtvNetworkClient.moshi,
) {
    private val adapter by lazy { moshi.adapter(UtvExtensionManifestDto::class.java) }
    private val semVerRegex = Regex("^\\d+\\.\\d+\\.\\d+(-[A-Za-z0-9._-]+)?$")
    private val safeIdRegex = Regex("^[a-z0-9._-]{3,64}$")

    fun parseAndValidate(
        rawJson: String,
        sourceManifestUrl: String,
        expectedRepoUrl: String? = null,
        isBuiltIn: Boolean = false,
    ): ManifestParseResult {
        val bytes = rawJson.toByteArray(Charsets.UTF_8).size
        if (bytes == 0) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Empty manifest response.",
            )
        }
        if (bytes > UtvExtensionSpecification.MAX_MANIFEST_BYTES) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Manifest exceeds 256 KB safety limit ($bytes bytes).",
            )
        }

        val dto = try {
            adapter.fromJson(rawJson)
        } catch (e: Exception) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Malformed JSON manifest: ${redactSecrets(e.message)}",
            )
        } ?: return ManifestParseResult.Incompatible(
            status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            reason = "Manifest JSON parsed to null.",
        )

        // 1. Prohibit any executable or dynamic code loading fields
        if (!dto.codePayloadUrl.isNullOrBlank() ||
            !dto.apkUrl.isNullOrBlank() ||
            !dto.dexUrl.isNullOrBlank()
        ) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Security Policy Violation: Dynamic code loading (APK/DEX/JAR/code_payload_url) is strictly prohibited in UTV.",
            )
        }

        // 2. Check schema version & UTV API version compatibility
        val schemaVersion = dto.schemaVersion ?: return ManifestParseResult.Incompatible(
            status = ExtensionCompatibilityStatus.REQUIRES_ADAPTER_CONVERSION,
            reason = "Repository does not contain a UTV schema_version field. Use a UTV Manifest Adapter to convert this repository.",
        )
        if (schemaVersion != UtvExtensionSpecification.CURRENT_SCHEMA_VERSION) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.INCOMPATIBLE_API_VERSION,
                reason = "Unsupported manifest schema_version=$schemaVersion (expected ${UtvExtensionSpecification.CURRENT_SCHEMA_VERSION}).",
            )
        }

        val minApi = dto.minUtvApiVersion ?: 1
        if (minApi > UtvExtensionSpecification.CURRENT_UTV_API_VERSION || minApi < 1) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.INCOMPATIBLE_API_VERSION,
                reason = "Extension requires min_utv_api_version=$minApi (current UTV API version is ${UtvExtensionSpecification.CURRENT_UTV_API_VERSION}).",
            )
        }

        // 3. Validate extension ID, name, providerName, and SemVer version
        val id = dto.id?.trim()?.lowercase(Locale.US).orEmpty()
        if (!safeIdRegex.matches(id)) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Invalid extension id '$id'. Must be 3–64 lowercase alphanumeric/dot/underscore/hyphen characters.",
            )
        }

        val name = dto.name?.trim().orEmpty()
        val providerName = dto.providerName?.trim().orEmpty()
        if (name.length < 2 || providerName.length < 2) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Manifest must specify both 'name' and 'provider_name'.",
            )
        }

        val version = dto.version?.trim().orEmpty()
        if (!semVerRegex.matches(version)) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Invalid semantic version '$version' (expected MAJOR.MINOR.PATCH).",
            )
        }

        // 4. Validate GitHub repository origin
        val declaredRepoUrl = dto.githubRepositoryUrl?.trim().orEmpty().ifBlank { expectedRepoUrl.orEmpty() }
        val repoValidation = GitHubExtensionUrlValidator.validateGitHubUrl(declaredRepoUrl)
        if (repoValidation is GitHubRepoValidationResult.Rejected) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Invalid github_repository_url: ${repoValidation.reason}",
            )
        }
        val normalizedRepoUrl = (repoValidation as GitHubRepoValidationResult.ValidRepoUrl).coordinate.normalizedRepoUrl

        // 5. Validate open-source / public-content SPDX license
        val license = dto.licenseSpdx?.trim()?.uppercase(Locale.US).orEmpty()
        if (license.isBlank() || license !in UtvExtensionSpecification.APPROVED_LICENSES) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Unverified or missing license_spdx '$license'. Allowed open licenses: ${UtvExtensionSpecification.APPROVED_LICENSES.joinToString(", ")}.",
            )
        }

        // 6. Validate icon and endpoint URLs (HTTPS-only, no binary code extensions)
        val iconUrl = dto.iconUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (iconUrl != null && !StreamUrlValidator.isValidPlayableUrl(iconUrl)) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Extension icon_url must use HTTPS.",
            )
        }

        val endpoints = dto.endpoints ?: ExtensionEndpointsDto()
        listOfNotNull(endpoints.baseUrl, endpoints.catalogUrl, endpoints.searchUrl, endpoints.healthUrl).forEach { endpointUrl ->
            if (!StreamUrlValidator.isValidPlayableUrl(endpointUrl)) {
                return ManifestParseResult.Incompatible(
                    status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                    reason = "All extension endpoints must use valid HTTPS URLs.",
                )
            }
            val lower = endpointUrl.lowercase(Locale.US)
            if (UtvExtensionSpecification.PROHIBITED_CODE_EXTENSIONS.any { lower.endsWith(it) }) {
                return ManifestParseResult.Incompatible(
                    status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                    reason = "Endpoint URL points to a prohibited executable binary.",
                )
            }
        }

        // 7. Capabilities & formats
        val capabilities = dto.capabilities.orEmpty()
            .mapNotNull { ExtensionCapability.fromId(it) }
            .toSet()
        if (capabilities.isEmpty()) {
            return ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Extension manifest must declare at least one valid UTV capability.",
            )
        }

        val contentTypes = dto.supportedContentTypes.orEmpty().mapNotNull { raw ->
            when (raw.trim().uppercase(Locale.US)) {
                "MOVIE", "MOVIES", "FILM" -> MediaType.MOVIE
                "TV_SERIES", "TV", "SERIES", "SHOWS" -> MediaType.TV_SERIES
                else -> null
            }
        }.distinct().ifEmpty { listOf(MediaType.MOVIE) }

        val streamFormats = dto.supportedStreamFormats.orEmpty().mapNotNull { raw ->
            when (raw.trim().uppercase(Locale.US)) {
                "HLS", "M3U8" -> StreamFormat.HLS
                "DASH", "MPD" -> StreamFormat.DASH
                "MP4" -> StreamFormat.MP4
                "WEBM" -> StreamFormat.WEBM
                "MKV" -> StreamFormat.MKV
                else -> null
            }
        }.toSet().ifEmpty { setOf(StreamFormat.HLS, StreamFormat.MP4) }

        val languages = dto.supportedLanguages.orEmpty()
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("eng") }

        val manifest = UtvExtensionManifest(
            id = id,
            name = name,
            providerName = providerName,
            version = version,
            schemaVersion = schemaVersion,
            minUtvApiVersion = minApi,
            description = dto.description?.trim().orEmpty().ifBlank { "UTV declarative GitHub extension." },
            iconUrl = iconUrl,
            githubRepositoryUrl = normalizedRepoUrl,
            manifestUrl = sourceManifestUrl,
            licenseSpdx = license,
            isBuiltIn = isBuiltIn,
            isDemo = dto.isDemo == true,
            authorizationType = dto.authorizationType?.trim().orEmpty().ifBlank { "PUBLIC_OPEN_CONTENT" },
            supportedLanguages = languages,
            supportedContentTypes = contentTypes,
            capabilities = capabilities,
            supportedStreamFormats = streamFormats,
            permissions = dto.permissions.orEmpty().ifEmpty {
                listOf("HTTPS Read-Only Access to Declared Provider Endpoints", "No Access to UTV Credentials or Local Storage")
            },
            privacyPolicySummary = dto.privacyPolicySummary?.trim().orEmpty().ifBlank {
                "Declarative read-only extension. Cannot access user tokens, Jellyfin credentials, or unrelated app data."
            },
            endpoints = endpoints,
            requiredHeaders = dto.requiredHeaders.orEmpty(),
            catalogItems = dto.catalogItems.orEmpty(),
            rawJson = rawJson,
        )

        return ManifestParseResult.Success(manifest)
    }

    fun compareSemanticVersions(currentVersion: String, candidateVersion: String): Int {
        val currentParts = currentVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val candidateParts = candidateVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(currentParts.size, candidateParts.size)
        for (i in 0 until maxLen) {
            val a = currentParts.getOrElse(i) { 0 }
            val b = candidateParts.getOrElse(i) { 0 }
            if (a != b) return b.compareTo(a) // > 0 means candidateVersion is newer
        }
        return 0
    }

    companion object {
        fun redactSecrets(input: String?): String {
            if (input.isNullOrBlank()) return ""
            return input
                .replace(Regex("Bearer\\s+[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
                .replace(Regex("api_key=[^&\\s]+", RegexOption.IGNORE_CASE), "api_key=[REDACTED]")
                .replace(Regex("token=[^&\\s]+", RegexOption.IGNORE_CASE), "token=[REDACTED]")
        }
    }
}

/**
 * Built-in UTV Extensions required by the architecture:
 * 1. Jellyfin Personal Media Server (Built-in Installed Provider)
 * 2. UTV Open Content Public-Domain & CC BY Provider (Built-in Installed Provider)
 * 3. UTV Sandbox Demo Extension (Clearly marked DEMO, mock metadata only, never resolves streams)
 */
object BuiltInExtensionCatalog {

    const val JELLYFIN_EXTENSION_ID = "utv.builtin.jellyfin"
    const val PUBLIC_DOMAIN_EXTENSION_ID = "utv.builtin.open_content"
    const val DEMO_SANDBOX_EXTENSION_ID = "utv.demo.sandbox_showcase"

    val JELLYFIN_MANIFEST_JSON: String = """
        {
          "schema_version": 1,
          "id": "$JELLYFIN_EXTENSION_ID",
          "name": "Jellyfin Media Server",
          "provider_name": "Jellyfin Personal Server",
          "version": "1.4.0",
          "min_utv_api_version": 1,
          "description": "Official built-in UTV extension connecting your self-hosted Jellyfin server with Direct Play, HLS transcoding, multi-audio (Telugu/Hindi/English), and resume sync.",
          "icon_url": "https://raw.githubusercontent.com/jellyfin/jellyfin-ux/master/branding/SVG/icon-transparent.svg",
          "github_repository_url": "https://github.com/jellyfin/jellyfin-sdk-kotlin",
          "license_spdx": "GPL-2.0",
          "is_demo": false,
          "authorization_type": "USER_AUTHENTICATED_SERVER",
          "supported_languages": ["tel", "tel_dub", "hin", "hin_dub", "eng", "eng_dub"],
          "supported_content_types": ["MOVIE", "TV_SERIES"],
          "capabilities": [
            "MOVIE_DISCOVERY",
            "TV_SERIES_DISCOVERY",
            "SEARCH",
            "MOVIE_DETAILS",
            "EPISODE_DETAILS",
            "LANGUAGE_METADATA",
            "SUBTITLE_METADATA",
            "AUTHORIZED_PLAYBACK_RESOLUTION"
          ],
          "supported_stream_formats": ["HLS", "DASH", "MP4", "MKV"],
          "permissions": [
            "HTTPS/LAN access to user-configured Jellyfin server only",
            "Hardware-backed Android Keystore token storage"
          ],
          "privacy_policy_summary": "Communicates exclusively with the Jellyfin server URL configured by the user.",
          "endpoints": {
            "base_url": "https://jellyfin.org",
            "health_url": "https://api.github.com/repos/jellyfin/jellyfin"
          }
        }
    """.trimIndent()

    val PUBLIC_DOMAIN_MANIFEST_JSON: String = """
        {
          "schema_version": 1,
          "id": "$PUBLIC_DOMAIN_EXTENSION_ID",
          "name": "UTV Open Cinema & Public-Domain Catalogue",
          "provider_name": "Blender Studio / Wikimedia / Archive Open Content",
          "version": "1.3.0",
          "min_utv_api_version": 1,
          "description": "Legitimate Creative Commons (CC BY) and Public-Domain open-content provider supplying verified HLS, DASH, and MP4 streams and multi-language subtitles.",
          "icon_url": "https://video.blender.org/lazy-static/previews/e8b2517d-18aa-4475-875d-3fb529f6197b.jpg",
          "github_repository_url": "https://github.com/hansonds/PHOENIXA",
          "license_spdx": "CC-BY-4.0",
          "is_demo": false,
          "authorization_type": "PUBLIC_OPEN_CONTENT",
          "supported_languages": ["tel", "hin", "eng"],
          "supported_content_types": ["MOVIE", "TV_SERIES"],
          "capabilities": [
            "MOVIE_DISCOVERY",
            "TV_SERIES_DISCOVERY",
            "SEARCH",
            "MOVIE_DETAILS",
            "EPISODE_DETAILS",
            "LANGUAGE_METADATA",
            "SUBTITLE_METADATA",
            "AUTHORIZED_PLAYBACK_RESOLUTION"
          ],
          "supported_stream_formats": ["HLS", "DASH", "MP4", "WEBM"],
          "permissions": [
            "Read-only HTTPS access to Blender PeerTube, Wikimedia Commons, NASA, and Internet Archive open APIs"
          ],
          "privacy_policy_summary": "Zero user data collection; accesses only public-domain and Creative Commons media repositories.",
          "endpoints": {
            "base_url": "https://video.blender.org/api/v1",
            "catalog_url": "https://video.blender.org/api/v1/videos",
            "search_url": "https://video.blender.org/api/v1/search/videos",
            "health_url": "https://video.blender.org/api/v1/videos?count=1"
          },
          "catalog_items": [
            {
              "id": "ext_open_charge_2022",
              "title": "Charge",
              "media_type": "MOVIE",
              "overview": "In a dystopian arctic facility, an elderly cybernetic saboteur breaks into a high-energy battery plant. Official Blender Studio Creative Commons film.",
              "release_year": 2022,
              "duration_minutes": 4,
              "primary_language": "eng",
              "verified_audio_languages": ["eng"],
              "verified_subtitle_languages": ["tel", "hin", "eng"],
              "is_dubbed_verified": false,
              "genres": ["Sci-Fi", "Action", "Animation"],
              "poster_url": "https://video.blender.org/lazy-static/previews/5413e220-5852-49e2-b107-481343a68f22.jpg",
              "backdrop_url": "https://video.blender.org/lazy-static/previews/5413e220-5852-49e2-b107-481343a68f22.jpg",
              "license_label": "Creative Commons Attribution 4.0 (Blender Studio)",
              "streams": [
                {
                  "url": "https://archive.org/download/charge-blender-open-movie/Charge%20-%20Blender%20Open%20Movie.mp4",
                  "format": "MP4",
                  "quality_label": "1080p HD MP4",
                  "license_label": "CC BY 4.0 (Blender Studio)",
                  "audio_languages": ["eng"]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    val DEMO_SANDBOX_MANIFEST_JSON: String = """
        {
          "schema_version": 1,
          "id": "$DEMO_SANDBOX_EXTENSION_ID",
          "name": "DEMO — UTV Manifest Reference Sample",
          "provider_name": "DEMO (Mock Metadata Only — Not a Streaming Provider)",
          "version": "1.0.0",
          "min_utv_api_version": 1,
          "description": "DEMO ONLY: Sample demonstration extension illustrating the UTV declarative GitHub manifest specification. Uses mock metadata only and never provides video streams.",
          "icon_url": "https://raw.githubusercontent.com/github/explore/main/topics/kotlin/kotlin.png",
          "github_repository_url": "https://github.com/hansonds/PHOENIXA",
          "license_spdx": "MIT",
          "is_demo": true,
          "authorization_type": "DEMO_MOCK_METADATA_ONLY",
          "supported_languages": ["tel", "hin", "eng"],
          "supported_content_types": ["MOVIE", "TV_SERIES"],
          "capabilities": [
            "MOVIE_DISCOVERY",
            "TV_SERIES_DISCOVERY",
            "SEARCH",
            "LANGUAGE_METADATA"
          ],
          "supported_stream_formats": ["HLS"],
          "permissions": [
            "DEMO mode: No network streaming, no external playback, mock metadata inspection only"
          ],
          "privacy_policy_summary": "Demonstration sandbox with zero network stream resolution.",
          "endpoints": {
            "base_url": "https://raw.githubusercontent.com/hansonds/PHOENIXA/main"
          },
          "catalog_items": [
            {
              "id": "demo_telugu_sample_metadata",
              "title": "[DEMO] Amaravati Chronicles (Sample Metadata)",
              "media_type": "MOVIE",
              "overview": "DEMO METADATA ONLY: This entry demonstrates how a GitHub UTV extension manifest declares regional Telugu/Hindi/English metadata without claiming playable streams.",
              "release_year": 2025,
              "duration_minutes": 128,
              "primary_language": "tel",
              "verified_audio_languages": [],
              "verified_subtitle_languages": [],
              "is_dubbed_verified": false,
              "genres": ["Drama", "Demo"],
              "license_label": "DEMO Metadata Only (Unplayable)",
              "streams": []
            }
          ]
        }
    """.trimIndent()

    fun buildDefaultEntities(parser: ExtensionManifestParser): List<InstalledExtensionEntity> {
        val rawList = listOf(
            Triple(JELLYFIN_MANIFEST_JSON, "https://github.com/jellyfin/jellyfin-sdk-kotlin/utv-extension.json", true),
            Triple(PUBLIC_DOMAIN_MANIFEST_JSON, "https://github.com/hansonds/PHOENIXA/utv-extension.json", true),
            Triple(DEMO_SANDBOX_MANIFEST_JSON, "https://github.com/hansonds/PHOENIXA/demo-extension.json", true),
        )
        return rawList.mapNotNull { (json, url, builtIn) ->
            val parsed = parser.parseAndValidate(
                rawJson = json,
                sourceManifestUrl = url,
                isBuiltIn = builtIn,
            )
            if (parsed is ManifestParseResult.Success) {
                manifestToEntity(
                    manifest = parsed.manifest,
                    isInstalled = true,
                    isEnabled = !parsed.manifest.isDemo, // Demo starts disabled for catalog blending by default, clearly marked DEMO
                    healthStatus = if (parsed.manifest.isDemo) ExtensionHealthStatus.DEMO_MODE else ExtensionHealthStatus.HEALTHY,
                    healthMessage = if (parsed.manifest.isDemo) {
                        "DEMO Sandbox (Mock metadata only — never resolves video streams)"
                    } else {
                        "Built-in UTV provider active and verified"
                    },
                )
            } else {
                null
            }
        }
    }

    fun manifestToEntity(
        manifest: UtvExtensionManifest,
        isInstalled: Boolean,
        isEnabled: Boolean,
        healthStatus: ExtensionHealthStatus = ExtensionHealthStatus.UNCHECKED,
        healthMessage: String = "Ready",
        healthLatencyMs: Long = 0L,
        availableUpdateVersion: String? = null,
    ): InstalledExtensionEntity {
        return InstalledExtensionEntity(
            extensionId = manifest.id,
            name = manifest.name,
            providerName = manifest.providerName,
            version = manifest.version,
            schemaVersion = manifest.schemaVersion,
            minUtvApiVersion = manifest.minUtvApiVersion,
            description = manifest.description,
            iconUrl = manifest.iconUrl,
            githubRepoUrl = manifest.githubRepositoryUrl,
            manifestUrl = manifest.manifestUrl,
            licenseSpdx = manifest.licenseSpdx,
            isBuiltIn = manifest.isBuiltIn,
            isDemo = manifest.isDemo,
            isInstalled = isInstalled,
            isEnabled = isEnabled,
            supportedLanguagesCsv = manifest.supportedLanguages.joinToString(","),
            supportedContentTypesCsv = manifest.supportedContentTypes.joinToString(",") { it.name },
            capabilitiesCsv = manifest.capabilities.joinToString(",") { it.id },
            supportedFormatsCsv = manifest.supportedStreamFormats.joinToString(",") { it.name },
            rawManifestJson = manifest.rawJson,
            lastHealthStatus = healthStatus.name,
            lastHealthMessage = healthMessage,
            lastHealthLatencyMs = healthLatencyMs,
            lastHealthCheckedAt = System.currentTimeMillis(),
            availableUpdateVersion = availableUpdateVersion,
        )
    }
}
