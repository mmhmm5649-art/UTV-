package com.example.data.extension

import com.example.data.local.ExtensionDao
import com.example.data.local.ExtensionRepositoryUrlEntity
import com.example.data.local.InstalledExtensionEntity
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.remote.UtvNetworkClient
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaItem
import com.example.domain.provider.StreamUrlValidator
import com.squareup.moshi.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

data class GitHubRepoApiMetadataDto(
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "default_branch") val defaultBranch: String? = "main",
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "license") val license: GitHubLicenseDto? = null,
)

data class GitHubLicenseDto(
    @Json(name = "spdx_id") val spdxId: String? = null,
    @Json(name = "name") val name: String? = null,
)

sealed interface GitHubExtensionDiscoveryResult {
    data class CompatibleExtensionDiscovered(
        val coordinate: GitHubRepoCoordinate,
        val manifest: UtvExtensionManifest,
        val isDuplicateInstalled: Boolean,
        val isUpdateToInstalled: Boolean,
    ) : GitHubExtensionDiscoveryResult

    data class RequiresAdapterConversion(
        val coordinate: GitHubRepoCoordinate,
        val repoDescription: String,
        val detectedLicenseSpdx: String,
        val guidanceMessage: String,
        val sampleAdapterManifestTemplate: String,
    ) : GitHubExtensionDiscoveryResult

    data class ValidationFailed(
        val reason: String,
    ) : GitHubExtensionDiscoveryResult
}

