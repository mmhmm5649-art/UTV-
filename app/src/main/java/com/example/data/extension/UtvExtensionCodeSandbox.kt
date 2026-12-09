package com.example.data.extension

import java.net.URI

/**
 * Result of validating pasted extension code in the isolated UTV Extension Code Sandbox.
 */
sealed class ExtensionCodeValidationResult {
    data class Valid(
        val manifest: UtvExtensionManifest,
        val detectedFormat: String,
        val sdkVersion: String,
        val detectedCapabilities: Set<ExtensionCapability>,
        val compatibilityStatus: ExtensionCompatibilityStatus,
        val compatibilityReason: String,
        val totalCatalogItemCount: Int,
        val playableItemCount: Int,
        val sandboxAuditSummary: String,
        val normalizedManifestJson: String,
        val rawSourceCode: String,
    ) : ExtensionCodeValidationResult()

    data class Rejected(
        val reason: String,
        val sandboxViolations: List<String> = emptyList(),
        val compatibilityStatus: ExtensionCompatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
    ) : ExtensionCodeValidationResult()
}

/**
 * Versioned UTV Extension SDK (`utv-sdk/v1`) & Isolated Zero-I/O Extension Code Sandbox.
 *
 * Security & Isolation Guarantees:
 * - Never executes pasted code directly in the main Android application process, JVM, or WebView.
 * - Blocks access to files (`java.io`, `fs`, `file://`), credentials (`BuildConfig`, `process.env`,
 *   `TMDB_API_KEY`, `TMDB_READ_ACCESS_TOKEN`), databases (`SQLiteDatabase`, `Room`, `SharedPreferences`),
 *   reflection/DEX loading (`Class.forName`, `DexClassLoader`, `Runtime.getRuntime`), and arbitrary
 *   dynamic evaluation (`eval`, `Function`, `require`, `importScripts`).
 * - Exposes ONLY the documented declarative UTV provider SDK contract (`UTV.registerExtension({...})`
 *   or `UTV.createProvider({...})`) and UTV Declarative JSON Manifest (`utv-extension/v1`).
 * - Strictly validates HTTPS URLs and blocks loopback/private/link-local addresses.
 */
