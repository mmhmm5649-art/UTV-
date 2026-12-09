package com.example.ui.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SeriesTrackPreferenceEntity
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.player.PlaybackLanguageManager
import com.example.ui.components.BadgeTone
import com.example.ui.components.CinematicArtworkImage
import com.example.ui.components.CinematicPosterCard
import com.example.ui.components.FrostedActionButton
import com.example.ui.components.FrostedElevation
import com.example.ui.components.FrostedFilterChip
import com.example.ui.components.FrostedPanel
import com.example.ui.components.MatteBadge
import com.example.ui.components.availabilityBadgeTone
import com.example.ui.theme.CinemaAzure
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimSolid
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey

private val PhoneDetailScrim = Brush.verticalGradient(
    0.0f to ScrimMedium,
    0.35f to ScrimClear,
    0.72f to ScrimMedium,
    1.0f to ScrimSolid,
)

@Composable
fun PhoneMediaDetailScreen(
    item: MediaItem,
    isLoadingDetails: Boolean,
    selectedSeasonNumber: Int,
    inWatchlist: Boolean,
    isResolvingStream: Boolean,
    streamUnavailableMessage: String?,
    similarItems: List<MediaItem>,
    onBack: () -> Unit,
    onPlay: (MediaItem, Episode?) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onOpenSimilar: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedSeriesTrackPref: SeriesTrackPreferenceEntity? = null,
) {
    BackHandler(onBack = onBack)

    val status = item.resolvedAvailability
    val activeSeason = item.seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber }
        ?: item.seasons.firstOrNull()
    val detailAccent = remember(item.id) { accentColorForKey(item.id) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(detailAccent.copy(alpha = 0.22f), ScrimClear),
                        center = Offset(size.width * 0.5f, 150f),
                        radius = size.width * 0.85f,
                    ),
                )
            }
            .testTag("phone_detail_screen"),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "phone_detail_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp)
                    .background(MidnightBlack),
            ) {
                CinematicArtworkImage(
                    artwork = item.backdropArtwork,
                    contentDescription = "${item.title} backdrop",
                    modifier = Modifier.fillMaxSize(),
                )
                Box(modifier = Modifier.fillMaxSize().background(PhoneDetailScrim))

                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(12.dp)
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MidnightBlack.copy(alpha = 0.72f))
                        .testTag("phone_detail_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = TextPrimary,
                    )
                }
            }
        }

        item(key = "phone_detail_meta") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        MatteBadge(
                            text = status.badgeLabel,
                            tone = availabilityBadgeTone(status),
                        )
                    }
                    item { MatteBadge(text = item.mediaType.label.uppercase(), tone = BadgeTone.ACCENT) }
                    item { MatteBadge(text = item.qualityLabel) }
                    item {
                        MatteBadge(
                            text = "${item.primaryLanguage.displayName} (${item.primaryLanguage.iso639_2})",
                            tone = if (item.primaryLanguage.iso639_2 == "tel") BadgeTone.CRIMSON else BadgeTone.DEFAULT,
                        )
                    }
                    if (item.isDubbed) {
                        item { MatteBadge(text = "DUB", tone = BadgeTone.DUBBED) }
                    }
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                if (item.metadataSummary.isNotEmpty()) {
                    Text(
                        text = item.metadataSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = IceBlue,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val hasPrimaryLaunchAction = status == PlaybackAvailabilityStatus.DIRECT_PLAYABLE
                    if (hasPrimaryLaunchAction) {
                        FrostedActionButton(
                            text = if (isResolvingStream) "Loading…" else stringResource(R.string.action_play),
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            enabled = !isResolvingStream,
                            onClick = { onPlay(item, null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("phone_detail_play_button"),
                        )
                    }
                    FrostedActionButton(
                        text = if (inWatchlist) "Saved" else "Watchlist",
                        icon = if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add,
                        isPrimary = !hasPrimaryLaunchAction,
                        isSelected = inWatchlist,
                        onClick = { onToggleWatchlist(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                if (item.availableAudioLanguages.isNotEmpty() || item.availableSubtitleLanguages.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (item.availableAudioLanguages.isNotEmpty()) {
                            Text(
                                text = "Verified Audio: ${item.availableAudioLanguages.joinToString(", ") { it.uppercase() }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = IceBlue,
                            )
                        }
                        if (item.availableSubtitleLanguages.isNotEmpty()) {
                            Text(
                                text = "Verified Subtitles: ${item.availableSubtitleLanguages.joinToString(", ") { it.uppercase() }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        if (streamUnavailableMessage != null || status != PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
            item(key = "phone_stream_notice") {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = if (streamUnavailableMessage != null || status == PlaybackAvailabilityStatus.UNAVAILABLE) StatusError else IceBlue,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = streamUnavailableMessage ?: when (status) {
                                PlaybackAvailabilityStatus.UNAVAILABLE -> "Currently unavailable for direct streaming."
                                else -> "No validated direct stream is currently available for this title."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        item(key = "phone_detail_source") {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SOURCE: ${item.providerName}  •  ${item.licenceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CinemaAzure,
                    )
                    if (item.cast.isNotEmpty()) {
                        Text(
                            text = "Cast: ${item.cast.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val audioCodes = (item.availableAudioLanguages.ifEmpty { listOf(item.primaryLanguage.iso639_2) }).distinct()
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(audioCodes) { code ->
                            val isTel = code.equals("tel", ignoreCase = true) || code.equals("te", ignoreCase = true)
                            MatteBadge(
                                text = "Audio: ${PlaybackLanguageManager.displayNameWithIso(code, code.uppercase())}",
                                tone = if (isTel) BadgeTone.CRIMSON else BadgeTone.ACCENT,
                            )
                        }
                        selectedSeriesTrackPref?.let { pref ->
                            val savedSummary = buildList {
                                pref.audioLanguageCode?.let { add(it.uppercase()) }
                                pref.subtitlesEnabled?.let { enabled ->
                                    add(if (enabled) "CC: ${pref.subtitleLanguageCode?.uppercase() ?: "ON"}" else "CC: OFF")
                                }
                            }.joinToString(" • ")
                            if (savedSummary.isNotEmpty()) {
                                item {
                                    MatteBadge(text = "Saved • $savedSummary", tone = BadgeTone.GOLD)
                                }
                            }
                        }
                    }
                }
            }
        }

        // TV Series Season Tabs & Episodes
        if (item.mediaType == MediaType.TV_SERIES) {
            item(key = "phone_seasons_header") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Episodes",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        if (isLoadingDetails) {
                            CircularProgressIndicator(
                                color = IceBlue,
                                trackColor = ProgressTrack,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (item.seasons.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(item.seasons, key = { it.seasonNumber }) { season ->
                                FrostedFilterChip(
                                    label = "${season.title} (${season.episodes.size})",
                                    selected = season.seasonNumber == activeSeason?.seasonNumber,
                                    onClick = { onSelectSeason(season.seasonNumber) },
                                )
                            }
                        }
                    }
                }
            }

            val episodes = activeSeason?.episodes.orEmpty()
            items(episodes, key = { it.id }) { ep ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkGraphite)
                        .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp))
                        .then(if (item.hasDirectPlayableStream) Modifier.clickable { onPlay(item, ep) } else Modifier)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MidnightNavy),
                    ) {
                        CinematicArtworkImage(
                            artwork = ep.thumbnail ?: item.backdropArtwork,
                            contentDescription = "${ep.title} thumbnail",
                            modifier = Modifier.fillMaxSize(),
                        )
                        ep.watchProgress?.let { prog ->
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(ProgressTrack),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(prog.coerceIn(0.02f, 1f))
                                        .height(3.dp)
                                        .background(SoftBlue),
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "${ep.episodeCode}${ep.runtimeMinutes?.let { " • ${it}m" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = IceBlue,
                        )
                        Text(
                            text = ep.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (ep.overview.isNotBlank()) {
                            Text(
                                text = ep.overview,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (similarItems.isNotEmpty()) {
            item(key = "phone_similar_rail") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Similar Titles",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(similarItems, key = { it.id }) { sim ->
                            CinematicPosterCard(
                                item = sim,
                                cardWidth = 124.dp,
                                onClick = { onOpenSimilar(sim) },
                            )
                        }
                    }
                }
            }
        }
    }
}
