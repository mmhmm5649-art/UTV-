package com.example.data.extension

import androidx.compose.runtime.Immutable
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaType
import com.example.domain.model.StreamFormat
import com.squareup.moshi.Json
import java.net.URI
import java.util.Locale

/**
 * UTV Declarative Extension Manifest Specification v1.0.
 *
 * Security & Compliance Rules:
 * - GitHub repositories (`https://github.com/<owner>/<repo>`) and `https://raw.githubusercontent.com/<owner>/<repo>/...`
 *   are the ONLY supported remote discovery and installation origins.
 * - Extensions are 100% declarative JSON manifests. Arbitrary remote code execution (`.apk`, `.jar`, `.dex`,
 *   `.so`, `.class`, `.kts`, `.js`) is strictly prohibited.
 * - All endpoints, icons, and stream URLs must use HTTPS.
 */
object UtvExtensionSpecification {
    const val CURRENT_SCHEMA_VERSION: Int = 1
    const val CURRENT_UTV_API_VERSION: Int = 1
    const val MAX_MANIFEST_BYTES: Long = 256 * 1024L // 256 KB strict cap

    val CANONICAL_MANIFEST_PATHS = listOf(
        "utv-extension.json",
        "extension.json",
        ".utv/extension.json",
    )

    val ALLOWED_GITHUB_HOSTS = setOf(
        "github.com",
        "www.github.com",
        "api.github.com",
        "raw.githubusercontent.com",
    )

    val PROHIBITED_CODE_EXTENSIONS = listOf(
        ".apk",
        ".jar",
        ".dex",
        ".so",
        ".class",
        ".kts",
        ".sh",
        ".exe",
        ".dll",
    )

    val APPROVED_LICENSES = setOf(
        "MIT",
        "APACHE-2.0",
        "GPL-2.0",
        "GPL-3.0",
        "BSD-2-CLAUSE",
        "BSD-3-CLAUSE",
        "MPL-2.0",
        "CC-BY-4.0",
        "CC-BY-3.0",
        "CC-BY-2.5",
        "CC0-1.0",
        "PUBLIC-DOMAIN",
        "UNLICENSE",
    )

    const val SPECIFICATION_SUMMARY = """
UTV Declarative Extension Manifest v1 (`utv-extension.json`)
• Discovery Source: Public GitHub repositories ONLY (https://github.com/<owner>/<repo>)
• Format: Declarative JSON (`schema_version: 1`, `min_utv_api_version: 1`)
• Prohibited: APK, JAR, DEX, SO, or arbitrary remote executable code
• Required Fields: id, name, provider_name, version, license_spdx, github_repository_url, capabilities, endpoints
"""
}

@Immutable
enum class ExtensionCapability(val id: String, val label: String) {
    MOVIE_DISCOVERY("MOVIE_DISCOVERY", "Movie Discovery"),
    TV_SERIES_DISCOVERY("TV_SERIES_DISCOVERY", "TV Series Discovery"),
    SEARCH("SEARCH", "Search"),
    MOVIE_DETAILS("MOVIE_DETAILS", "Movie Details"),
    EPISODE_DETAILS("EPISODE_DETAILS", "Episode Details"),
    LANGUAGE_METADATA("LANGUAGE_METADATA", "Language Metadata"),
    SUBTITLE_METADATA("SUBTITLE_METADATA", "Subtitle Metadata"),
    AUTHORIZED_PLAYBACK_RESOLUTION("AUTHORIZED_PLAYBACK_RESOLUTION", "Authorised Playback Resolution"),
    ;

    companion object {
        fun fromId(raw: String): ExtensionCapability? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }
    }
}

@Immutable
enum class ExtensionCompatibilityStatus(val label: String) {
    COMPATIBLE("Compatible (UTV API v1)"),
    REQUIRES_ADAPTER_CONVERSION("Requires UTV Manifest Adapter"),
    INCOMPATIBLE_API_VERSION("Incompatible UTV API Version"),
    UNTRUSTED_OR_INVALID("Rejected / Invalid Manifest"),
}

@Immutable
enum class ExtensionInstallationStatus(val label: String) {
    INSTALLED_BUILT_IN("Built-in (Installed)"),
    INSTALLED_GITHUB("Installed (GitHub)"),
    INSTALLED_DIRECT_CODE("Installed (Direct Code SDK)"),
    AVAILABLE("Available to Install"),
    UPDATE_AVAILABLE("Update Available"),
    DISABLED("Installed (Disabled)"),
}