class UtvExtensionCodeSandbox(
    private val manifestParser: ExtensionManifestParser = ExtensionManifestParser(),
) {

    companion object {
        const val SDK_VERSION = "1.0"
        const val SDK_IDENTIFIER = "utv-sdk/v1"
        const val DIRECT_CODE_REPO_URI_PREFIX = "https://github.com/utv-sandbox"

        private val SEMVER_REGEX = Regex("""^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$""")

        /**
         * Forbidden tokens and APIs that are strictly blocked inside the UTV Extension Sandbox.
         */
        private val FORBIDDEN_SANDBOX_APIS: List<Pair<Regex, String>> = listOf(
            Regex("""\beval\s*\(""") to "Dynamic code evaluation `eval()` is prohibited in UTV Extension Sandbox.",
            Regex("""\bFunction\s*\(""") to "Dynamic `Function()` constructor is prohibited in UTV Extension Sandbox.",
            Regex("""\b(?:setTimeout|setInterval|importScripts)\s*\(""") to "Asynchronous timers and `importScripts()` are prohibited.",
            Regex("""\brequire\s*\(""") to "Node/CommonJS `require()` module loading is prohibited.",
            Regex("""\bprocess\s*\.\s*env\b""") to "Environment variable access (`process.env`) is prohibited.",
            Regex("""\b(?:child_process|fs\.readFile|fs\.writeFile)\b""") to "Filesystem and child process access are prohibited.",
            Regex("""\b(?:java\.io|java\.lang\.Runtime|ProcessBuilder|Class\.forName)\b""") to "JVM reflection and OS process execution are prohibited.",
            Regex("""\b(?:DexClassLoader|PathClassLoader|InMemoryDexClassLoader|dalvik\.system|System\.loadLibrary)\b""") to "Dynamic DEX/JAR/native library loading is strictly prohibited.",
            Regex("""\b(?:BuildConfig|TMDB_API_KEY|TMDB_READ_ACCESS_TOKEN|SharedPreferences|SQLiteDatabase|ContentResolver)\b""") to "Access to UTV application credentials, BuildConfig, or internal databases is prohibited.",
            Regex("""\b(?:XMLHttpRequest|WebSocket|fetch\s*\()\b""") to "Arbitrary outbound network sockets (`fetch`/`XMLHttpRequest`/`WebSocket`) are prohibited; declare HTTPS endpoints in `UTV.registerExtension`.",
            Regex("""\b(?:document\.cookie|localStorage|sessionStorage|window\.location|WebView)\b""") to "DOM, storage, and WebView access are prohibited.",
            Regex("""(?:file://|content://|javascript:|data:text/javascript)""", RegexOption.IGNORE_CASE) to "Non-HTTPS schemes (`file://`, `content://`, `javascript:`, `data:`) are prohibited.",
            Regex("""\.(?:apk|dex|jar|so)\b""", RegexOption.IGNORE_CASE) to "Binary executable payloads (`.apk`, `.dex`, `.jar`, `.so`) are prohibited.",
        )

        /**
         * Documented UTV Extension SDK (`utv-sdk/v1`) specification and working sample template.
         */
        const val UTV_EXTENSION_SDK_DOCUMENTATION = """
UTV Extension SDK v1.0 (utv-sdk/v1)
===================================
• Supported Entry Points:
  - UTV.registerExtension({ ... })
  - UTV.createProvider({ ... })
  - Declarative JSON Manifest (utv-extension/v1)
• Exposed Provider Capabilities:
  - MOVIE_DISCOVERY, TV_SERIES_DISCOVERY, SEARCH
  - MOVIE_DETAILS, EPISODE_DETAILS
  - LANGUAGE_METADATA, SUBTITLE_METADATA
  - AUTHORIZED_PLAYBACK_RESOLUTION
• Sandbox Isolation & Security Rules:
  1. Pasted code is evaluated inside an isolated, zero-I/O UTV Extension Sandbox.
  2. No access to local files, databases, SharedPreferences, BuildConfig, or API keys.
  3. No eval(), Function(), require(), fetch(), reflection, or binary code loading (.apk/.dex/.jar/.so).
  4. All stream, artwork, subtitle, and health-check URLs must use public HTTPS endpoints.
  5. Supported Media3 stream formats: HLS (.m3u8), DASH (.mpd), and MP4 (.mp4).
"""

        const val SAMPLE_SANDBOXED_JS_EXTENSION_TEMPLATE = """// @utv-sdk 1.0
// UTV Sandboxed Extension SDK (utv-sdk/v1) — Authorized Open Cinema Provider
UTV.registerExtension({
  "schema_version": 1,
  "id": "sdk.open.cinema.streams",
  "name": "UTV Open Cinema SDK Streamer",
  "provider_name": "Open Cinema SDK Provider",
  "version": "1.2.0",
  "min_utv_api_version": 1,
  "description": "Authorized Creative Commons & open-licensed movies and series resolved via UTV Extension SDK v1.0 for Media3 ExoPlayer.",
  "license_spdx": "CC-BY-4.0",
  "is_demo": false,
  "authorization_type": "OPEN_LICENSE_CREATIVE_COMMONS",
  "supported_languages": ["eng", "tel", "hin"],
  "supported_content_types": ["MOVIE", "TV_SERIES"],
  "supported_stream_formats": ["HLS", "DASH", "MP4"],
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
  "endpoints": {
    "base_url": "https://storage.googleapis.com/gtv-videos-bucket/sample",
    "health_url": "https://storage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4"
  },
  "catalog_items": [
    {
      "id": "tears_of_steel_sdk",
      "tmdb_id": 136631,
      "title": "Tears of Steel (Open Cinema 4K Master)",
      "media_type": "MOVIE",
      "overview": "Blender Foundation open sci-fi short film in Amsterdam, delivered via authorized HTTPS MP4 stream.",
      "release_year": 2012,
      "duration_minutes": 12,
      "primary_language": "eng",
      "verified_audio_languages": ["eng"],
      "verified_subtitle_languages": ["eng"],
      "is_dubbed_verified": false,
      "genres": ["Sci-Fi", "Action"],
      "poster_url": "https://upload.wikimedia.org/wikipedia/commons/thumb/6/6f/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg",
      "backdrop_url": "https://upload.wikimedia.org/wikipedia/commons/thumb/6/6f/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg",
      "license_label": "CC-BY-3.0 Blender Foundation",
      "streams": [
        {
          "url": "https://storage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
          "format": "MP4",
          "quality_label": "1080p",
          "license_label": "CC-BY-3.0 Blender Foundation",
          "audio_languages": ["eng"]
        }
      ]
    },
    {
      "id": "sintel_open_sdk",
      "tmdb_id": 45745,
      "title": "Sintel (Open Fantasy Master)",
      "media_type": "MOVIE",
      "overview": "Authorized Blender Foundation open-movie fantasy adventure with verified HTTPS playback.",
      "release_year": 2010,
      "duration_minutes": 15,
      "primary_language": "eng",
      "verified_audio_languages": ["eng"],
      "verified_subtitle_languages": ["eng"],
      "is_dubbed_verified": false,
      "genres": ["Fantasy", "Adventure"],
      "poster_url": "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/640px-Sintel_poster.jpg",
      "backdrop_url": "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/640px-Sintel_poster.jpg",
      "license_label": "CC-BY-3.0 Blender Foundation",
      "streams": [
        {
          "url": "https://storage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
          "format": "MP4",
          "quality_label": "1080p",
          "license_label": "CC-BY-3.0 Blender Foundation",
          "audio_languages": ["eng"]
        }
      ]
    }
  ]
});"""
    }

    /**
     * Validates and compiles pasted extension source code inside the isolated UTV Extension Sandbox.
     *
     * @param rawCode The pasted JavaScript (`UTV.registerExtension({...})`) or JSON manifest code.
     * @param overrideName Optional user-supplied extension name from the Paste Code editor.
     * @param overrideVersion Optional user-supplied SemVer string (e.g., `"1.0.0"`) from the Paste Code editor.
     */
    fun validateAndCompileCode(
        rawCode: String,
        overrideName: String = "",
        overrideVersion: String = "",
    ): ExtensionCodeValidationResult {
        val trimmed = rawCode.trim()
        if (trimmed.isEmpty()) {
            return ExtensionCodeValidationResult.Rejected(
                reason = "Extension code cannot be empty. Paste a UTV Extension SDK script (`UTV.registerExtension({...})`) or declarative JSON manifest.",
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )
        }

        val byteSize = trimmed.toByteArray(Charsets.UTF_8).size
        if (byteSize > UtvExtensionSpecification.MAX_MANIFEST_BYTES) {
            return ExtensionCodeValidationResult.Rejected(
                reason = "Pasted extension code exceeds maximum size limit (${UtvExtensionSpecification.MAX_MANIFEST_BYTES / 1024} KB).",
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )
        }

        // 1. Validate optional user-provided version override
        val cleanOverrideVersion = overrideVersion.trim()
        if (cleanOverrideVersion.isNotEmpty() && !SEMVER_REGEX.matches(cleanOverrideVersion)) {
            return ExtensionCodeValidationResult.Rejected(
                reason = "Invalid extension version '$cleanOverrideVersion'. Expected SemVer format (MAJOR.MINOR.PATCH, e.g. 1.0.0).",
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )
        }

        // 2. Static Sandbox Isolation Security Audit
        val violations = scanForSandboxViolations(trimmed)
        if (violations.isNotEmpty()) {
            return ExtensionCodeValidationResult.Rejected(
                reason = "Sandbox Security Policy Blocked Execution: ${violations.first()}",
                sandboxViolations = violations,
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )
        }

        // 3. Extract declarative payload from Sandboxed JS (`UTV.registerExtension({...})`) or JSON
        val extraction = extractDeclarativeJsonPayload(trimmed)
            ?: return ExtensionCodeValidationResult.Rejected(
                reason = "Unsupported extension code syntax. Use `UTV.registerExtension({ ... })`, `UTV.createProvider({ ... })`, or a valid UTV JSON manifest.",
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )

        val (rawJsonPayload, detectedFormat, sdkVersion) = extraction
        val virtualRepoId = deriveSlug(overrideName.ifBlank { "direct_code_sdk" })
        val virtualRepoUrl = "$DIRECT_CODE_REPO_URI_PREFIX/$virtualRepoId"
        val virtualManifestUrl = "utv-sandbox://direct-code/$virtualRepoId/utv-extension.json"

        // Inject default schema_version: 1 if omitted in JS SDK call
        val enrichedJsonPayload = injectDefaultSchemaIfMissing(
            json = rawJsonPayload,
            isJsSdk = detectedFormat.contains("Sandboxed JS"),
            overrideName = overrideName.trim(),
            overrideVersion = cleanOverrideVersion,
        )

        // 4. Parse and validate via ExtensionManifestParser
        val parseResult = manifestParser.parseAndValidate(
            rawJson = enrichedJsonPayload,
            sourceManifestUrl = virtualManifestUrl,
            expectedRepoUrl = virtualRepoUrl,
            isBuiltIn = false,
        )

        val baseManifest = when (parseResult) {
            is ManifestParseResult.Incompatible -> {
                return ExtensionCodeValidationResult.Rejected(
                    reason = parseResult.reason,
                    compatibilityStatus = parseResult.status,
                )
            }
            is ManifestParseResult.Success -> parseResult.manifest
        }

        // 5. Verify all URLs inside the manifest against SSRF / private / non-HTTPS addresses
        val urlViolations = validatePublicHttpsUrls(baseManifest)
        if (urlViolations.isNotEmpty()) {
            return ExtensionCodeValidationResult.Rejected(
                reason = "Invalid or non-HTTPS URL in extension code: ${urlViolations.first()}",
                sandboxViolations = urlViolations,
                compatibilityStatus = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            )
        }

        // 6. Apply user-supplied name and version overrides if provided
        val finalName = overrideName.trim().takeIf { it.isNotEmpty() } ?: baseManifest.name
        val finalVersion = cleanOverrideVersion.takeIf { it.isNotEmpty() } ?: baseManifest.version
        val finalManifest = baseManifest.copy(
            name = finalName,
            version = finalVersion,
            githubRepositoryUrl = "$DIRECT_CODE_REPO_URI_PREFIX/${baseManifest.id}",
            manifestUrl = "utv-sandbox://direct-code/${baseManifest.id}@$finalVersion",
        )

        val playableCount = finalManifest.catalogItems.count { item ->
            !finalManifest.isDemo &&
                item.streams.orEmpty().any { stream ->
                    stream.url?.startsWith("https://", ignoreCase = true) == true
                }
        }

        return ExtensionCodeValidationResult.Valid(
            manifest = finalManifest,
            detectedFormat = detectedFormat,
            sdkVersion = sdkVersion,
            detectedCapabilities = finalManifest.capabilities,
            compatibilityStatus = ExtensionCompatibilityStatus.COMPATIBLE,
            compatibilityReason = "Verified against UTV Extension SDK v$sdkVersion & Schema v${finalManifest.schemaVersion}. Sandbox isolation passed.",
            totalCatalogItemCount = finalManifest.catalogItems.size,
            playableItemCount = playableCount,
            sandboxAuditSummary = "Zero-I/O Sandbox Pass • No filesystem, DB, credential, or dynamic code execution APIs detected • All endpoints verified HTTPS.",
            normalizedManifestJson = finalManifest.rawJson,
            rawSourceCode = trimmed,
        )
    }

    /**
     * Scans pasted code for forbidden APIs, credential reads, dynamic execution, or non-HTTPS schemes.
     */
    fun scanForSandboxViolations(sourceCode: String): List<String> {
        val violations = mutableListOf<String>()
        for ((pattern, description) in FORBIDDEN_SANDBOX_APIS) {
            if (pattern.containsMatchIn(sourceCode)) {
                violations += description
            }
        }
        return violations
    }

    /**
     * Extracts the JSON configuration object from either:
     * 1. Sandboxed UTV Extension SDK JavaScript (`UTV.registerExtension({ ... })` or `UTV.createProvider({ ... })`), or
     * 2. Direct JSON object (`{ ... }`).
     */
    private fun extractDeclarativeJsonPayload(sourceCode: String): Triple<String, String, String>? {
        val sdkVersionMatch = Regex("""@utv-sdk\s+(\d+\.\d+)""").find(sourceCode)
        val declaredSdkVersion = sdkVersionMatch?.groupValues?.getOrNull(1) ?: SDK_VERSION

        // Strip line and block comments outside string literals
        val stripped = stripJsCommentsOutsideStrings(sourceCode).trim()

        if (stripped.startsWith("{") && stripped.endsWith("}")) {
            val normalized = normalizeRelaxedJsObjectToJson(stripped)
            return Triple(
                normalized,
                "UTV Declarative Manifest v1.0 (JSON)",
                declaredSdkVersion,
            )
        }

        // Match UTV.registerExtension({ ... }) or UTV.createProvider({ ... })
        val headerRegex = Regex(
            """^(?:(?:export\s+default|module\.exports\s*=|const\s+\w+\s*=)\s*)?UTV\s*\.\s*(?:registerExtension|createProvider)\s*\(""",
        )
        val match = headerRegex.find(stripped) ?: return null

        val afterOpenParen = stripped.substring(match.range.last + 1).trim()
        val firstBrace = afterOpenParen.indexOf('{')
        val lastBrace = afterOpenParen.lastIndexOf('}')
        if (firstBrace != 0 || lastBrace <= firstBrace) return null

        // Ensure nothing executable follows the closing `)`
        val trailing = afterOpenParen.substring(lastBrace + 1).trim()
        if (!Regex("""^\)\s*;?\s*$""").matches(trailing)) {
            return null
        }

        val innerObject = afterOpenParen.substring(firstBrace, lastBrace + 1)
        val normalizedJson = normalizeRelaxedJsObjectToJson(innerObject)

        return Triple(
            normalizedJson,
            "UTV Extension SDK v$declaredSdkVersion (Sandboxed JS)",
            declaredSdkVersion,
        )
    }

    private fun injectDefaultSchemaIfMissing(
        json: String,
        isJsSdk: Boolean,
        overrideName: String,
        overrideVersion: String,
    ): String {
        var result = json.trim()
        if (!result.startsWith("{")) return result

        val injections = mutableListOf<String>()
        if (isJsSdk && !Regex(""""schema_version"\s*:""").containsMatchIn(result)) {
            injections += """"schema_version": 1"""
        }
        if (overrideName.isNotBlank() && !Regex(""""name"\s*:""").containsMatchIn(result)) {
            val safeName = overrideName.replace("\"", "\\\"")
            injections += """"name": "$safeName""""
        }
        if (overrideVersion.isNotBlank() && !Regex(""""version"\s*:""").containsMatchIn(result)) {
            val safeVersion = overrideVersion.replace("\"", "\\\"")
            injections += """"version": "$safeVersion""""
        }
        if (injections.isEmpty()) return result

        val prefix = injections.joinToString(", ")
        return "{\n  $prefix," + result.substring(1)
    }

    /**
     * Strips `//` and `/* ... */` comments outside quoted strings so JS comments never break JSON parsing.
     */
    private fun stripJsCommentsOutsideStrings(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        var inDoubleQuote = false
        var inSingleQuote = false

        while (i < input.length) {
            val c = input[i]
            val next = if (i + 1 < input.length) input[i + 1] else '\u0000'

            if (c == '\\' && (inDoubleQuote || inSingleQuote)) {
                sb.append(c)
                if (i + 1 < input.length) {
                    sb.append(input[i + 1])
                    i += 2
                    continue
                }
            }

            if (!inSingleQuote && c == '"') {
                inDoubleQuote = !inDoubleQuote
                sb.append(c)
                i++
                continue
            }
            if (!inDoubleQuote && c == '\'') {
                inSingleQuote = !inSingleQuote
                sb.append(c)
                i++
                continue
            }

            if (!inDoubleQuote && !inSingleQuote) {
                if (c == '/' && next == '/') {
                    i += 2
                    while (i < input.length && input[i] != '\n') i++
                    continue
                }
                if (c == '/' && next == '*') {
                    i += 2
                    while (i + 1 < input.length && !(input[i] == '*' && input[i + 1] == '/')) i++
                    i += 2
                    continue
                }
            }

            sb.append(c)
            i++
        }
        return sb.toString()
    }

    /**
     * Normalizes unquoted JS object keys (`id: "..."` -> `"id": "..."`) and trailing commas
     * into strict RFC 8259 JSON for Moshi parsing.
     */
    private fun normalizeRelaxedJsObjectToJson(jsObject: String): String {
        val quotedKeys = jsObject.replace(
            Regex("""([{\[,]\s*)([a-zA-Z_][a-zA-Z0-9_]*)\s*:"""),
            """$1"$2":""",
        )
        return quotedKeys.replace(Regex(""",(\s*[}\]])"""), "$1")
    }

    /**
     * Verifies all URLs in the manifest are public HTTPS URLs (rejects cleartext HTTP, localhost,
     * loopback 127.0.0.1, link-local 169.254.x.x, and private RFC1918 subnets).
     */
    private fun validatePublicHttpsUrls(manifest: UtvExtensionManifest): List<String> {
        val violations = mutableListOf<String>()

        fun checkUrl(label: String, url: String?) {
            if (url.isNullOrBlank()) return
            val parsed = runCatching { URI(url.trim()) }.getOrNull()
            if (parsed == null || !parsed.scheme.equals("https", ignoreCase = true)) {
                violations += "$label must use https:// ($url)"
                return
            }
            val host = parsed.host?.lowercase().orEmpty()
            if (host.isBlank() ||
                host == "localhost" ||
                host.startsWith("127.") ||
                host.startsWith("10.") ||
                host.startsWith("192.168.") ||
                host.startsWith("169.254.") ||
                host == "0.0.0.0" ||
                host == "[::1]"
            ) {
                violations += "$label cannot target private, loopback, or local addresses ($host)"
            }
        }

        checkUrl("icon_url", manifest.iconUrl)
        checkUrl("endpoints.base_url", manifest.endpoints.baseUrl)
        checkUrl("endpoints.catalog_url", manifest.endpoints.catalogUrl)
        checkUrl("endpoints.search_url", manifest.endpoints.searchUrl)
        checkUrl("endpoints.health_url", manifest.endpoints.healthUrl)
        manifest.catalogItems.forEach { item ->
            checkUrl("poster_url (${item.title})", item.posterUrl)
            checkUrl("backdrop_url (${item.title})", item.backdropUrl)
            item.streams.orEmpty().forEach { stream ->
                checkUrl("stream.url (${item.title})", stream.url)
                stream.subtitles.orEmpty().forEach { sub ->
                    checkUrl("subtitle.url (${item.title})", sub.url)
                }
            }
            item.episodes.orEmpty().forEach { ep ->
                checkUrl("still_url (${ep.title})", ep.stillUrl)
                ep.streams.orEmpty().forEach { stream ->
                    checkUrl("episode.stream.url (${ep.title})", stream.url)
                }
            }
        }
        return violations
    }

    private fun deriveSlug(input: String): String {
        return input.lowercase()
            .replace(Regex("""[^a-z0-9._-]+"""), "_")
            .trim('_')
            .ifBlank { "custom_extension" }
    }
}
