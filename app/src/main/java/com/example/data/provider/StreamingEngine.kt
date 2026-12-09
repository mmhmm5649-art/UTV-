package com.example.data.provider

import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.StreamFormat
import com.example.domain.model.StreamSource
import com.example.domain.provider.PlaybackLookupQuery
import com.example.domain.provider.ProviderAdapterState
import com.example.domain.provider.ProviderDescriptor
import com.example.domain.provider.ProviderTrustTier
import com.example.domain.provider.StreamUrlValidator
import com.example.domain.provider.StreamingSourceAdapter
import com.example.domain.provider.StreamingSourceProvider
import com.example.domain.provider.TitleMatchVerifier
import com.example.player.DeviceCodecProfile
import com.example.player.HardwareCodecCapabilities
import com.example.ui.state.QualityTarget
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI

/**
 * Dynamic extension & streaming adapter registry (patterned after modular addon/extension managers).
 * Supports built-in authorized providers plus runtime-registered compatible [StreamingSourceAdapter] extensions,
 * enable/disable toggles, and transparent licensing metadata inspection.
 */
class ProviderAdapterRegistry(
    initialProviders: List<StreamingSourceProvider> = emptyList(),
) {
    private val adapters = linkedMapOf<String, StreamingSourceAdapter>()
    private val disabledIds = linkedSetOf<String>()

    private val _adapterStates = MutableStateFlow<List<ProviderAdapterState>>(emptyList())
    val adapterStates: StateFlow<List<ProviderAdapterState>> = _adapterStates.asStateFlow()

    init {
        initialProviders.forEach { registerProvider(it) }
    }

    @Synchronized
    fun registerProvider(provider: StreamingSourceProvider) {
        val adapter = provider as? StreamingSourceAdapter ?: LegacyProviderAdapterWrapper(provider)
        adapters[adapter.providerId] = adapter
        publishStatesLocked()
    }

    @Synchronized
    fun unregisterProvider(providerId: String): Boolean {
        val removed = adapters.remove(providerId) != null
        disabledIds.remove(providerId)
        if (removed) publishStatesLocked()
        return removed
    }

    @Synchronized
    fun setEnabled(providerId: String, enabled: Boolean) {
        if (providerId !in adapters) return
        if (enabled) disabledIds.remove(providerId) else disabledIds.add(providerId)
        publishStatesLocked()
    }

    @Synchronized
    fun isEnabled(providerId: String): Boolean = providerId in adapters && providerId !in disabledIds

    @Synchronized
    fun enabledAdapters(): List<StreamingSourceAdapter> =
        adapters.values
            .filter { it.providerId !in disabledIds }
            .sortedBy { it.descriptor.priorityOrder }

    @Synchronized
    fun allDescriptors(): List<ProviderDescriptor> =
        adapters.values
            .map { it.descriptor }
            .sortedBy { it.priorityOrder }

    private fun publishStatesLocked() {
        _adapterStates.value = adapters.values
            .sortedBy { it.descriptor.priorityOrder }
            .map { adapter ->
                ProviderAdapterState(
                    descriptor = adapter.descriptor,
                    isEnabled = adapter.providerId !in disabledIds,
                )
            }
    }

    private class LegacyProviderAdapterWrapper(
        private val delegate: StreamingSourceProvider,
    ) : StreamingSourceAdapter {
        override val providerId: String = delegate.providerId
        override val providerName: String = delegate.providerName
        override val descriptor: ProviderDescriptor = ProviderDescriptor(
            providerId = delegate.providerId,
            providerName = delegate.providerName,
            licenceName = "Authorized Adapter Extension",
            apiTermsSummary = "Custom registered StreamingSourceProvider adapter",
            supportedFormats = setOf(StreamFormat.HLS, StreamFormat.DASH, StreamFormat.MP4),
            supportsCrossProviderLookup = false,
            isUserExtension = true,
            trustTier = ProviderTrustTier.REGISTERED_EXTENSION,
            priorityOrder = 80,
        )

        override fun canHandle(mediaItem: MediaItem): Boolean = delegate.canHandle(mediaItem)

        override suspend fun resolveStreams(mediaItem: MediaItem, episode: Episode?): List<StreamSource> =
            delegate.resolveStreams(mediaItem, episode)
    }
}

/**
 * Deterministic stream scoring engine selecting optimal adaptive/MP4 streams while
 * guaranteeing host & provider diversity for failover without ever duplicating broken CDNs.
 */
