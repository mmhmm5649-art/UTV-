package com.example.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ContentRail
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.LanguageDiscoveryFilter
import com.example.domain.model.MediaItem
import com.example.domain.model.PlaybackAvailabilityStatus
import com.example.domain.model.RailStyle
import com.example.ui.components.BadgeTone
import com.example.ui.components.CinematicArtworkImage
import com.example.ui.components.CinematicPosterCard
import com.example.ui.components.CinematicSkeletonBox
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.FrostedActionButton
import com.example.ui.components.FrostedElevation
import com.example.ui.components.FrostedFilterChip
import com.example.ui.components.FrostedPanel
import com.example.ui.components.MatteBadge
import com.example.ui.components.SpotlightWideCard
import com.example.ui.components.availabilityBadgeTone
import com.example.ui.state.GenreTile
import com.example.ui.state.UtvDiscoveryGenres
import com.example.ui.state.UtvUiState
import com.example.ui.theme.CinemaAzure
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimSoft
import com.example.ui.theme.ScrimSolid
import com.example.ui.theme.ScrimStrong
import com.example.ui.theme.StatusError
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey
import com.example.ui.theme.deepGradientPairForKey

private val HeroLeftScrim = Brush.horizontalGradient(
    0.0f to ScrimStrong,
    0.44f to ScrimMedium,
    0.74f to ScrimSoft,
    1.0f to ScrimClear,
)