@Immutable
enum class ExtensionHealthStatus(val label: String) {
    HEALTHY("Healthy"),
    DEGRADED("Degraded"),
    UNREACHABLE("Unreachable / Offline"),
    DEMO_MODE("Demo Sandbox (Mock Metadata Only)"),
    UNCHECKED("Not Checked Yet"),
}

/**
 * Raw JSON DTO for `utv-extension.json` parsed via Moshi.
 */
data class UtvExtensionManifestDto(
    @Json(name = "schema_version") val schemaVersion: Int? = null,
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "provider_name") val providerName: String? = null,
    @Json(name = "version") val version: String? = null,
    @Json(name = "min_utv_api_version") val minUtvApiVersion: Int? = 1,
    @Json(name = "description") val description: String? = null,
    @Json(name = "icon_url") val iconUrl: String? = null,
    @Json(name = "github_repository_url") val githubRepositoryUrl: String? = null,
    @Json(name = "license_spdx") val licenseSpdx: String? = null,
    @Json(name = "is_demo") val isDemo: Boolean? = false,
    @Json(name = "authorization_type") val authorizationType: String? = "PUBLIC_OPEN_CONTENT",
    @Json(name = "supported_languages") val supportedLanguages: List<String>? = null,
    @Json(name = "supported_content_types") val supportedContentTypes: List<String>? = null,
    @Json(name = "capabilities") val capabilities: List<String>? = null,
    @Json(name = "supported_stream_formats") val supportedStreamFormats: List<String>? = null,
    @Json(name = "permissions") val permissions: List<String>? = null,
    @Json(name = "privacy_policy_summary") val privacyPolicySummary: String? = null,
    @Json(name = "endpoints") val endpoints: ExtensionEndpointsDto? = null,
    @Json(name = "required_headers") val requiredHeaders: Map<String, String>? = null,
    @Json(name = "catalog_items") val catalogItems: List<ExtensionCatalogItemDto>? = null,
    @Json(name = "code_payload_url") val codePayloadUrl: String? = null,
    @Json(name = "apk_url") val apkUrl: String? = null,
    @Json(name = "dex_url") val dexUrl: String? = null,
)

data class ExtensionEndpointsDto(
    @Json(name = "base_url") val baseUrl: String? = null,
    @Json(name = "catalog_url") val catalogUrl: String? = null,
    @Json(name = "search_url") val searchUrl: String? = null,
    @Json(name = "health_url") val healthUrl: String? = null,
)

data class ExtensionCatalogItemDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "tmdb_id") val tmdbId: Int? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "media_type") val mediaType: String? = "MOVIE",
    @Json(name = "overview") val overview: String? = null,
    @Json(name = "release_year") val releaseYear: Int? = null,
    @Json(name = "duration_minutes") val durationMinutes: Int? = null,
    @Json(name = "primary_language") val primaryLanguage: String? = "eng",
    @Json(name = "verified_audio_languages") val verifiedAudioLanguages: List<String>? = null,
    @Json(name = "verified_subtitle_languages") val verifiedSubtitleLanguages: List<String>? = null,
    @Json(name = "is_dubbed_verified") val isDubbedVerified: Boolean? = false,
    @Json(name = "genres") val genres: List<String>? = null,
    @Json(name = "poster_url") val posterUrl: String? = null,
    @Json(name = "backdrop_url") val backdropUrl: String? = null,
    @Json(name = "license_label") val licenseLabel: String? = null,
    @Json(name = "streams") val streams: List<ExtensionStreamDto>? = null,
    @Json(name = "episodes") val episodes: List<ExtensionEpisodeDto>? = null,
)

data class ExtensionEpisodeDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "season_number") val seasonNumber: Int? = 1,
    @Json(name = "episode_number") val episodeNumber: Int? = 1,
    @Json(name = "title") val title: String? = null,
    @Json(name = "overview") val overview: String? = null,
    @Json(name = "runtime_minutes") val runtimeMinutes: Int? = null,
    @Json(name = "still_url") val stillUrl: String? = null,
    @Json(name = "streams") val streams: List<ExtensionStreamDto>? = null,
)

data class ExtensionStreamDto(
    @Json(name = "url") val url: String? = null,
    @Json(name = "format") val format: String? = "HLS",
    @Json(name = "quality_label") val qualityLabel: String? = "1080p",
    @Json(name = "license_label") val licenseLabel: String? = null,
    @Json(name = "audio_languages") val audioLanguages: List<String>? = null,
    @Json(name = "subtitles") val subtitles: List<ExtensionSubtitleDto>? = null,
    @Json(name = "headers") val headers: Map<String, String>? = null,
    @Json(name = "expires_at_epoch_sec") val expiresAtEpochSec: Long? = null,
)