object StreamSourceScorer {

    fun scoreAndRank(
        sources: List<StreamSource>,
        owningProviderId: String,
        preferredQuality: QualityTarget = QualityTarget.AUTO,
        codecProfile: DeviceCodecProfile = HardwareCodecCapabilities.conservativeFallback(),
    ): List<StreamSource> {
        if (sources.isEmpty()) return emptyList()

        val cleaned = StreamUrlValidator.filterValidSources(sources)
            .filterNot { TitleMatchVerifier.isTrailerOrNonFeature(it.qualityLabel) }

        val scored = cleaned.map { source ->
            val score = computeScore(
                source = source,
                owningProviderId = owningProviderId,
                preferredQuality = preferredQuality,
                codecProfile = codecProfile,
            )
            source to score
        }.sortedByDescending { it.second }

        // Keep top overall source first, then diversify distinct CDN hosts in priority order
        // so automatic failover immediately tries a different host/provider rather than failing on the same CDN.
        val distinctHostOrder = mutableListOf<StreamSource>()
        val sameHostSecondaries = mutableListOf<StreamSource>()
        val seenHosts = mutableSetOf<String>()

        scored.forEach { (src, _) ->
            val host = extractHost(src.url)
            if (host.isNotBlank() && seenHosts.add(host)) {
                distinctHostOrder += src
            } else {
                sameHostSecondaries += src
            }
        }
        return (distinctHostOrder + sameHostSecondaries).distinctBy { it.url }
    }

    internal fun computeScore(
        source: StreamSource,
        owningProviderId: String,
        preferredQuality: QualityTarget,
        codecProfile: DeviceCodecProfile,
    ): Int {
        var score = 0

        // 1. Verified HTTP pass from preflight probe
        if (source.httpStatusCode != null && source.httpStatusCode in 200..299) {
            score += 120
        }

        // 2. Primary owning provider match (prevents cross-provider mirror overriding primary CDN unnecessarily)
        if (source.providerId == owningProviderId || source.providerId.startsWith(owningProviderId)) {
            score += 80
        }

        // 3. Container & adaptive streaming preference
        score += when (source.format) {
            StreamFormat.HLS -> 45
            StreamFormat.DASH -> 40
            StreamFormat.MP4 -> 35
            StreamFormat.MKV -> 25
            StreamFormat.WEBM -> if ("vp9" in codecProfile.supportedVideoCodecs || "vp8" in codecProfile.supportedVideoCodecs) 22 else 8
            StreamFormat.MPEG_TS -> 12
            StreamFormat.AUTO -> 10
        }

        // 4. Resolution alignment against QualityTarget
        val height = extractHeightHint(source.qualityLabel)
        score += when (preferredQuality) {
            QualityTarget.AUTO -> when {
                source.format == StreamFormat.HLS || source.format == StreamFormat.DASH -> 25
                height in 720..1080 -> 24
                height > 1080 -> 18
                height in 480..719 -> 14
                else -> 10
            }
            QualityTarget.HD_1080 -> when {
                height in 900..1080 -> 30
                height in 720..899 -> 20
                source.format == StreamFormat.HLS || source.format == StreamFormat.DASH -> 22
                height > 1080 -> 8
                else -> 12
            }
            QualityTarget.HD_720 -> when {
                height in 640..720 -> 30
                height in 480..639 -> 20
                source.format == StreamFormat.HLS || source.format == StreamFormat.DASH -> 18
                height > 720 -> 6
                else -> 10
            }
            QualityTarget.DATA_SAVER -> when {
                height in 240..480 -> 32
                source.qualityLabel.contains("mobile", ignoreCase = true) -> 26
                source.format == StreamFormat.HLS -> 16
                height > 720 -> -15
                else -> 10
            }
        }

        // 5. Subtitle bonus
        if (source.subtitles.isNotEmpty()) {
            score += 10
        }

        return score
    }