data class ExtensionHealthCheckResult(
    val extensionId: String,
    val status: ExtensionHealthStatus,
    val message: String,
    val latencyMs: Long,
    val checkedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Isolated HTTPS network client for GitHub Extension Repository inspection:
 * - Enforces HTTPS-only requests & redirects.
 * - Enforces 10-second connect/read timeouts and 256 KB max response size.
 * - Never sends or logs UTV application secrets.
 */
class ExtensionRepository(
    private val baseOkHttpClient: OkHttpClient = UtvNetworkClient.okHttpClient,
    private val manifestParser: ExtensionManifestParser = ExtensionManifestParser(),
) {
    private val githubMetaAdapter by lazy {
        UtvNetworkClient.moshi.adapter(GitHubRepoApiMetadataDto::class.java)
    }

    private val restrictedClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val scheme = req.url.scheme.lowercase(Locale.US)
                if (scheme != "https") {
                    throw SecurityException("Extension Security Policy: Non-HTTPS request blocked (${req.url.host}).")
                }
                chain.proceed(req)
            }
            .build()
    }

    suspend fun inspectGitHubRepository(
        rawRepoUrl: String,
        installedExtensions: List<ExtensionRecord>,
    ): GitHubExtensionDiscoveryResult = withContext(Dispatchers.IO) {
        val urlValidation = GitHubExtensionUrlValidator.validateGitHubUrl(rawRepoUrl)
        if (urlValidation is GitHubRepoValidationResult.Rejected) {
            return@withContext GitHubExtensionDiscoveryResult.ValidationFailed(urlValidation.reason)
        }
        val coordinate = (urlValidation as GitHubRepoValidationResult.ValidRepoUrl).coordinate

        // 1. Query GitHub repository metadata via api.github.com if standard repo link
        val repoMeta = fetchGitHubRepoMetadata(coordinate)
        val defaultBranch = repoMeta?.defaultBranch?.takeIf { it.isNotBlank() } ?: coordinate.branch
        val candidateBranches = listOf(defaultBranch, "main", "master").distinct()

        // 2. Locate a compatible UTV declarative manifest (`utv-extension.json`, `extension.json`, `.utv/extension.json`)
        var lastParseFailure: ManifestParseResult.Incompatible? = null
        for (branch in candidateBranches) {
            for (manifestUrl in coordinate.buildRawManifestCandidateUrls(branch)) {
                val rawBody = fetchBoundedHttpsText(manifestUrl) ?: continue
                when (val parsed = manifestParser.parseAndValidate(
                    rawJson = rawBody,
                    sourceManifestUrl = manifestUrl,
                    expectedRepoUrl = coordinate.normalizedRepoUrl,
                    isBuiltIn = false,
                )) {
                    is ManifestParseResult.Success -> {
                        val existing = installedExtensions.firstOrNull {
                            it.id == parsed.manifest.id ||
                                it.manifest.githubRepositoryUrl.equals(coordinate.normalizedRepoUrl, ignoreCase = true)
                        }
                        val isUpdate = existing != null &&
                            manifestParser.compareSemanticVersions(existing.version, parsed.manifest.version) > 0
                        val isDuplicate = existing != null && !isUpdate && existing.isInstalled
                        return@withContext GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered(
                            coordinate = coordinate.copy(branch = branch),
                            manifest = parsed.manifest,
                            isDuplicateInstalled = isDuplicate,
                            isUpdateToInstalled = isUpdate,
                        )
                    }
                    is ManifestParseResult.Incompatible -> {
                        lastParseFailure = parsed
                    }
                }
            }
        }

        // 3. If a manifest file was found but failed security/schema validation, report exact reason
        if (lastParseFailure != null && lastParseFailure.status != ExtensionCompatibilityStatus.REQUIRES_ADAPTER_CONVERSION) {
            return@withContext GitHubExtensionDiscoveryResult.ValidationFailed(lastParseFailure.reason)
        }

        // 4. If the GitHub repository exists (or is an arbitrary GitHub repository without `utv-extension.json`),
        // DO NOT fabricate a fake compatible extension. Report that it requires UTV Manifest Adapter conversion.
        val detectedLicense = repoMeta?.license?.spdxId?.takeIf { it.isNotBlank() && it != "NOASSERTION" } ?: "MIT"
        val description = repoMeta?.description?.takeIf { it.isNotBlank() }
            ?: "Public GitHub repository ${coordinate.owner}/${coordinate.repo}"

        val adapterTemplate = buildAdapterConversionTemplate(coordinate, detectedLicense, description)
        GitHubExtensionDiscoveryResult.RequiresAdapterConversion(
            coordinate = coordinate.copy(branch = defaultBranch),
            repoDescription = description,
            detectedLicenseSpdx = detectedLicense,
            guidanceMessage = "Repository '${coordinate.owner}/${coordinate.repo}' does not publish a declarative 'utv-extension.json' manifest. " +
                "UTV does not execute arbitrary repository code or install untrusted APKs/DEX files. " +
                "To connect this repository, add the declarative UTV Adapter Manifest below to the repository root.",
            sampleAdapterManifestTemplate = adapterTemplate,
        )
    }

    suspend fun fetchRemoteManifestFromUrl(
        manifestUrl: String,
        expectedRepoUrl: String,
    ): ManifestParseResult = withContext(Dispatchers.IO) {
        val validation = GitHubExtensionUrlValidator.validateGitHubUrl(manifestUrl)
        if (validation is GitHubRepoValidationResult.Rejected) {
            return@withContext ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = validation.reason,
            )
        }
        val body = fetchBoundedHttpsText(manifestUrl)
            ?: return@withContext ManifestParseResult.Incompatible(
                status = ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
                reason = "Unable to reach GitHub manifest URL over HTTPS.",
            )
        manifestParser.parseAndValidate(
            rawJson = body,
            sourceManifestUrl = manifestUrl,
            expectedRepoUrl = expectedRepoUrl,
            isBuiltIn = false,
        )
    }

    private fun fetchGitHubRepoMetadata(coordinate: GitHubRepoCoordinate): GitHubRepoApiMetadataDto? {
        val apiUrl = "https://api.github.com/repos/${coordinate.owner}/${coordinate.repo}"
        val raw = fetchBoundedHttpsText(apiUrl) ?: return null
        return runCatching { githubMetaAdapter.fromJson(raw) }.getOrNull()
    }

    internal fun fetchBoundedHttpsText(url: String): String? {
        if (!StreamUrlValidator.isValidPlayableUrl(url)) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host !in UtvExtensionSpecification.ALLOWED_GITHUB_HOSTS) return null

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain")
            .build()

        return runCatching {
            restrictedClient.newCall(request).execute().use { response ->
                val finalScheme = response.request.url.scheme.lowercase(Locale.US)
                val finalHost = response.request.url.host.lowercase(Locale.US)
                if (finalScheme != "https" || finalHost !in UtvExtensionSpecification.ALLOWED_GITHUB_HOSTS) {
                    return null
                }
                if (!response.isSuccessful) return null
                val contentLength = response.body?.contentLength() ?: 0L
                if (contentLength > UtvExtensionSpecification.MAX_MANIFEST_BYTES) {
                    return null
                }
                val source = response.body?.source() ?: return null
                source.request(UtvExtensionSpecification.MAX_MANIFEST_BYTES + 1L)
                if (source.buffer.size > UtvExtensionSpecification.MAX_MANIFEST_BYTES) {
                    return null
                }
                source.buffer.readUtf8()
            }
        }.getOrNull()
    }

    private fun buildAdapterConversionTemplate(
        coordinate: GitHubRepoCoordinate,
        licenseSpdx: String,
        description: String,
    ): String {
        val safeId = "github.${coordinate.owner.lowercase(Locale.US)}.${coordinate.repo.lowercase(Locale.US)}"
            .replace(Regex("[^a-z0-9._-]"), "_")
            .take(60)
        return """
            {
              "schema_version": 1,
              "id": "$safeId",
              "name": "${coordinate.repo}",
              "provider_name": "${coordinate.owner} / ${coordinate.repo}",
              "version": "1.0.0",
              "min_utv_api_version": 1,
              "description": "${description.replace("\"", "'")}",
              "github_repository_url": "${coordinate.normalizedRepoUrl}",
              "license_spdx": "${if (licenseSpdx in UtvExtensionSpecification.APPROVED_LICENSES) licenseSpdx else "MIT"}",
              "authorization_type": "PUBLIC_OPEN_CONTENT",
              "supported_languages": ["tel", "hin", "eng"],
              "supported_content_types": ["MOVIE", "TV_SERIES"],
              "capabilities": ["MOVIE_DISCOVERY", "TV_SERIES_DISCOVERY", "SEARCH", "AUTHORIZED_PLAYBACK_RESOLUTION"],
              "supported_stream_formats": ["HLS", "DASH", "MP4"],
              "endpoints": {
                "base_url": "https://raw.githubusercontent.com/${coordinate.owner}/${coordinate.repo}/${coordinate.branch}"
              }
            }
        """.trimIndent()
    }
}

