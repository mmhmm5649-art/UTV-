package com.example.ui.phone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimSolid
import com.example.ui.theme.StatusError
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey
import com.example.ui.theme.deepGradientPairForKey

private val PhoneHeroScrim = Brush.verticalGradient(
    0.0f to ScrimMedium,
    0.25f to ScrimClear,
    0.60f to ScrimMedium,
    1.0f to ScrimSolid,
)

@Composable
fun PhoneHomeScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onSelectHeroIndex: (Int) -> Unit,
    onSelectLanguageFilter: (LanguageDiscoveryFilter) -> Unit,
    onOpenGenreFromHome: (GenreTile) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.isLoadingHome && uiState.homeRails.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MidnightBlack)
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer)
            CinematicSkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = CinemaAzure,
                    trackColor = ProgressTrack,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Loading real catalogues…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val heroAccent = remember(uiState.activeHeroItem?.id) {
        accentColorForKey(uiState.activeHeroItem?.id ?: "utv_phone")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(heroAccent.copy(alpha = 0.22f), ScrimClear),
                        center = Offset(size.width * 0.5f, 140f),
                        radius = size.width * 0.85f,
                    ),
                )
            }
            .testTag("phone_home_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Edge-to-edge Featured Hero with UTV Brand Bar & Carousel Pills
        uiState.activeHeroItem?.let { hero ->
            item(key = "phone_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(430.dp)
                        .background(MidnightBlack),
                ) {
                    CinematicArtworkImage(
                        artwork = hero.backdropArtwork,
                        contentDescription = "${hero.title} featured",
                        fallbackSeed = hero.id,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onOpenDetails(hero) },
                    )
                    Box(modifier = Modifier.fillMaxSize().background(PhoneHeroScrim))

                    // Top Brand Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer)
                    }

                    // Bottom Hero Info & Actions
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val heroStatus = hero.resolvedAvailability
                            MatteBadge(
                                text = heroStatus.badgeLabel,
                                tone = availabilityBadgeTone(heroStatus),
                            )
                            MatteBadge(text = hero.providerName.uppercase(), tone = BadgeTone.ACCENT)
                            MatteBadge(
                                text = hero.primaryLanguage.iso639_2.uppercase(),
                                tone = if (hero.primaryLanguage.iso639_2 == "tel") BadgeTone.CRIMSON else BadgeTone.DEFAULT,
                            )
                            if (hero.isDubbed) {
                                MatteBadge(text = "DUB", tone = BadgeTone.DUBBED)
                            }
                        }
                        Text(
                            text = hero.title,
                            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (hero.metadataSummary.isNotEmpty()) {
                            Text(
                                text = hero.metadataSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            val heroStatus = hero.resolvedAvailability
                            if (heroStatus == PlaybackAvailabilityStatus.DIRECT_PLAYABLE) {
                                FrostedActionButton(
                                    text = if (uiState.isResolvingStream) "Loading…" else stringResource(R.string.action_play),
                                    icon = Icons.Filled.PlayArrow,
                                    isPrimary = true,
                                    enabled = !uiState.isResolvingStream,
                                    onClick = { onPlayItem(hero) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("phone_hero_play_button"),
                                )
                            } else {
                                FrostedActionButton(
                                    text = stringResource(R.string.action_more_info),
                                    icon = Icons.Filled.Info,
                                    isPrimary = true,
                                    onClick = { onOpenDetails(hero) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("phone_hero_info_button"),
                                )
                            }
                            val inWatchlist = hero.id in uiState.watchlistIds
                            FrostedActionButton(
                                text = if (inWatchlist) "Saved" else "Watchlist",
                                icon = if (inWatchlist) Icons.Filled.Check else Icons.Filled.Add,
                                isSelected = inWatchlist,
                                onClick = { onToggleWatchlist(hero) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (uiState.featuredItems.size > 1) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                repeat(uiState.featuredItems.size) { idx ->
                                    val active = idx == uiState.selectedHeroIndex
                                    Box(
                                        modifier = Modifier
                                            .height(4.dp)
                                            .width(if (active) 24.dp else 10.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (active) CinemaCoral else ProgressTrack)
                                            .clickable { onSelectHeroIndex(idx) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Multilingual Discovery Filter Chips (Telugu, Telugu Dubbed, Hindi, Hindi Dubbed, English, Tamil, etc.)
        item(key = "phone_home_language_filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("phone_home_language_filter_row"),
            ) {
                items(LanguageDiscoveryFilter.entries, key = { it.name }) { filter ->
                    FrostedFilterChip(
                        label = filter.label,
                        selected = uiState.homeLanguageFilter == filter,
                        onClick = { onSelectLanguageFilter(filter) },
                        modifier = Modifier.testTag("phone_home_lang_chip_${filter.name.lowercase()}"),
                    )
                }
            }
        }

        // Network Warning Banner if partial
        uiState.homeErrorMessage?.let { err ->
            item(key = "phone_home_error") {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "Partial Catalogue Loaded", style = MaterialTheme.typography.titleSmall, color = StatusError)
                        Text(text = err, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FrostedActionButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Filled.Refresh,
                            onClick = onRetryLoad,
                        )
                    }
                }
            }
        }

        if (uiState.homeLanguageFilter != LanguageDiscoveryFilter.ALL) {
            val activeLang = uiState.homeLanguageFilter
            item(key = "phone_filtered_lang_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${activeLang.label} Titles",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    if (uiState.isLoadingHomeLanguageFilter) {
                        CircularProgressIndicator(
                            color = CinemaAzure,
                            trackColor = ProgressTrack,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        MatteBadge(text = "${uiState.homeLanguageFilteredItems.size}", tone = BadgeTone.ACCENT)
                    }
                }
            }

            if (uiState.homeLanguageFilteredItems.isEmpty() && !uiState.isLoadingHomeLanguageFilter) {
                item(key = "phone_filtered_lang_empty") {
                    FrostedPanel(
                        elevation = FrostedElevation.Elevated,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "No verified ${activeLang.label} titles available",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = "UTV never invents dubbed or regional streams. Switch back to All Languages or connect a Jellyfin server.",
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
                val rows = uiState.homeLanguageFilteredItems.chunked(3)
                items(rows, key = { row -> "phone_lang_${activeLang.name}_${row.first().id}" }) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowItems.forEach { item ->
                            CinematicPosterCard(
                                item = item,
                                cardWidth = 112.dp,
                                onClick = { onOpenDetails(item) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat((3 - rowItems.size).coerceAtLeast(0)) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            // Room Continue Watching Rail
            if (uiState.continueWatching.isNotEmpty()) {
                item(key = "phone_continue_watching") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Continue Watching",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(uiState.continueWatching, key = { it.contentKey }) { entry ->
                                ContinueWatchingCard(
                                    entry = entry,
                                    cardWidth = 236.dp,
                                    onClick = { onResumeContinueWatching(entry) },
                                )
                            }
                        }
                    }
                }
            }

            // Your Watchlist Rail directly on Home when non-empty
            if (uiState.watchlistItems.isNotEmpty()) {
                item(key = "phone_home_watchlist") {
                    PhoneRailSection(
                        rail = ContentRail(
                            id = "home_watchlist",
                            title = "Your Watchlist",
                            subtitle = "Saved movies & series ready to resume",
                            items = uiState.watchlistItems,
                        ),
                        onOpenDetails = onOpenDetails,
                    )
                }
            }

            // Real Non-Empty Multi-Provider Rails
            items(uiState.homeRails, key = { it.id }) { rail ->
                PhoneRailSection(
                    rail = rail,
                    onOpenDetails = onOpenDetails,
                )
            }

            // Explore by Genre Colourful Strip
            item(key = "phone_home_explore_genres") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Explore by Genre & Language",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(UtvDiscoveryGenres, key = { it.id }) { tile ->
                            val (gradTop, gradBottom) = remember(tile.id) { deepGradientPairForKey(tile.id) }
                            val shape = RoundedCornerShape(12.dp)
                            Column(
                                modifier = Modifier
                                    .width(146.dp)
                                    .height(82.dp)
                                    .clip(shape)
                                    .background(Brush.linearGradient(listOf(gradTop, gradBottom)))
                                    .border(1.dp, SubtleDivider, shape)
                                    .clickable { onOpenGenreFromHome(tile) }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MatteBadge(text = tile.badge, tone = BadgeTone.ACCENT)
                                Text(
                                    text = tile.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneTopBrandHeader(
    onOpenDrawer: () -> Unit,
    titleOverride: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MidnightBlack)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_utv_icon_clean_1796728772661),
                    contentDescription = stringResource(R.string.brand_wordmark),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = titleOverride ?: stringResource(R.string.brand_wordmark),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
        }

        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier
                .size(48.dp)
                .testTag("phone_open_drawer_button"),
        ) {
            Icon(
                imageVector = Icons.Filled.Menu,
                contentDescription = "Open navigation menu",
                tint = TextPrimary,
            )
        }
    }
}

@Composable
private fun PhoneRailSection(
    rail: ContentRail,
    onOpenDetails: (MediaItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = rail.title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            rail.subtitle?.let { sub ->
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(rail.items, key = { "${rail.id}_${it.id}" }) { item ->
                if (rail.style == RailStyle.SPOTLIGHT_WIDE) {
                    SpotlightWideCard(
                        item = item,
                        cardWidth = 244.dp,
                        onClick = { onOpenDetails(item) },
                    )
                } else {
                    CinematicPosterCard(
                        item = item,
                        cardWidth = 128.dp,
                        onClick = { onOpenDetails(item) },
                    )
                }
            }
        }
    }
}
