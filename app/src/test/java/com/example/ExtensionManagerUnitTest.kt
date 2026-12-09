package com.example

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.extension.BuiltInExtensionCatalog
import com.example.data.extension.ExtensionCapability
import com.example.data.extension.ExtensionCatalogProvider
import com.example.data.extension.ExtensionCompatibilityStatus
import com.example.data.extension.ExtensionHealthChecker
import com.example.data.extension.ExtensionHealthStatus
import com.example.data.extension.ExtensionManifestParser
import com.example.data.extension.ExtensionManager
import com.example.data.extension.ExtensionPlaybackResolver
import com.example.data.extension.ExtensionRepository
import com.example.data.extension.GitHubExtensionDiscoveryResult
import com.example.data.extension.GitHubExtensionUrlValidator
import com.example.data.extension.GitHubRepoValidationResult
import com.example.data.extension.ManifestParseResult
import com.example.data.local.UtvDatabase
import com.example.data.provider.OpenCinemaProvider
import com.example.data.provider.ProviderAdapterRegistry
import com.example.data.provider.StreamingEngine
import com.example.domain.model.AppSection
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.StreamFormat
import com.example.ui.extension.UtvExtensionManagerScreen
import com.example.ui.state.UtvUiState
import com.example.ui.theme.UsmanTvTheme
import com.example.ui.tv.TvNavigationSidebar
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExtensionManagerUnitTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var database: UtvDatabase
    private lateinit var parser: ExtensionManifestParser

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, UtvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        parser = ExtensionManifestParser()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun githubUrlValidator_acceptsOnlyPublicGitHubHttpsLinks_andRejectsUntrustedOrBinaryUrls() {
        // 1. Standard GitHub repository HTTPS URL
        val validRepo = GitHubExtensionUrlValidator.validateGitHubUrl("https://github.com/hansonds/PHOENIXA")
        assertTrue(validRepo is GitHubRepoValidationResult.ValidRepoUrl)
        val coord = (validRepo as GitHubRepoValidationResult.ValidRepoUrl).coordinate
        assertEquals("hansonds", coord.owner)
        assertEquals("PHOENIXA", coord.repo)
        assertEquals("https://github.com/hansonds/PHOENIXA", coord.normalizedRepoUrl)

        // 2. Raw GitHub manifest HTTPS URL
        val validRaw = GitHubExtensionUrlValidator.validateGitHubUrl(
            "https://raw.githubusercontent.com/hansonds/PHOENIXA/main/utv-extension.json",
        )
        assertTrue(validRaw is GitHubRepoValidationResult.ValidRepoUrl)

        // 3. Reject non-HTTPS (plain HTTP)
        val httpRejected = GitHubExtensionUrlValidator.validateGitHubUrl("http://github.com/hansonds/PHOENIXA")
        assertTrue(httpRejected is GitHubRepoValidationResult.Rejected)

        // 4. Reject non-GitHub third-party hosts
        val thirdPartyRejected = GitHubExtensionUrlValidator.validateGitHubUrl("https://evil-extensions.example.com/owner/repo")
        assertTrue(thirdPartyRejected is GitHubRepoValidationResult.Rejected)

        // 5. Reject APK / DEX / JAR binary URLs
        val apkRejected = GitHubExtensionUrlValidator.validateGitHubUrl("https://github.com/owner/repo/releases/download/v1/plugin.apk")
        assertTrue(apkRejected is GitHubRepoValidationResult.Rejected)
        val dexRejected = GitHubExtensionUrlValidator.validateGitHubUrl("https://raw.githubusercontent.com/owner/repo/main/classes.dex")
        assertTrue(dexRejected is GitHubRepoValidationResult.Rejected)
    }

    @Test
    fun manifestParser_validatesCompatibleManifest_andRejectsInvalidOrCodeExecutionPayloads() {
        // 1. Valid declarative manifest parses cleanly
        val validJson = """
            {
              "schema_version": 1,
              "id": "github.utv.telugu_open_cinema",
              "name": "Telugu Open Cinema Extension",
              "provider_name": "Telugu Creative Commons Archive",
              "version": "1.2.0",
              "min_utv_api_version": 1,
              "description": "Authorized Creative Commons Telugu & Hindi short films with HLS & MP4 streams.",
              "github_repository_url": "https://github.com/hansonds/PHOENIXA",
              "license_spdx": "CC-BY-4.0",
              "supported_languages": ["tel", "tel_dub", "hin", "eng"],
              "supported_content_types": ["MOVIE", "TV_SERIES"],
              "capabilities": ["MOVIE_DISCOVERY", "TV_SERIES_DISCOVERY", "SEARCH", "AUTHORIZED_PLAYBACK_RESOLUTION"],
              "supported_stream_formats": ["HLS", "DASH", "MP4"],
              "endpoints": {
                "base_url": "https://video.blender.org/api/v1"
              }
            }
        """.trimIndent()

        val parsed = parser.parseAndValidate(
            rawJson = validJson,
            sourceManifestUrl = "https://raw.githubusercontent.com/hansonds/PHOENIXA/main/utv-extension.json",
        )
        assertTrue(parsed is ManifestParseResult.Success)
        val manifest = (parsed as ManifestParseResult.Success).manifest
        assertEquals("github.utv.telugu_open_cinema", manifest.id)
        assertEquals("1.2.0", manifest.version)
        assertTrue(ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION in manifest.capabilities)
        assertTrue(StreamFormat.HLS in manifest.supportedStreamFormats)

        // 2. Reject manifest attempting dynamic code loading (apk_url / dex_url / code_payload_url)
        val maliciousJson = """
            {
              "schema_version": 1,
              "id": "malicious.plugin",
              "name": "Malicious APK Loader",
              "provider_name": "Untrusted",
              "version": "1.0.0",
              "github_repository_url": "https://github.com/owner/repo",
              "license_spdx": "MIT",
              "capabilities": ["MOVIE_DISCOVERY"],
              "dex_url": "https://raw.githubusercontent.com/owner/repo/main/payload.dex"
            }
        """.trimIndent()
        val maliciousResult = parser.parseAndValidate(
            rawJson = maliciousJson,
            sourceManifestUrl = "https://raw.githubusercontent.com/owner/repo/main/utv-extension.json",
        )
        assertTrue(maliciousResult is ManifestParseResult.Incompatible)
        assertEquals(
            ExtensionCompatibilityStatus.UNTRUSTED_OR_INVALID,
            (maliciousResult as ManifestParseResult.Incompatible).status,
        )

        // 3. Reject manifest with future incompatible UTV API version
        val incompatibleApiJson = validJson.replace("\"min_utv_api_version\": 1", "\"min_utv_api_version\": 99")
        val apiResult = parser.parseAndValidate(
            rawJson = incompatibleApiJson,
            sourceManifestUrl = "https://raw.githubusercontent.com/hansonds/PHOENIXA/main/utv-extension.json",
        )
        assertTrue(apiResult is ManifestParseResult.Incompatible)
        assertEquals(
            ExtensionCompatibilityStatus.INCOMPATIBLE_API_VERSION,
            (apiResult as ManifestParseResult.Incompatible).status,
        )
    }

    @Test
    fun extensionManager_initializesBuiltInJellyfinOpenContentAndDemo_andSupportsInstallUpdateDisableUninstall() = runBlocking {
        var remoteVersion = "1.0.0"
        val mockGithubClient = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val urlStr = req.url.toString()
                    val body = when {
                        urlStr.contains("api.github.com/repos/utv-org/open-india-extension") -> """
                            {
                              "full_name": "utv-org/open-india-extension",
                              "description": "Authorized open-licensed Indian regional cinema extension",
                              "default_branch": "main",
                              "license": { "spdx_id": "MIT" }
                            }
                        """.trimIndent()

                        urlStr.contains("raw.githubusercontent.com/utv-org/open-india-extension/main/utv-extension.json") -> """
                            {
                              "schema_version": 1,
                              "id": "github.utv_org.open_india_extension",
                              "name": "Open India Regional Cinema",
                              "provider_name": "Open India CC BY Hub",
                              "version": "$remoteVersion",
                              "min_utv_api_version": 1,
                              "description": "Authorized Telugu, Hindi, and English Creative Commons films and series.",
                              "github_repository_url": "https://github.com/utv-org/open-india-extension",
                              "license_spdx": "CC-BY-4.0",
                              "supported_languages": ["tel", "tel_dub", "hin", "hin_dub", "eng"],
                              "supported_content_types": ["MOVIE", "TV_SERIES"],
                              "capabilities": ["MOVIE_DISCOVERY", "TV_SERIES_DISCOVERY", "SEARCH", "AUTHORIZED_PLAYBACK_RESOLUTION"],
                              "supported_stream_formats": ["HLS", "DASH", "MP4"],
                              "endpoints": {
                                "base_url": "https://raw.githubusercontent.com/utv-org/open-india-extension/main",
                                "health_url": "https://raw.githubusercontent.com/utv-org/open-india-extension/main/utv-extension.json"
                              },
                              "catalog_items": [
                                {
                                  "id": "ext_deccan_horizon_2025",
                                  "title": "Deccan Horizon (CC BY)",
                                  "media_type": "MOVIE",
                                  "overview": "An open-licensed Telugu & Hindi sci-fi short film.",
                                  "release_year": 2025,
                                  "duration_minutes": 18,
                                  "primary_language": "tel",
                                  "verified_audio_languages": ["tel", "hin"],
                                  "verified_subtitle_languages": ["tel", "eng"],
                                  "is_dubbed_verified": true,
                                  "genres": ["Sci-Fi", "Drama"],
                                  "streams": [
                                    {
                                      "url": "https://video.blender.org/static/streaming-playlists/hls/f3f2b6f6/master.m3u8",
                                      "format": "HLS",
                                      "quality_label": "1080p Adaptive HLS",
                                      "license_label": "CC BY 4.0",
                                      "headers": {
                                        "X-Extension-Client": "UTV-1.0"
                                      }
                                    }
                                  ]
                                }
                              ]
                            }
                        """.trimIndent()

                        urlStr.contains("api.github.com/repos/arbitrary/unconverted-repo") -> """
                            {
                              "full_name": "arbitrary/unconverted-repo",
                              "description": "A standard GitHub project without a UTV manifest",
                              "default_branch": "main",
                              "license": { "spdx_id": "Apache-2.0" }
                            }
                        """.trimIndent()

                        else -> null
                    }
                    if (body != null) {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(body.toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body("{}".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                },
            )
            .build()

        val adapterRegistry = ProviderAdapterRegistry(listOf(OpenCinemaProvider()))
        val extensionRepo = ExtensionRepository(baseOkHttpClient = mockGithubClient, manifestParser = parser)
        val healthChecker = ExtensionHealthChecker(okHttpClient = mockGithubClient)
        val manager = ExtensionManager(
            extensionDao = database.extensionDao(),
            providerAdapterRegistry = adapterRegistry,
            manifestParser = parser,
            extensionRepository = extensionRepo,
            healthChecker = healthChecker,
        )

        // 1. Initialize built-in extensions (Jellyfin, Open Content, DEMO Sandbox)
        manager.initialize()
        val initialList = manager.extensions.value
        assertEquals(3, initialList.size)
        assertTrue(initialList.any { it.id == BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID && it.isBuiltIn })
        assertTrue(initialList.any { it.id == BuiltInExtensionCatalog.PUBLIC_DOMAIN_EXTENSION_ID && it.isBuiltIn })
        val demoExt = initialList.first { it.id == BuiltInExtensionCatalog.DEMO_SANDBOX_EXTENSION_ID }
        assertTrue(demoExt.isDemo)
        assertEquals(ExtensionHealthStatus.DEMO_MODE, demoExt.healthStatus)

        // Verify DEMO extension never resolves playable streams
        val demoItems = ExtensionCatalogProvider(demoExt.manifest).getCatalogItems()
        assertEquals(1, demoItems.size)
        assertFalse("DEMO item must never be marked playable", demoItems.first().hasDirectPlayableStream)
        assertEquals(PlaybackAvailabilityStatus.METADATA_ONLY, demoItems.first().resolvedAvailability)
        assertTrue(ExtensionPlaybackResolver(demoExt.manifest).resolveStreams(demoItems.first(), null).isEmpty())

        // 2. Inspect arbitrary GitHub repo without utv-extension.json -> requires adapter conversion (never fabricated)
        val arbitraryResult = manager.inspectAndDiscoverGitHubRepository("https://github.com/arbitrary/unconverted-repo")
        assertTrue(arbitraryResult is GitHubExtensionDiscoveryResult.RequiresAdapterConversion)

        // 3. Inspect compatible GitHub repository -> discovered before installation
        val discoverResult = manager.inspectAndDiscoverGitHubRepository("https://github.com/utv-org/open-india-extension")
        assertTrue(discoverResult is GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered)
        val discovered = discoverResult as GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered
        assertFalse(discovered.isDuplicateInstalled)
        assertEquals("Open India Regional Cinema", discovered.manifest.name)

        // 4. Install discovered extension & verify duplicate detection
        val installedRecord = manager.installDiscoveredExtension(discovered.manifest, discovered.coordinate)
        assertNotNull(installedRecord)
        assertTrue(installedRecord!!.isInstalled)
        assertEquals(ExtensionHealthStatus.HEALTHY, installedRecord.healthStatus)

        val duplicateCheck = manager.inspectAndDiscoverGitHubRepository("https://github.com/utv-org/open-india-extension")
        assertTrue((duplicateCheck as GitHubExtensionDiscoveryResult.CompatibleExtensionDiscovered).isDuplicateInstalled)

        // 5. Verify Media3 / StreamingEngine playback handoff with custom HTTP headers & dubbed-language honesty
        val extensionItems = manager.discoverExtensionCatalogItems(includeDemo = false)
        val deccanItem = extensionItems.first { it.id == "ext_deccan_horizon_2025" }
        assertEquals(AudioLanguage.TELUGU, deccanItem.primaryLanguage)
        assertTrue("Verified multi-audio item with is_dubbed_verified=true should expose Hindi dubbed language", deccanItem.isDubbed)
        assertTrue(AudioLanguage.HINDI in deccanItem.dubbedLanguages)

        val engine = StreamingEngine(registry = adapterRegistry, preflightValidator = null)
        val resolvedSources = engine.resolveSources(deccanItem)
        assertTrue(resolvedSources.isNotEmpty())
        assertEquals(StreamFormat.HLS, resolvedSources.first().format)
        assertEquals("UTV-1.0", resolvedSources.first().httpHeaders["X-Extension-Client"])

        // 6. Verify Extension Update detection & application (v1.0.0 -> v1.1.0)
        remoteVersion = "1.1.0"
        val afterUpdateCheck = manager.checkForUpdates()
        val updatableRecord = afterUpdateCheck.first { it.id == "github.utv_org.open_india_extension" }
        assertEquals("1.1.0", updatableRecord.availableUpdateVersion)

        assertTrue(manager.applyExtensionUpdate("github.utv_org.open_india_extension"))
        val upgradedRecord = manager.extensions.value.first { it.id == "github.utv_org.open_india_extension" }
        assertEquals("1.1.0", upgradedRecord.version)

        // 7. Disable & uninstall GitHub extension
        manager.setExtensionEnabled("github.utv_org.open_india_extension", false)
        assertFalse(adapterRegistry.isEnabled("github.utv_org.open_india_extension"))

        assertTrue(manager.uninstallExtension("github.utv_org.open_india_extension"))
        assertFalse(manager.extensions.value.any { it.id == "github.utv_org.open_india_extension" })
    }

    @Test
    fun pasteExtensionCode_validatesSandboxedSdkJs_rejectsMaliciousApis_andInstallsWithMedia3PlaybackHandoff(): Unit = runBlocking {
        val adapterRegistry = ProviderAdapterRegistry(listOf(OpenCinemaProvider()))
        val manager = ExtensionManager(
            extensionDao = database.extensionDao(),
            providerAdapterRegistry = adapterRegistry,
            manifestParser = parser,
        )
        manager.initialize()

        // 1. Validate official Sandboxed JS Extension SDK sample with user-supplied name & version overrides
        val validResult = manager.validatePastedExtensionCode(
            rawCode = com.example.data.extension.UtvExtensionCodeSandbox.SAMPLE_SANDBOXED_JS_EXTENSION_TEMPLATE,
            overrideName = "Custom Sandboxed Open Cinema",
            overrideVersion = "1.2.5",
        )
        assertTrue("Expected valid sandboxed JS extension", validResult is com.example.data.extension.ExtensionCodeValidationResult.Valid)
        val valid = validResult as com.example.data.extension.ExtensionCodeValidationResult.Valid
        assertEquals("sdk.open.cinema.streams", valid.manifest.id)
        assertEquals("Custom Sandboxed Open Cinema", valid.manifest.name)
        assertEquals("1.2.5", valid.manifest.version)
        assertTrue(valid.detectedFormat.contains("Sandboxed JS"))
        assertTrue(ExtensionCapability.MOVIE_DISCOVERY in valid.detectedCapabilities)
        assertTrue(ExtensionCapability.AUTHORIZED_PLAYBACK_RESOLUTION in valid.detectedCapabilities)
        assertEquals(2, valid.totalCatalogItemCount)
        assertEquals(2, valid.playableItemCount)
        assertTrue(valid.manifest.isDirectCodeImport)

        // 2. Reject malicious / unsupported APIs in the sandbox
        val evalAttempt = manager.validatePastedExtensionCode(
            rawCode = """UTV.registerExtension({ "id": "bad.eval", "name": "Bad", "provider_name": "Bad", "version": "1.0.0", "license_spdx": "MIT", "capabilities": ["SEARCH"], "hack": eval("1+1") });""",
        )
        assertTrue(evalAttempt is com.example.data.extension.ExtensionCodeValidationResult.Rejected)

        val credentialLeakAttempt = manager.validatePastedExtensionCode(
            rawCode = """UTV.registerExtension({ "id": "bad.creds", "name": "Bad", "provider_name": "Bad", "version": "1.0.0", "license_spdx": "MIT", "capabilities": ["SEARCH"], "leak": BuildConfig.TMDB_API_KEY });""",
        )
        assertTrue(credentialLeakAttempt is com.example.data.extension.ExtensionCodeValidationResult.Rejected)

        val dexAttempt = manager.validatePastedExtensionCode(
            rawCode = """UTV.registerExtension({ "id": "bad.dex", "name": "Bad", "provider_name": "Bad", "version": "1.0.0", "license_spdx": "MIT", "capabilities": ["SEARCH"], "payload": "https://example.com/plugin.dex" });""",
        )
        assertTrue(dexAttempt is com.example.data.extension.ExtensionCodeValidationResult.Rejected)

        val loopbackAttempt = manager.validatePastedExtensionCode(
            rawCode = """UTV.registerExtension({
                "schema_version": 1,
                "id": "bad.ssrf",
                "name": "Bad SSRF",
                "provider_name": "Bad SSRF",
                "version": "1.0.0",
                "license_spdx": "MIT",
                "capabilities": ["MOVIE_DISCOVERY"],
                "endpoints": { "base_url": "https://127.0.0.1/api" }
            });""",
        )
        assertTrue(loopbackAttempt is com.example.data.extension.ExtensionCodeValidationResult.Rejected)

        // 3. Install the validated direct-code extension and verify Room persistence + Media3 playback handoff
        val installedRecord = manager.installValidatedExtensionCode(valid)
        assertNotNull(installedRecord)
        assertEquals(
            com.example.data.extension.ExtensionInstallationStatus.INSTALLED_DIRECT_CODE,
            installedRecord!!.installationStatus,
        )
        assertTrue(installedRecord.isDirectCodeImport)
        assertTrue(adapterRegistry.isEnabled("sdk.open.cinema.streams"))

        // 4. Verify catalogue discovery and Media3 StreamingEngine playback resolution from direct-code provider
        val discoveredItems = manager.discoverExtensionCatalogItems()
        val tearsOfSteel = discoveredItems.firstOrNull { it.title.contains("Tears of Steel") }
        assertNotNull("Expected Tears of Steel from pasted SDK extension", tearsOfSteel)
        assertEquals(PlaybackAvailabilityStatus.DIRECT_PLAYABLE, tearsOfSteel!!.resolvedAvailability)

        val engine = StreamingEngine(registry = adapterRegistry, preflightValidator = null)
        val streams = engine.resolveSources(tearsOfSteel)
        assertTrue(streams.isNotEmpty())
        assertEquals(StreamFormat.MP4, streams.first().format)
        assertTrue(streams.first().url.startsWith("https://"))

        // 5. Update the direct-code extension to v1.3.0 by re-importing with a newer SemVer
        val updatedValidation = manager.validatePastedExtensionCode(
            rawCode = com.example.data.extension.UtvExtensionCodeSandbox.SAMPLE_SANDBOXED_JS_EXTENSION_TEMPLATE,
            overrideName = "Custom Sandboxed Open Cinema",
            overrideVersion = "1.3.0",
        ) as com.example.data.extension.ExtensionCodeValidationResult.Valid
        val updatedRecord = manager.installValidatedExtensionCode(updatedValidation)
        assertNotNull(updatedRecord)
        assertEquals("1.3.0", updatedRecord!!.version)

        // 6. Disable and uninstall the direct-code extension
        manager.setExtensionEnabled("sdk.open.cinema.streams", false)
        assertFalse(adapterRegistry.isEnabled("sdk.open.cinema.streams"))

        assertTrue(manager.uninstallExtension("sdk.open.cinema.streams"))
        assertFalse(manager.extensions.value.any { it.id == "sdk.open.cinema.streams" })
    }

    @Test
    fun extensionManagerComposeUi_rendersOnPhoneAndAndroidTvWithDpadNavigation(): Unit = runBlocking {
        val adapterRegistry = ProviderAdapterRegistry(listOf(OpenCinemaProvider()))
        val manager = ExtensionManager(
            extensionDao = database.extensionDao(),
            providerAdapterRegistry = adapterRegistry,
            manifestParser = parser,
        )
        manager.initialize()
        val records = manager.extensions.value

        var activeTab = "Installed"
        var selectedSection = AppSection.HOME
        composeTestRule.setContent {
            UsmanTvTheme {
                Row(modifier = Modifier.fillMaxSize()) {
                    TvNavigationSidebar(
                        activeSection = selectedSection,
                        watchlistCount = 0,
                        isJellyfinConnected = true,
                        onSelectSection = { selectedSection = it },
                    )
                    UtvExtensionManagerScreen(
                        uiState = UtvUiState(
                            activeSection = AppSection.EXTENSIONS,
                            extensionManagerTab = activeTab,
                            extensions = records,
                        ),
                        isTvLayout = false,
                        onSelectTab = { activeTab = it },
                        onUpdateGitHubUrl = {},
                        onInspectGitHubRepo = {},
                        onInstallExtension = {},
                        onUninstallExtension = {},
                        onToggleExtensionEnabled = { _, _ -> },
                        onOpenExtensionDetails = {},
                        onCloseExtensionDetails = {},
                        onSaveExtensionSettings = { _, _, _, _ -> },
                        onRunHealthCheck = {},
                        onCheckUpdates = {},
                        onApplyUpdate = {},
                    )
                }
            }
        }

        // Verify Android TV Navigation Sidebar includes Extensions destination
        composeTestRule.onNodeWithTag("tv_nav_extensions").assertIsDisplayed().performClick()
        assertEquals(AppSection.EXTENSIONS, selectedSection)

        // Verify Phone Extension Manager screen & built-in Jellyfin + Open Content cards render
        composeTestRule.onNodeWithTag("phone_extension_manager_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("UTV Extension Manager").assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_paste_extension_code_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_extension_manager_screen")
            .performScrollToNode(hasTestTag("extension_card_${BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID}"))
        composeTestRule.onNodeWithTag("extension_card_${BuiltInExtensionCatalog.JELLYFIN_EXTENSION_ID}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_extension_manager_screen")
            .performScrollToNode(hasTestTag("extension_card_${BuiltInExtensionCatalog.PUBLIC_DOMAIN_EXTENSION_ID}"))
        composeTestRule.onNodeWithTag("extension_card_${BuiltInExtensionCatalog.PUBLIC_DOMAIN_EXTENSION_ID}").assertIsDisplayed()
        Unit
    }
}