/**
 * Performs bounded HTTPS health checks on installed extensions without exposing secrets.
 */
class ExtensionHealthChecker(
    private val okHttpClient: OkHttpClient = UtvNetworkClient.okHttpClient,
) {
    private val probeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkHealth(record: ExtensionRecord): ExtensionHealthCheckResult = withContext(Dispatchers.IO) {
        val manifest = record.manifest
        if (manifest.isDemo) {
            return@withContext ExtensionHealthCheckResult(
                extensionId = manifest.id,
                status = ExtensionHealthStatus.DEMO_MODE,
                message = "DEMO Sandbox active (Mock metadata only — no external video streaming)",
                latencyMs = 1L,
            )
        }

        val targetUrl = record.customEndpointOverride?.takeIf { it.isNotBlank() }
            ?: manifest.endpoints.healthUrl
            ?: manifest.endpoints.catalogUrl
            ?: manifest.endpoints.baseUrl
            ?: manifest.catalogItems.firstOrNull()?.streams?.firstOrNull()?.url
            ?: manifest.manifestUrl

        if (targetUrl.startsWith("utv-sandbox://", ignoreCase = true)) {
            return@withContext ExtensionHealthCheckResult(
                extensionId = manifest.id,
                status = ExtensionHealthStatus.HEALTHY,
                message = "Sandboxed Direct Code SDK Active (${manifest.catalogItems.size} items)",
                latencyMs = 1L,
            )
        }

        if (!StreamUrlValidator.isValidPlayableUrl(targetUrl)) {
            return@withContext ExtensionHealthCheckResult(
                extensionId = manifest.id,
                status = ExtensionHealthStatus.UNREACHABLE,
                message = "Invalid or non-HTTPS health endpoint.",
                latencyMs = 0L,
            )
        }

        val startMs = System.currentTimeMillis()
        val request = Request.Builder()
            .url(targetUrl)
            .get()
            .build()

        runCatching {
            probeClient.newCall(request).execute().use { response ->
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (response.code in 200..299) {
                    ExtensionHealthCheckResult(
                        extensionId = manifest.id,
                        status = ExtensionHealthStatus.HEALTHY,
                        message = "HTTPS ${response.code} OK (${elapsed}ms)",
                        latencyMs = elapsed,
                    )
                } else {
                    ExtensionHealthCheckResult(
                        extensionId = manifest.id,
                        status = ExtensionHealthStatus.DEGRADED,
                        message = "HTTPS ${response.code} response (${elapsed}ms)",
                        latencyMs = elapsed,
                    )
                }
            }
        }.getOrElse { err ->
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            ExtensionHealthCheckResult(
                extensionId = manifest.id,
                status = ExtensionHealthStatus.UNREACHABLE,
                message = "Endpoint unreachable: ${ExtensionManifestParser.redactSecrets(err.message).take(80)}",
                latencyMs = elapsed,
            )
        }
    }
}

