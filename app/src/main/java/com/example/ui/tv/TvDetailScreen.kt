package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimSolid
import com.example.ui.theme.ScrimStrong
import com.example.ui.theme.SelectedSurface
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey

private val DetailLeftScrim = Brush.horizontalGradient(
    0.0f to ScrimStrong,
    0.50f to ScrimMedium,
    1.0f to ScrimClear,
)

private val DetailBottomScrim = Brush.verticalGradient(
    0.0f to ScrimClear,
    0.55f to ScrimMedium,
    1.0f to ScrimSolid,
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvMediaDetailScreen(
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

    val primaryFocus = remember(item.id) { FocusRequester() }
    val status = item.resolvedAvailability

    LaunchedEffect(item.id) {
        runCatching { primaryFocus.requestFocus() }
    }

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
                        center = Offset(size.width * 0.72f, 180f),
                        radius = size.width * 0.78f,
                    ),
                )
            }
            .testTag("tv_detail_screen"),
        contentPadding = PaddingValues(bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        // Full-Bleed Detail Hero Header
        item(key = "detail_hero_${item.id}") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .background(MidnightBlack),
            ) {
                CinematicArtworkImage(
                    artwork = item.backdropArtwork,
                    contentDescription = "${item.title} artwork",
                    modifier = Modifier.fillMaxSize(),
                )
                Box(modifier = Modifier.fillMaxSize().background(DetailLeftScrim))
                Box(modifier = Modifier.fillMaxSize().background(DetailBottomScrim))

                // Back Button (top-left)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 40.dp, top = 24.dp),
                ) {
                    FrostedActionButton(
                        text = stringResource(R.string.action_back),
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClick = onBack,
                        modifier = Modifier.testTag("tv_detail_back_button"),
                    )
                }

                // Title, Metadata & Action Bar (bottom-left)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 40.dp, end = 40.dp, bottom = 24.dp)
                        .widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MatteBadge(
                            text = status.badgeLabel,
                            tone = availabilityBadgeTone(status),
                        )
                        MatteBadge(text = item.mediaType.label.uppercase(), tone = BadgeTone.ACCENT)
                        MatteBadge(text = item.qualityLabel)
                        MatteBadge(
                            text = "${item.primaryLanguage.displayName} (${item.primaryLanguage.iso639_2})",
                            tone = if (item.primaryLanguage.iso639_2 == "tel") BadgeTone.CRIMSON else BadgeTone.DEFAULT,
                        )
                        if (item.isDubbed) {
                            MatteBadge(text = "DUBBED", tone = BadgeTone.DUBBED)
                        }
                        MatteBadge(text = item.providerName)
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.displayMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (item.metadataSummary.isNotEmpty()) {
                        Text(
                            text = item.metadataSummary,
                            style = MaterialTheme.typography.titleSmall,
                            color = IceBlue,
                        )
                    }

                    Text(
                        text = item.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (item.availableAudioLanguages.isNotEmpty() || item.availableSubtitleLanguages.isNotEmpty()) {
                        val parts = buildList {
                            if (item.availableAudioLanguages.isNotEmpty()) {
                                add("Audio: ${item.availableAudioLanguages.joinToString(", ") { it.uppercase() }}")
                            }
                            if (item.availableSubtitleLanguages.isNotEmpty()) {
                                add("Subtitles: ${item.availableSubtitleLanguages.joinToString(", ") { it.uppercase() }}")
                            }
                        }
                        Text(
                            text = parts.joinToString("   •   "),
                            style = MaterialTheme.typography.labelSmall,
                            color = IceBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .focusRestorer { primaryFocus }
                            .focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val hasPrimaryLaunchAction = status == PlaybackAvailabilityStatus.DIRECT_PLAYABLE

                        if (hasPrimaryLaunchAction) {
                            val playLabel = when {
                                isResolvingStream -> "Resolving Stream…"
                                item.mediaType == MediaType.TV_SERIES && activeSeason?.episodes?.isNotEmpty() == true ->
                                    "Play ${activeSeason.episodes.first().episodeCode}"
                                else -> stringResource(R.string.action_play)
                            }

                            FrostedActionButton(
                                text = playLabel,
                                icon = Icons.Filled.PlayArrow,
                                isPrimary = true,
                                enabled = !isResolvingStream,
                                onClick = { onPlay(item, null) },
                                modifier = Modifier
                                    .focusRequester(primaryFocus)
                                    .testTag("tv_detail_play_button"),
                            )
                        }

                        FrostedActionButton(
                            text = if (inWatchlist) stringResource(R.string.action_in_watchlist) else stringResource(R.string.action_add_watchlist),
                            icon = if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add,
                            isPrimary = !hasPrimaryLaunchAction,
                            isSelected = inWatchlist,
                            onClick = { onToggleWatchlist(item) },
                            modifier = (if (!hasPrimaryLaunchAction) Modifier.focusRequester(primaryFocus) else Modifier)
                                .testTag("tv_detail_watchlist_button"),
                        )

                        if (isResolvingStream) {
                            CircularProgressIndicator(
                                color = IceBlue,
                                trackColor = ProgressTrack,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        // Honest Stream Availability Banner (only when direct stream unavailable or resolution failed)
        if (streamUnavailableMessage != null || status != PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
            item(key = "detail_stream_notice") {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = if (streamUnavailableMessage != null || status == PlaybackAvailabilityStatus.UNAVAILABLE) StatusError else IceBlue,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = when {
                                    streamUnavailableMessage != null -> stringResource(R.string.stream_unavailable_title)
                                    status == PlaybackAvailabilityStatus.UNAVAILABLE -> "Stream Unavailable"
                                    else -> "No Direct In-App Stream Available"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (streamUnavailableMessage != null || status == PlaybackAvailabilityStatus.UNAVAILABLE) StatusError else TextPrimary,
                            )
                            Text(
                                text = streamUnavailableMessage ?: when (status) {
                                    PlaybackAvailabilityStatus.UNAVAILABLE -> "No active playable stream source could be verified for this title."
                                    else -> "This title currently has no verified in-app stream from ${item.providerName}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        // Source, Licence, Authentic Language Tracks & Cast Metadata Row
        item(key = "detail_credits") {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "AUTHORIZED SOURCE & LICENCE",
                                style = MaterialTheme.typography.labelSmall,
                                color = CinemaAzure,
                            )
                            Text(
                                text = "${item.providerName}  •  ${item.licenceLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            item.directorOrCreator?.let { creator ->
                                Text(
                                    text = "Creator / Network: $creator",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        if (item.cast.isNotEmpty()) {
                            Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "CAST & CONTRIBUTORS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CinemaAzure,
                                )
                                Text(
                                    text = item.cast.joinToString("  •  "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Honest Audio & Subtitle Track Availability + Remembered Series Choice
                    val audioCodes = (item.availableAudioLanguages.ifEmpty { listOf(item.primaryLanguage.iso639_2) }).distinct()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "AUDIO:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        audioCodes.take(5).forEach { code ->
                            val isTel = code.equals("tel", ignoreCase = true) || code.equals("te", ignoreCase = true)
                            MatteBadge(
                                text = PlaybackLanguageManager.displayNameWithIso(code, code.uppercase()),
                                tone = if (isTel) BadgeTone.CRIMSON else BadgeTone.ACCENT,
                            )
                        }
                        if (item.availableSubtitleLanguages.isNotEmpty()) {
                            Text(
                                text = "CC:",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                            item.availableSubtitleLanguages.take(4).forEach { subCode ->
                                MatteBadge(
                                    text = PlaybackLanguageManager.displayNameWithIso(subCode, subCode.uppercase()),
                                    tone = BadgeTone.DEFAULT,
                                )
                            }
                        }
                        selectedSeriesTrackPref?.let { pref ->
                            val savedSummary = buildList {
                                pref.audioLanguageCode?.let { add("Audio: ${it.uppercase()}") }
                                pref.subtitlesEnabled?.let { enabled ->
                                    add(if (enabled) "CC: ${pref.subtitleLanguageCode?.uppercase() ?: "ON"}" else "CC: OFF")
                                }
                                pref.playbackSpeed?.takeIf { it != 1.0f }?.let { add("${it}x") }
                            }.joinToString(" • ")
                            if (savedSummary.isNotEmpty()) {
                                MatteBadge(
                                    text = "Saved • $savedSummary",
                                    tone = BadgeTone.GOLD,
                                )
                            }
                        }
                    }
                }
            }
        }

        // TV Series Season Selector & Episode List
        if (item.mediaType == MediaType.TV_SERIES) {
            item(key = "detail_seasons_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Episodes",
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                        )
                        if (isLoadingDetails) {
                            CircularProgressIndicator(
                                color = IceBlue,
                                trackColor = ProgressTrack,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (item.seasons.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.focusGroup(),
                        ) {
                            items(item.seasons, key = { it.seasonNumber }) { season ->
                                FrostedFilterChip(
                                    label = "${season.title} (${season.episodes.size})",
                                    selected = season.seasonNumber == activeSeason?.seasonNumber,
                                    onClick = { onSelectSeason(season.seasonNumber) },
                                    modifier = Modifier.testTag("tv_season_chip_${season.seasonNumber}"),
                                )
                            }
                        }
                    }
                }
            }

            val episodes = activeSeason?.episodes.orEmpty()
            if (episodes.isNotEmpty()) {
                items(
                    items = episodes,
                    key = { ep -> ep.id },
                ) { episode ->
                    TvEpisodeRowCard(
                        episode = episode,
                        fallbackBackdrop = item.backdropArtwork,
                        isPlayable = item.hasDirectPlayableStream,
                        onPlayEpisode = { onPlay(item, episode) },
                        modifier = Modifier.padding(horizontal = 40.dp),
                    )
                }
            } else if (!isLoadingDetails) {
                item(key = "detail_no_episodes") {
                    Text(
                        text = if (item.hasDirectPlayableStream) {
                            "No individual episodes listed for this series entry. Use Play above to stream the available archive video."
                        } else {
                            "No episode metadata available for this title."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = 40.dp),
                    )
                }
            }
        }

        // Similar Titles Rail
        if (similarItems.isNotEmpty()) {
            item(key = "detail_similar_rail") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Similar Titles",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 40.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.focusGroup(),
                    ) {
                        itemsIndexed(similarItems, key = { _, sim -> sim.id }) { _, sim ->
                            CinematicPosterCard(
                                item = sim,
                                onClick = { onOpenSimilar(sim) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeRowCard(
    episode: Episode,
    fallbackBackdrop: com.example.domain.model.ArtworkSource,
    isPlayable: Boolean,
    onPlayEpisode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isFocused) SelectedSurface else DarkGraphite)
            .border(
                border = if (isFocused) BorderStroke(2.dp, IceBlue) else BorderStroke(1.dp, SubtleDivider),
                shape = shape,
            )
            .testTag("tv_episode_row_${episode.episodeCode}")
            .then(
                if (isPlayable) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = IceBlue),
                        role = Role.Button,
                        onClick = onPlayEpisode,
                    )
                } else {
                    Modifier
                },
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 16:9 Episode Thumbnail + Progress Bar
        Box(
            modifier = Modifier
                .width(192.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MidnightNavy),
        ) {
            CinematicArtworkImage(
                artwork = episode.thumbnail ?: fallbackBackdrop,
                contentDescription = "${episode.title} thumbnail",
                modifier = Modifier.fillMaxSize(),
            )
            if (isPlayable) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(MidnightBlack.copy(alpha = 0.72f))
                        .border(1.dp, if (isFocused) IceBlue else SubtleDivider, RoundedCornerShape(19.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.action_play_episode),
                        tint = if (isFocused) IceBlue else TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            episode.watchProgress?.let { prog ->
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
                            .background(if (isFocused) IceBlue else SoftBlue),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = episode.episodeCode,
                    style = MaterialTheme.typography.labelMedium,
                    color = IceBlue,
                )
                episode.runtimeMinutes?.let { mins ->
                    Text(
                        text = "${mins}m",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                episode.airDate?.let { date ->
                    Text(
                        text = date,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
            }
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isPlayable && isFocused) TextPrimary else ElevatedSurface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = when {
                    !isPlayable -> "Metadata"
                    (episode.watchProgress ?: 0f) in 0.02f..0.94f -> "Resume"
                    else -> "Play"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isPlayable && isFocused) MidnightBlack else if (isPlayable) TextPrimary else TextMuted,
            )
        }
    }
}