    private fun extractHeightHint(qualityLabel: String): Int {
        if (qualityLabel.contains("4K", ignoreCase = true) || qualityLabel.contains("2160")) return 2160
        val match = Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(qualityLabel)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun extractHost(url: String): String {
        return runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
    }
}

/**
 * Parallel multi-provider source resolution engine:
 * 1. Refuses to fabricate streams for metadata-only entries (e.g., TVmaze broadcast entries).
 * 2. Resolves streams from the item's owning provider + direct streams.
 * 3. Simultaneously searches other enabled authorized adapters (via [StreamingSourceAdapter.searchAuthorizedSources])
 *    with strict title/year/episode verification so alternative legitimate mirrors are available for failover.
 * 4. Runs [StreamPreflightValidator] deep probe + [StreamSourceScorer] ranking before returning playable sources.
 */
class StreamingEngine(
    val registry: ProviderAdapterRegistry,
    private val preflightValidator: StreamPreflightValidator? = null,
    private val codecProfileProvider: () -> DeviceCodecProfile = { HardwareCodecCapabilities.conservativeFallback() },
) {
    suspend fun resolveSources(
        mediaItem: MediaItem,
        episode: Episode? = null,
        preferredQuality: QualityTarget = QualityTarget.AUTO,
    ): List<StreamSource> {
        // Strictly refuse to fabricate streams for non-direct or metadata-only entries
        if (mediaItem.resolvedAvailability != PlaybackAvailabilityStatus.DIRECT_PLAYABLE ||
            !mediaItem.hasDirectPlayableStream ||
            mediaItem.providerId == TvMazeMetadataProvider.PROVIDER_ID ||
            mediaItem.providerId == "justwatch_in"
        ) {
            return emptyList()
        }

        val enabledAdapters = registry.enabledAdapters()
        val owningAdapter = enabledAdapters.firstOrNull { it.canHandle(mediaItem) }
        val directSources = StreamUrlValidator.filterValidSources(
            episode?.directStreams.orEmpty().ifEmpty { mediaItem.directStreams },
        )

        // If the owning provider was explicitly disabled by user and no direct user/server override applies,
        // still allow cross-provider authorized adapters if they match cleanly, or return empty if none match.
        val query = PlaybackLookupQuery(
            mediaItem = mediaItem,
            episode = episode,
            preferredLanguage = mediaItem.primaryLanguage,
            maxVideoHeight = when (preferredQuality) {
                QualityTarget.DATA_SAVER -> 480
                QualityTarget.HD_720 -> 720
                QualityTarget.HD_1080 -> 1080
                QualityTarget.AUTO -> 2160
            },
        )

        val parallelCandidates = supervisorScope {
            val primaryJob = async {
                if (owningAdapter != null) {
                    withTimeoutOrNull(ADAPTER_TIMEOUT_MS) {
                        runCatching { owningAdapter.resolveStreams(mediaItem, episode) }.getOrDefault(emptyList())
                    }.orEmpty()
                } else {
                    emptyList()
                }
            }

            val crossProviderJobs = enabledAdapters
                .filter { adapter ->
                    adapter.providerId != owningAdapter?.providerId &&
                        adapter.descriptor.supportsCrossProviderLookup
                }
                .map { adapter ->
                    async {
                        withTimeoutOrNull(CROSS_LOOKUP_TIMEOUT_MS) {
                            runCatching { adapter.searchAuthorizedSources(query) }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                }

            val primaryResults = primaryJob.await()
            val mirrorResults = crossProviderJobs.awaitAll().flatten()
            (directSources + primaryResults + mirrorResults)
        }

        val cleanCandidates = StreamUrlValidator.filterValidSources(parallelCandidates)
            .filterNot { TitleMatchVerifier.isTrailerOrNonFeature(it.qualityLabel) }

        if (cleanCandidates.isEmpty()) return emptyList()

        // Pre-rank candidates before network preflight so the most promising streams are probed first
        val codecProfile = runCatching { codecProfileProvider() }.getOrElse { HardwareCodecCapabilities.conservativeFallback() }
        val preRanked = StreamSourceScorer.scoreAndRank(
            sources = cleanCandidates,
            owningProviderId = mediaItem.providerId,
            preferredQuality = preferredQuality,
            codecProfile = codecProfile,
        )

        val validated = if (preflightValidator != null) {
            preflightValidator.validateAndPrioritize(preRanked, maxSourcesToProbe = 4).prioritizedSources
        } else {
            preRanked
        }

        return StreamSourceScorer.scoreAndRank(
            sources = validated,
            owningProviderId = mediaItem.providerId,
            preferredQuality = preferredQuality,
            codecProfile = codecProfile,
        )
    }

    companion object {
        private const val ADAPTER_TIMEOUT_MS = 8_500L
        private const val CROSS_LOOKUP_TIMEOUT_MS = 5_500L
    }
}