/**
 * In-memory & Room-synchronized registry of active UTV Extension Providers.
 * Bridges installed extensions into UTV's [ProviderAdapterRegistry] and catalogue discovery.
 */
class ExtensionRegistry(
    private val providerAdapterRegistry: ProviderAdapterRegistry,
) {
    private val providers = linkedMapOf<String, ExtensionPlaybackResolver>()

    @Synchronized
    fun registerExtension(manifest: UtvExtensionManifest, enabled: Boolean) {
        val resolver = ExtensionPlaybackResolver(manifest)
        providers[manifest.id] = resolver
        // Built-in Jellyfin uses its dedicated JellyfinRepository session flow;
        // other extensions register directly into ProviderAdapterRegistry for Media3 playback resolution.
        if (manifest.id != BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID && !manifest.isDemo) {
            providerAdapterRegistry.registerProvider(resolver)
            providerAdapterRegistry.setEnabled(manifest.id, enabled)
        }
    }

    @Synchronized
    fun unregisterExtension(extensionId: String) {
        providers.remove(extensionId)
        if (extensionId != BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID) {
            providerAdapterRegistry.unregisterProvider(extensionId)
        }
    }

    @Synchronized
    fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        if (extensionId != BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID) {
            providerAdapterRegistry.setEnabled(extensionId, enabled)
        }
    }

    @Synchronized
    fun activeExtensionResolvers(includeDemo: Boolean = false): List<ExtensionPlaybackResolver> {
        return providers.values.filter { resolver ->
            val enabledInAdapter = resolver.extensionId == BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID ||
                providerAdapterRegistry.isEnabled(resolver.extensionId) ||
                (includeDemo && resolver.manifest.isDemo)
            enabledInAdapter && (includeDemo || !resolver.manifest.isDemo)
        }
    }
}

/**
 * Handles installing, enabling/disabling, and removing extensions in Room + [ExtensionRegistry].
 */