data class ExtensionSubtitleDto(
    @Json(name = "url") val url: String? = null,
    @Json(name = "language_code") val languageCode: String? = "eng",
    @Json(name = "label") val label: String? = "English",
    @Json(name = "mime_type") val mimeType: String? = "text/vtt",
)

/**
 * Validated, immutable domain model for a UTV Extension Manifest.
 */
@Immutable
data class UtvExtensionManifest(
    val id: String,
    val name: String,
    val providerName: String,
    val version: String,
    val schemaVersion: Int,
    val minUtvApiVersion: Int,
    val description: String,
    val iconUrl: String?,
    val githubRepositoryUrl: String,
    val manifestUrl: String,
    val licenseSpdx: String,
    val isBuiltIn: Boolean,
    val isDemo: Boolean,
    val authorizationType: String,
    val supportedLanguages: List<String>,
    val supportedContentTypes: List<MediaType>,
    val capabilities: Set<ExtensionCapability>,
    val supportedStreamFormats: Set<StreamFormat>,
    val permissions: List<String>,
    val privacyPolicySummary: String,
    val endpoints: ExtensionEndpointsDto,
    val requiredHeaders: Map<String, String>,
    val catalogItems: List<ExtensionCatalogItemDto>,
    val rawJson: String,
) {
    val isDirectCodeImport: Boolean
        get() = manifestUrl.startsWith("utv-sandbox://", ignoreCase = true) ||
            githubRepositoryUrl.contains("/utv-sandbox/direct-code-import", ignoreCase = true)
}

/**
 * Complete UI & domain record for an extension card in Extension Store / Installed / Updates / Details.
 */
@Immutable
data class ExtensionRecord(
    val manifest: UtvExtensionManifest,
    val isInstalled: Boolean,
    val isEnabled: Boolean,
    val compatibilityStatus: ExtensionCompatibilityStatus,
    val installationStatus: ExtensionInstallationStatus,
    val healthStatus: ExtensionHealthStatus,
    val healthMessage: String,
    val healthLatencyMs: Long,
    val lastHealthCheckedAt: Long,
    val availableUpdateVersion: String? = null,
    val customEndpointOverride: String? = null,
    val preferredLanguageCode: String = "tel",
    val allowCrossProviderTmdbMatch: Boolean = true,
    val requestTimeoutMs: Long = 10_000L,
) {
    val id: String get() = manifest.id
    val name: String get() = manifest.name
    val providerName: String get() = manifest.providerName
    val version: String get() = manifest.version
    val isBuiltIn: Boolean get() = manifest.isBuiltIn
    val isDemo: Boolean get() = manifest.isDemo
    val isDirectCodeImport: Boolean get() = manifest.isDirectCodeImport

    val formattedLanguages: String
        get() = manifest.supportedLanguages.joinToString(", ") { code ->
            when (code.lowercase(Locale.US)) {
                "tel", "te", "telugu" -> "Telugu"
                "tel_dub", "te_dub", "telugu_dubbed" -> "Telugu Dubbed"
                "hin", "hi", "hindi" -> "Hindi"
                "hin_dub", "hi_dub", "hindi_dubbed" -> "Hindi Dubbed"
                "eng", "en", "english" -> "English"
                "eng_dub", "en_dub", "english_dubbed" -> "English Dubbed"
                else -> code.uppercase(Locale.US)
            }
        }

    val formattedContentTypes: String
        get() = manifest.supportedContentTypes.joinToString(" • ") { it.label }

    val formattedFormats: String
        get() = manifest.supportedStreamFormats.joinToString(", ") { it.label }
}

/**
 * Parsed and security-validated GitHub repository Coordinate.
 * Enforces that ONLY public GitHub HTTPS links (`github.com` or `raw.githubusercontent.com`) are accepted.
 */
@Immutable
data class GitHubRepoCoordinate(
    val owner: String,
    val repo: String,
    val branch: String = "main",
    val explicitManifestPath: String? = null,
    val normalizedRepoUrl: String = "https://github.com/$owner/$repo",
) {
    fun buildRawManifestCandidateUrls(defaultBranch: String = branch): List<String> {
        if (!explicitManifestPath.isNullOrBlank()) {
            return listOf("https://raw.githubusercontent.com/$owner/$repo/$defaultBranch/${explicitManifestPath.trimStart('/')}")
        }
        return UtvExtensionSpecification.CANONICAL_MANIFEST_PATHS.map { path ->
            "https://raw.githubusercontent.com/$owner/$repo/$defaultBranch/$path"
        }
    }
}