private val HeroBottomScrim = Brush.verticalGradient(
    0.0f to ScrimClear,
    0.48f to ScrimSoft,
    0.78f to ScrimMedium,
    1.0f to ScrimSolid,
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvHomeScreen(
    uiState: UtvUiState,
    onPlayItem: (MediaItem) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onSelectHeroIndex: (Int) -> Unit,
    onSelectLanguageFilter: (LanguageDiscoveryFilter) -> Unit,
    onOpenGenreFromHome: (GenreTile) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onRetryLoad: () -> Unit,
    onCardFocused: (railId: String, itemId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryPlayFocus = remember { FocusRequester() }

    LaunchedEffect(uiState.activeHeroItem?.id) {
        if (uiState.selectedItem == null && uiState.activeHeroItem != null) {
            runCatching { primaryPlayFocus.requestFocus() }
        }
    }

    if (uiState.isLoadingHome && uiState.homeRails.isEmpty()) {
        TvHomeSkeleton(modifier = modifier)
        return
    }

    val heroAccent = remember(uiState.activeHeroItem?.id) {
        accentColorForKey(uiState.activeHeroItem?.id ?: "utv_home")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(heroAccent.copy(alpha = 0.20f), ScrimClear),
                        center = Offset(size.width * 0.72f, 180f),
                        radius = size.width * 0.75f,
                    ),
                )
            }
            .testTag("tv_home_screen"),
        contentPadding = PaddingValues(bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        // Featured on UTV Hero Carousel
        uiState.activeHeroItem?.let { hero ->
            item(key = "tv_hero_section") {
                TvHeroBanner(
                    item = hero,
                    featuredCount = uiState.featuredItems.size,
                    selectedIndex = uiState.selectedHeroIndex,
                    inWatchlist = hero.id in uiState.watchlistIds,
                    isResolvingStream = uiState.isResolvingStream,
                    playFocusRequester = primaryPlayFocus,
                    onPlay = { onPlayItem(hero) },
                    onMoreInfo = { onOpenDetails(hero) },
                    onToggleWatchlist = { onToggleWatchlist(hero) },
                    onSelectIndicator = onSelectHeroIndex,
                )
            }
        }

        // Multilingual Discovery Filter Bar (Telugu, Telugu Dubbed, Hindi, Hindi Dubbed, English, Tamil, etc.)
        item(key = "tv_home_language_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .focusGroup()
                        .testTag("tv_home_language_filter_row"),
                ) {
                    items(LanguageDiscoveryFilter.entries, key = { it.name }) { filter ->
                        FrostedFilterChip(
                            label = filter.label,
                            selected = uiState.homeLanguageFilter == filter,
                            onClick = { onSelectLanguageFilter(filter) },
                            modifier = Modifier.testTag("tv_home_lang_chip_${filter.name.lowercase()}"),
                        )
                    }
                }

                // Lightweight TV Focused Preview Strip (zero-reflow quick metadata feedback)
                val focusedPreview = remember(uiState.lastFocusedItemId, uiState.allItems) {
                    uiState.lastFocusedItemId?.let { id ->
                        uiState.allItems.firstOrNull { it.id == id }
                    }
                }
                if (focusedPreview != null && uiState.lastFocusedRailId != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkGraphite.copy(alpha = 0.78f))
                            .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val focusedStatus = focusedPreview.resolvedAvailability
                        MatteBadge(
                            text = focusedStatus.badgeLabel,
                            tone = availabilityBadgeTone(focusedStatus),
                        )
                        MatteBadge(
                            text = focusedPreview.primaryLanguage.iso639_2.uppercase(),
                            tone = BadgeTone.ACCENT,
                        )
                        if (focusedPreview.isDubbed) {
                            MatteBadge(text = "DUBBED", tone = BadgeTone.DUBBED)
                        }
                        Text(
                            text = "${focusedPreview.title}${focusedPreview.releaseYear?.let { " ($it)" } ?: ""} — ${focusedPreview.overview}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Network Warning Banner (only if live archives unreachable while Open Cinema works)
        uiState.homeErrorMessage?.let { errorMsg ->
            item(key = "tv_home_error_banner") {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Partial Catalogue Loaded",
                                style = MaterialTheme.typography.titleMedium,
                                color = StatusError,
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        FrostedActionButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Filled.Refresh,
                            onClick = onRetryLoad,
                            modifier = Modifier.testTag("tv_home_retry_button"),
                        )
                    }
                }
            }
        }

        if (uiState.homeLanguageFilter != LanguageDiscoveryFilter.ALL) {
            val activeLang = uiState.homeLanguageFilter
            item(key = "tv_filtered_language_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${activeLang.label} Titles",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    if (uiState.isLoadingHomeLanguageFilter) {
                        CircularProgressIndicator(
                            color = CinemaAzure,
                            trackColor = ProgressTrack,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        MatteBadge(
                            text = "${uiState.homeLanguageFilteredItems.size} VERIFIED",
                            tone = BadgeTone.ACCENT,
                        )
                    }
                }
            }

            if (uiState.homeLanguageFilteredItems.isEmpty() && !uiState.isLoadingHomeLanguageFilter) {
                item(key = "tv_filtered_language_empty") {
                    FrostedPanel(
                        elevation = FrostedElevation.Elevated,
                        contentPadding = PaddingValues(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "No ${activeLang.label} items matched in connected open archives",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "UTV never fabricates dubbed or regional claims. Connect your Jellyfin media library or switch back to All Languages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            FrostedActionButton(
                                text = "Show All Languages",
                                onClick = { onSelectLanguageFilter(LanguageDiscoveryFilter.ALL) },
                            )
                        }
                    }
                }
            } else {
                val chunkedRows = uiState.homeLanguageFilteredItems.chunked(5)
                itemsIndexed(
                    items = chunkedRows,
                    key = { idx, row -> "lang_row_${activeLang.name}_${idx}_${row.firstOrNull()?.id}" },
                ) { _, rowItems ->
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.focusGroup(),
                    ) {
                        items(rowItems, key = { it.id }) { media ->
                            CinematicPosterCard(
                                item = media,
                                onClick = { onOpenDetails(media) },
                                onFocused = { onCardFocused("lang_${activeLang.name}", media.id) },
                            )
                        }
                    }
                }
            }
        } else {
            // 1. Room-Persisted Continue Watching Rail (strictly when non-empty)
            if (uiState.continueWatching.isNotEmpty()) {
                item(key = "tv_continue_watching_rail") {
                    TvContinueWatchingRail(
                        entries = uiState.continueWatching,
                        onResume = onResumeContinueWatching,
                        onCardFocused = { key -> onCardFocused("continue_watching", key) },
                    )
                }
            }

            // 2. Your Watchlist Rail directly on Home (strictly when non-empty)
            if (uiState.watchlistItems.isNotEmpty()) {
                item(key = "tv_home_watchlist_rail") {
                    TvContentRailSection(
                        rail = ContentRail(
                            id = "home_watchlist",
                            title = "Your Watchlist",
                            subtitle = "Saved movies & series ready whenever you are",
                            items = uiState.watchlistItems,
                        ),
                        onOpenDetails = onOpenDetails,
                        onCardFocused = { itemId -> onCardFocused("home_watchlist", itemId) },
                    )
                }
            }

            // 3. Real Non-Empty Multi-Provider Multilingual & Curated OTT Rails
            items(
                items = uiState.homeRails,
                key = { rail -> rail.id },
            ) { rail ->
                TvContentRailSection(
                    rail = rail,
                    onOpenDetails = onOpenDetails,
                    onCardFocused = { itemId -> onCardFocused(rail.id, itemId) },
                )
            }

            // 4. Explore by Genre colourful rail strip
            item(key = "tv_home_explore_genres") {
                TvHomeExploreGenresRail(onOpenGenre = onOpenGenreFromHome)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvHeroBanner(
    item: MediaItem,
    featuredCount: Int,
    selectedIndex: Int,
    inWatchlist: Boolean,
    isResolvingStream: Boolean,
    playFocusRequester: FocusRequester,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onSelectIndicator: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(468.dp)
            .background(MidnightBlack)
            .testTag("tv_hero_banner"),
    ) {
        Crossfade(
            targetState = item,
            animationSpec = tween(durationMillis = 360),
            label = "tv_hero_backdrop",
            modifier = Modifier.fillMaxSize(),
        ) { heroItem ->
            CinematicArtworkImage(
                artwork = heroItem.backdropArtwork,
                contentDescription = "${heroItem.title} backdrop",
                fallbackSeed = heroItem.id,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Atmospheric directional scrims for text legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HeroLeftScrim),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HeroBottomScrim),
        )

        // Subtle UTV Brand Pill anchored top-right (never intrudes on content)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp, end = 40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MidnightBlack.copy(alpha = 0.65f))
                .border(1.dp, SubtleDivider, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_utv_icon_clean_1796728772661),
                contentDescription = stringResource(R.string.brand_wordmark),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Text(
                text = "FEATURED ON UTV",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = IceBlue,
            )
        }

        // Hero Editorial Overlay (bottom-left anchored)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 40.dp, end = 40.dp, bottom = 30.dp)
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val heroStatus = item.resolvedAvailability
                MatteBadge(
                    text = heroStatus.badgeLabel,
                    tone = availabilityBadgeTone(heroStatus),
                )
                MatteBadge(text = item.providerName.uppercase(), tone = BadgeTone.ACCENT)
                MatteBadge(text = item.qualityLabel, tone = BadgeTone.DEFAULT)
                MatteBadge(
                    text = "${item.primaryLanguage.displayName} (${item.primaryLanguage.iso639_2})",
                    tone = if (item.primaryLanguage.iso639_2 == "tel") BadgeTone.CRIMSON else BadgeTone.DEFAULT,
                )
                if (item.isDubbed) {
                    MatteBadge(text = "DUBBED", tone = BadgeTone.DUBBED)
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.displayLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.metadataSummary.isNotEmpty()) {
                Text(
                    text = item.metadataSummary,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = item.overview,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .focusRestorer { playFocusRequester }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val heroStatus = item.resolvedAvailability
                val hasPrimaryAction = heroStatus == PlaybackAvailabilityStatus.DIRECT_PLAYABLE

                if (hasPrimaryAction) {
                    FrostedActionButton(
                        text = if (isResolvingStream) "Loading…" else stringResource(R.string.action_play),
                        icon = Icons.Filled.PlayArrow,
                        isPrimary = true,
                        enabled = !isResolvingStream,
                        onClick = onPlay,
                        modifier = Modifier
                            .focusRequester(playFocusRequester)
                            .testTag("tv_hero_play_button"),
                    )
                }

                FrostedActionButton(
                    text = stringResource(R.string.action_more_info),
                    icon = Icons.Filled.Info,
                    isPrimary = !hasPrimaryAction,
                    onClick = onMoreInfo,
                    modifier = (if (!hasPrimaryAction) Modifier.focusRequester(playFocusRequester) else Modifier)
                        .testTag("tv_hero_info_button"),
                )

                FrostedActionButton(
                    text = if (inWatchlist) stringResource(R.string.action_in_watchlist) else stringResource(R.string.action_add_watchlist),
                    icon = if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add,
                    isSelected = inWatchlist,
                    onClick = onToggleWatchlist,
                    modifier = Modifier.testTag("tv_hero_watchlist_button"),
                )

                if (isResolvingStream) {
                    CircularProgressIndicator(
                        color = CinemaAzure,
                        trackColor = ProgressTrack,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // Vibrant Bottom-Right Hero Carousel Indicators
        if (featuredCount > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 40.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(featuredCount) { idx ->
                    val active = idx == selectedIndex
                    Box(
                        modifier = Modifier
                            .height(5.dp)
                            .width(if (active) 28.dp else 12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) CinemaCoral else ProgressTrack)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSelectIndicator(idx) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvContinueWatchingRail(
    entries: List<ContinueWatchingEntry>,
    onResume: (ContinueWatchingEntry) -> Unit,
    onCardFocused: (String) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_rail_continue_watching"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = "Continue Watching",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Text(
                text = "Pick up right where you paused across sessions",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer { firstFocus }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(
                items = entries,
                key = { _, entry -> entry.contentKey },
            ) { index, entry ->
                ContinueWatchingCard(
                    entry = entry,
                    onClick = { onResume(entry) },
                    onFocused = { onCardFocused(entry.contentKey) },
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvContentRailSection(
    rail: ContentRail,
    onOpenDetails: (MediaItem) -> Unit,
    onCardFocused: (String) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_rail_${rail.id}"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = rail.title,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            rail.subtitle?.let { sub ->
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer { firstFocus }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(
                items = rail.items,
                key = { _, item -> "${rail.id}_${item.id}" },
            ) { index, item ->
                val focusMod = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                if (rail.style == RailStyle.SPOTLIGHT_WIDE) {
                    SpotlightWideCard(
                        item = item,
                        onClick = { onOpenDetails(item) },
                        onFocused = { onCardFocused(item.id) },
                        modifier = focusMod,
                    )
                } else {
                    CinematicPosterCard(
                        item = item,
                        onClick = { onOpenDetails(item) },
                        onFocused = { onCardFocused(item.id) },
                        modifier = focusMod,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvHomeExploreGenresRail(
    onOpenGenre: (GenreTile) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_rail_explore_genres"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = "Explore by Genre & Language",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Text(
                text = "Dive directly into regional cinema, documentaries, or classics",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(UtvDiscoveryGenres, key = { it.id }) { tile ->
                val interactionSource = remember { MutableInteractionSource() }
                val isFocused by interactionSource.collectIsFocusedAsState()
                val accent = remember(tile.id) { accentColorForKey(tile.id) }
                val (gradTop, gradBottom) = remember(tile.id) { deepGradientPairForKey(tile.id) }
                val shape = RoundedCornerShape(12.dp)

                Column(
                    modifier = Modifier
                        .width(196.dp)
                        .height(104.dp)
                        .clip(shape)
                        .background(Brush.linearGradient(listOf(gradTop, gradBottom)))
                        .border(
                            width = if (isFocused) 2.5.dp else 1.dp,
                            color = if (isFocused) accent else SubtleDivider,
                            shape = shape,
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(color = accent),
                            role = Role.Button,
                            onClick = { onOpenGenre(tile) },
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    MatteBadge(text = tile.badge, tone = BadgeTone.ACCENT)
                    Text(
                        text = tile.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isFocused) accent else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHomeSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(40.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        CinematicSkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
            shape = RoundedCornerShape(14.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                color = CinemaAzure,
                trackColor = ProgressTrack,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "Loading playable Open Cinema HLS/MP4, Telugu, Hindi & English cinema & documentaries…",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(5) {
                CinematicSkeletonBox(
                    modifier = Modifier
                        .width(156.dp)
                        .height(234.dp),
                )
            }
        }
    }
}