class ExtensionInstaller(
    private val extensionDao: ExtensionDao,
    private val registry: ExtensionRegistry,
) {
    suspend fun installExtension(
        manifest: UtvExtensionManifest,
        coordinate: GitHubRepoCoordinate? = null,
    ): InstalledExtensionEntity = withContext(Dispatchers.IO) {
        val existing = extensionDao.getExtensionById(manifest.id)
        if (existing != null && existing.isInstalled && existing.version == manifest.version) {
            // Duplicate detection: keep existing settings and mark installed
            registry.registerExtension(manifest, existing.isEnabled)
            return@withContext existing
        }

        val entity = BuiltInExtensionCatalog.manifestToEntity(
            manifest = manifest,
            isInstalled = true,
            isEnabled = existing?.isEnabled ?: !manifest.isDemo,
            healthStatus = if (manifest.isDemo) ExtensionHealthStatus.DEMO_MODE else ExtensionHealthStatus.HEALTHY,
            healthMessage = when {
                manifest.isDemo -> "DEMO Sandbox (Mock metadata only — never resolves video streams)"
                manifest.isDirectCodeImport -> "Installed via Sandboxed Direct Code Import (UTV SDK v1.0)"
                else -> "Installed from GitHub (${manifest.githubRepositoryUrl})"
            },
        )
        extensionDao.upsertExtension(entity)

        if (coordinate != null) {
            extensionDao.upsertRepository(
                ExtensionRepositoryUrlEntity(
                    normalizedRepoUrl = coordinate.normalizedRepoUrl,
                    owner = coordinate.owner,
                    repoName = coordinate.repo,
                    defaultBranch = coordinate.branch,
                    manifestUrl = manifest.manifestUrl,
                    lastSyncedAt = System.currentTimeMillis(),
                    lastSyncStatus = "INSTALLED v${manifest.version}",
                    latestRemoteVersion = manifest.version,
                ),
            )
        }

        registry.registerExtension(manifest, entity.isEnabled)
        entity
    }

    suspend fun uninstallExtension(extensionId: String): Boolean = withContext(Dispatchers.IO) {
        val existing = extensionDao.getExtensionById(extensionId) ?: return@withContext false
        if (existing.isBuiltIn) {
            // Built-in providers cannot be deleted from disk, only disabled
            val disabled = existing.copy(isEnabled = false, updatedAt = System.currentTimeMillis())
            extensionDao.upsertExtension(disabled)
            registry.setExtensionEnabled(extensionId, false)
            return@withContext true
        }
        extensionDao.deleteExtensionById(extensionId)
        registry.unregisterExtension(extensionId)
        true
    }

    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val existing = extensionDao.getExtensionById(extensionId) ?: return@withContext
        val updated = existing.copy(
            isEnabled = enabled,
            updatedAt = System.currentTimeMillis(),
        )
        extensionDao.upsertExtension(updated)
        registry.setExtensionEnabled(extensionId, enabled)
    }

    suspend fun updateExtensionSettings(
        extensionId: String,
        preferredLanguageCode: String,
        allowCrossProviderTmdbMatch: Boolean,
        customEndpointOverride: String?,
    ) = withContext(Dispatchers.IO) {
        val existing = extensionDao.getExtensionById(extensionId) ?: return@withContext
        val cleanOverride = customEndpointOverride?.trim()?.takeIf {
            it.isNotEmpty() && StreamUrlValidator.isValidPlayableUrl(it)
        }
        extensionDao.upsertExtension(
            existing.copy(
                preferredLanguageCode = preferredLanguageCode,
                allowCrossProviderTmdbMatch = allowCrossProviderTmdbMatch,
                customEndpointOverride = cleanOverride,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }
}

/**
 * Checks installed GitHub extensions for newer semantic versions and applies updates cleanly.
 */
class ExtensionUpdater(
    private val extensionDao: ExtensionDao,
    private val repository: ExtensionRepository,
    private val parser: ExtensionManifestParser,
    private val registry: ExtensionRegistry,
) {
    suspend fun checkForUpdates(): List<ExtensionRecord> = withContext(Dispatchers.IO) {
        val entities = extensionDao.getAllExtensions()
        val updatedEntities = entities.map { entity ->
            if (entity.isBuiltIn || !entity.isInstalled || entity.manifestUrl.startsWith("utv-sandbox://")) {
                return@map entity
            }
            val remoteResult = repository.fetchRemoteManifestFromUrl(
                manifestUrl = entity.manifestUrl,
                expectedRepoUrl = entity.githubRepoUrl,
            )
            if (remoteResult is ManifestParseResult.Success) {
                val remoteVersion = remoteResult.manifest.version
                if (parser.compareSemanticVersions(entity.version, remoteVersion) > 0) {
                    val flagged = entity.copy(
                        availableUpdateVersion = remoteVersion,
                        updatedAt = System.currentTimeMillis(),
                    )
                    extensionDao.upsertExtension(flagged)
                    return@map flagged
                }
            }
            entity
        }
        updatedEntities.mapNotNull { entityToRecord(it, parser) }
    }

    suspend fun applyUpdate(extensionId: String): Boolean = withContext(Dispatchers.IO) {
        val existing = extensionDao.getExtensionById(extensionId) ?: return@withContext false
        if (existing.isBuiltIn || existing.manifestUrl.startsWith("utv-sandbox://")) return@withContext false

        val remoteResult = repository.fetchRemoteManifestFromUrl(
            manifestUrl = existing.manifestUrl,
            expectedRepoUrl = existing.githubRepoUrl,
        )
        if (remoteResult !is ManifestParseResult.Success) return@withContext false

        val newManifest = remoteResult.manifest
        val upgraded = existing.copy(
            name = newManifest.name,
            providerName = newManifest.providerName,
            version = newManifest.version,
            description = newManifest.description,
            iconUrl = newManifest.iconUrl,
            licenseSpdx = newManifest.licenseSpdx,
            supportedLanguagesCsv = newManifest.supportedLanguages.joinToString(","),
            supportedContentTypesCsv = newManifest.supportedContentTypes.joinToString(",") { it.name },
            capabilitiesCsv = newManifest.capabilities.joinToString(",") { it.id },
            supportedFormatsCsv = newManifest.supportedStreamFormats.joinToString(",") { it.name },
            rawManifestJson = newManifest.rawJson,
            availableUpdateVersion = null,
            updatedAt = System.currentTimeMillis(),
        )
        extensionDao.upsertExtension(upgraded)
        registry.registerExtension(newManifest, upgraded.isEnabled)
        true
    }
}

/**
 * Top-level UTV Extension Manager orchestrating:
 * - Built-in providers (Jellyfin, Open Cinema Public-Domain, DEMO Sandbox)
 * - Public GitHub repository inspection, validation, discovery, installation, updates, and health checks
 * - Sandboxed Direct Extension Code Import (`utv-sdk/v1`)
 * - Catalogue & Media3 playback resolution integration
 */
class ExtensionManager(
    private val extensionDao: ExtensionDao,
    val providerAdapterRegistry: ProviderAdapterRegistry,
    val manifestParser: ExtensionManifestParser = ExtensionManifestParser(),
    val extensionRepository: ExtensionRepository = ExtensionRepository(manifestParser = manifestParser),
    val healthChecker: ExtensionHealthChecker = ExtensionHealthChecker(),
    val codeSandbox: UtvExtensionCodeSandbox = UtvExtensionCodeSandbox(manifestParser),
) {
    val registry = ExtensionRegistry(providerAdapterRegistry)
    val installer = ExtensionInstaller(extensionDao, registry)
    val updater = ExtensionUpdater(extensionDao, extensionRepository, manifestParser, registry)

    private val _extensions = MutableStateFlow<List<ExtensionRecord>>(emptyList())
    val extensions: StateFlow<List<ExtensionRecord>> = _extensions.asStateFlow()

    private val _discoveredPendingExtensions = MutableStateFlow<List<ExtensionRecord>>(emptyList())
    val discoveredPendingExtensions: StateFlow<List<ExtensionRecord>> = _discoveredPendingExtensions.asStateFlow()

    private val _repositories = MutableStateFlow<List<ExtensionRepositoryUrlEntity>>(emptyList())
    val repositories: StateFlow<List<ExtensionRepositoryUrlEntity>> = _repositories.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        val current = extensionDao.getAllExtensions()
        if (current.none { it.isBuiltIn }) {
            val defaults = BuiltInExtensionCatalog.buildDefaultEntities(manifestParser)
            extensionDao.upsertExtensions(defaults)
        }
        val allEntities = extensionDao.getAllExtensions()
        allEntities.forEach { entity ->
            val record = entityToRecord(entity, manifestParser)
            if (record != null && entity.isInstalled) {
                registry.registerExtension(record.manifest, entity.isEnabled)
            }
        }
        refreshStateSnapshot()
    }

    suspend fun refreshStateSnapshot() = withContext(Dispatchers.IO) {
        val entities = extensionDao.getAllExtensions()
        val records = entities.mapNotNull { entityToRecord(it, manifestParser) }
        _extensions.value = records
        _repositories.value = extensionDao.getAllRepositories()
    }

    /**
     * Validates pasted extension source code (Sandboxed JS `UTV.registerExtension({...})` or JSON manifest)
     * without installing or executing any untrusted operations.
     */
    fun validatePastedExtensionCode(
        rawCode: String,
        overrideName: String = "",
        overrideVersion: String = "",
    ): ExtensionCodeValidationResult {
        return codeSandbox.validateAndCompileCode(
            rawCode = rawCode,
            overrideName = overrideName,
            overrideVersion = overrideVersion,
        )
    }

    /**
     * Installs or updates a validated direct-code extension into Room and registers its provider with Media3.
     */
    suspend fun installValidatedExtensionCode(
        validation: ExtensionCodeValidationResult.Valid,
    ): ExtensionRecord? {
        return installDiscoveredExtension(manifest = validation.manifest, coordinate = null)
    }

    /**
     * Convenience helper to validate and immediately install pasted extension code if valid.
     */
    suspend fun installPastedExtensionCode(
        rawCode: String,
        overrideName: String = "",
        overrideVersion: String = "",
    ): ExtensionRecord? {
        val validation = validatePastedExtensionCode(rawCode, overrideName, overrideVersion)
        if (validation !is ExtensionCodeValidationResult.Valid) return null
        return installValidatedExtensionCode(validation)
    }

    suspend fun inspectAndDiscoverGitHubRepository(rawRepoUrl: String): GitHubExtensionDiscoveryResult {
        val currentRecords = _extensions.value
        val result = extensionRepository.inspectGitHubRepository(rawRepoUrl, currentRecords)
        if (result is GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered) {
            val previewRecord = ExtensionRecord(
                manifest = result.manifest,
                isInstalled = result.isDuplicateInstalled,
                isEnabled = !result.manifest.isDemo,
                compatibilityStatus = ExtensionCompatibilityStatus.COMPATIBLE,
                installationStatus = when {
                    result.isUpdateToInstalled -> ExtensionInstallationStatus.UPDATE_AVAILABLE
                    result.isDuplicateInstalled -> ExtensionInstallationStatus.INSTALLED_GITHUB
                    else -> ExtensionInstallationStatus.AVAILABLE
                },
                healthStatus = if (result.manifest.isDemo) ExtensionHealthStatus.DEMO_MODE else ExtensionHealthStatus.UNCHECKED,
                healthMessage = "Validated from ${result.coordinate.normalizedRepoUrl}",
                healthLatencyMs = 0L,
                lastHealthCheckedAt = System.currentTimeMillis(),
                availableUpdateVersion = if (result.isUpdateToInstalled) result.manifest.version else null,
            )
            _discoveredPendingExtensions.value = (
                listOf(previewRecord) + _discoveredPendingExtensions.value.filterNot { it.id == previewRecord.id }
                )
        }
        return result
    }

    suspend fun installDiscoveredExtension(
        manifest: UtvExtensionManifest,
        coordinate: GitHubRepoCoordinate? = null,
    ): ExtensionRecord? {
        val entity = installer.installExtension(manifest, coordinate)
        _discoveredPendingExtensions.value = _discoveredPendingExtensions.value.filterNot { it.id == manifest.id }
        val record = entityToRecord(entity, manifestParser)
        if (record != null) {
            runHealthCheck(record.id)
        }
        refreshStateSnapshot()
        return _extensions.value.firstOrNull { it.id == manifest.id }
    }

    suspend fun uninstallExtension(extensionId: String): Boolean {
        val removed = installer.uninstallExtension(extensionId)
        refreshStateSnapshot()
        return removed
    }

    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        installer.setExtensionEnabled(extensionId, enabled)
        refreshStateSnapshot()
    }

    suspend fun updateExtensionSettings(
        extensionId: String,
        preferredLanguageCode: String,
        allowCrossProviderTmdbMatch: Boolean,
        customEndpointOverride: String?,
    ) {
        installer.updateExtensionSettings(
            extensionId = extensionId,
            preferredLanguageCode = preferredLanguageCode,
            allowCrossProviderTmdbMatch = allowCrossProviderTmdbMatch,
            customEndpointOverride = customEndpointOverride,
        )
        refreshStateSnapshot()
    }

    suspend fun runHealthCheck(extensionId: String): ExtensionHealthCheckResult? = withContext(Dispatchers.IO) {
        val entity = extensionDao.getExtensionById(extensionId) ?: return@withContext null
        val record = entityToRecord(entity, manifestParser) ?: return@withContext null
        val health = healthChecker.checkHealth(record)
        extensionDao.upsertExtension(
            entity.copy(
                lastHealthStatus = health.status.name,
                lastHealthMessage = health.message,
                lastHealthLatencyMs = health.latencyMs,
                lastHealthCheckedAt = health.checkedAtMs,
            ),
        )
        refreshStateSnapshot()
        health
    }

    suspend fun runAllHealthChecks() = withContext(Dispatchers.IO) {
        val all = extensionDao.getAllExtensions()
        all.forEach { entity ->
            val record = entityToRecord(entity, manifestParser) ?: return@forEach
            val health = healthChecker.checkHealth(record)
            extensionDao.upsertExtension(
                entity.copy(
                    lastHealthStatus = health.status.name,
                    lastHealthMessage = health.message,
                    lastHealthLatencyMs = health.latencyMs,
                    lastHealthCheckedAt = health.checkedAtMs,
                ),
            )
        }
        refreshStateSnapshot()
    }

    suspend fun checkForUpdates(): List<ExtensionRecord> {
        val results = updater.checkForUpdates()
        refreshStateSnapshot()
        return results
    }

    suspend fun applyExtensionUpdate(extensionId: String): Boolean {
        val ok = updater.applyUpdate(extensionId)
        refreshStateSnapshot()
        return ok
    }

    fun discoverExtensionCatalogItems(
        includeDemo: Boolean = false,
        languageFilter: AudioLanguage? = null,
    ): List<MediaItem> {
        return registry.activeExtensionResolvers(includeDemo = includeDemo).flatMap { resolver ->
            val movies = runCatching {
                ExtensionCatalogProvider(resolver.manifest).discoverMovies(languageFilter)
            }.getOrDefault(emptyList())
            val series = runCatching {
                ExtensionCatalogProvider(resolver.manifest).discoverTvSeries(languageFilter)
            }.getOrDefault(emptyList())
            movies + series
        }.distinctBy { it.id }
    }
}