sealed interface GitHubRepoValidationResult {
    data class ValidRepoUrl(val coordinate: GitHubRepoCoordinate) : GitHubRepoValidationResult
    data class Rejected(val reason: String) : GitHubRepoValidationResult
}

/**
 * Validates that a user-entered URL is strictly a public GitHub HTTPS repository or raw manifest URL
 * and rejects non-HTTPS, non-GitHub, or executable binary URLs.
 */
object GitHubExtensionUrlValidator {

    private val SAFE_SEGMENT_REGEX = Regex("^[A-Za-z0-9._\\-]+$")

    fun validateGitHubUrl(rawInput: String?): GitHubRepoValidationResult {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isBlank()) {
            return GitHubRepoValidationResult.Rejected("Enter a public GitHub repository HTTPS URL (e.g. https://github.com/owner/repo).")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return GitHubRepoValidationResult.Rejected("Malformed URL. Must be a valid HTTPS GitHub repository link.")
        }

        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "https") {
            return GitHubRepoValidationResult.Rejected("HTTPS is mandatory. Insecure HTTP or custom schemes are rejected.")
        }

        if (!uri.userInfo.isNullOrBlank()) {
            return GitHubRepoValidationResult.Rejected("Embedded credentials in GitHub URLs are prohibited.")
        }

        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host !in UtvExtensionSpecification.ALLOWED_GITHUB_HOSTS) {
            return GitHubRepoValidationResult.Rejected(
                "Only public GitHub repositories (github.com / raw.githubusercontent.com) are permitted as extension sources.",
            )
        }

        val lowerPath = uri.path?.lowercase(Locale.US).orEmpty()
        if (UtvExtensionSpecification.PROHIBITED_CODE_EXTENSIONS.any { lowerPath.endsWith(it) }) {
            return GitHubRepoValidationResult.Rejected(
                "Security Policy Violation: Binary or executable files (.apk, .jar, .dex, .so) cannot be loaded as UTV extensions.",
            )
        }

        val segments = uri.path
            .orEmpty()
            .trim('/')
            .split('/')
            .filter { it.isNotBlank() }

        if (segments.size < 2) {
            return GitHubRepoValidationResult.Rejected("GitHub URL must include both repository owner and repository name (https://github.com/owner/repo).")
        }

        val owner = segments[0]
        val repo = segments[1].removeSuffix(".git")
        if (!SAFE_SEGMENT_REGEX.matches(owner) || !SAFE_SEGMENT_REGEX.matches(repo)) {
            return GitHubRepoValidationResult.Rejected("Invalid GitHub owner or repository name.")
        }

        return when (host) {
            "raw.githubusercontent.com" -> {
                if (segments.size < 4) {
                    return GitHubRepoValidationResult.Rejected("Raw GitHub manifest URL must include branch and JSON file path.")
                }
                val branch = segments[2]
                val manifestPath = segments.drop(3).joinToString("/")
                if (!manifestPath.endsWith(".json", ignoreCase = true)) {
                    return GitHubRepoValidationResult.Rejected("Extension manifest on raw.githubusercontent.com must be a declarative .json file.")
                }
                GitHubRepoValidationResult.ValidRepoUrl(
                    GitHubRepoCoordinate(
                        owner = owner,
                        repo = repo,
                        branch = branch,
                        explicitManifestPath = manifestPath,
                    ),
                )
            }

            else -> {
                // Standard https://github.com/<owner>/<repo> or https://github.com/<owner>/<repo>/blob/<branch>/<path.json>
                var branch = "main"
                var explicitPath: String? = null
                if (segments.size >= 5 && (segments[2] == "blob" || segments[2] == "tree")) {
                    branch = segments[3]
                    val candidatePath = segments.drop(4).joinToString("/")
                    if (candidatePath.endsWith(".json", ignoreCase = true)) {
                        explicitPath = candidatePath
                    }
                } else if (segments.size >= 4 && segments[2] == "tree") {
                    branch = segments[3]
                }
                GitHubRepoValidationResult.ValidRepoUrl(
                    GitHubRepoCoordinate(
                        owner = owner,
                        repo = repo,
                        branch = branch,
                        explicitManifestPath = explicitPath,
                    ),
                )
            }
        }
    }
}