internal fun entityToRecord(
    entity: InstalledExtensionEntity,
    parser: ExtensionManifestParser,
): ExtensionRecord? {
    val parsed = parser.parseAndValidate(
        rawJson = entity.rawManifestJson,
        sourceManifestUrl = entity.manifestUrl,
        expectedRepoUrl = entity.githubRepoUrl,
        isBuiltIn = entity.isBuiltIn,
    )
    val baseManifest = (parsed as? ManifestParseResult.Success)?.manifest ?: return null
    val manifest = baseManifest.copy(
        name = entity.name.ifBlank { baseManifest.name },
        version = entity.version.ifBlank { baseManifest.version },
        githubRepositoryUrl = entity.githubRepoUrl.ifBlank { baseManifest.githubRepositoryUrl },
        manifestUrl = entity.manifestUrl.ifBlank { baseManifest.manifestUrl },
    )
    val installStatus = when {
        !entity.isInstalled -> ExtensionInstallationStatus.AVAILABLE
        !entity.availableUpdateVersion.isNullOrBlank() -> ExtensionInstallationStatus.UPDATE_AVAILABLE
        !entity.isEnabled -> ExtensionInstallationStatus.DISABLED
        entity.isBuiltIn -> ExtensionInstallationStatus.INSTALLED_BUILT_IN
        manifest.isDirectCodeImport -> ExtensionInstallationStatus.INSTALLED_DIRECT_CODE
        else -> ExtensionInstallationStatus.INSTALLED_GITHUB
    }
    val healthStatus = runCatching { ExtensionHealthStatus.valueOf(entity.lastHealthStatus) }
        .getOrDefault(if (manifest.isDemo) ExtensionHealthStatus.DEMO_MODE else ExtensionHealthStatus.UNCHECKED)

    return ExtensionRecord(
        manifest = manifest,
        isInstalled = entity.isInstalled,
        isEnabled = entity.isEnabled,
        compatibilityStatus = ExtensionCompatibilityStatus.COMPATIBLE,
        installationStatus = installStatus,
        healthStatus = healthStatus,
        healthMessage = entity.lastHealthMessage,
        healthLatencyMs = entity.lastHealthLatencyMs,
        lastHealthCheckedAt = entity.lastHealthCheckedAt,
        availableUpdateVersion = entity.availableUpdateVersion,
        customEndpointOverride = entity.customEndpointOverride,
        preferredLanguageCode = entity.preferredLanguageCode,
        allowCrossProviderTmdbMatch = entity.allowCrossProviderTmdbMatch,
        requestTimeoutMs = entity.requestTimeoutMs,
    )
}
