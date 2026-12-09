package com.example.ui.phone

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AudioLanguage
import com.example.domain.model.MediaItem
import com.example.domain.model.UiPlatformMode
import com.example.player.PlaybackDiagnosticsExporter
import com.example.player.PlaybackDiagnosticsStore
import com.example.ui.components.BadgeTone
import com.example.ui.components.CinematicPosterCard
import com.example.ui.components.FrostedActionButton
import com.example.ui.components.FrostedElevation
import com.example.ui.components.FrostedFilterChip
import com.example.ui.components.FrostedPanel
import com.example.ui.components.MatteBadge
import com.example.ui.state.GenreTile
import com.example.ui.state.QualityTarget
import com.example.ui.state.SearchMediaFilter
import com.example.ui.state.UtvDiscoveryGenres
import com.example.ui.state.UtvUiState
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.IceBlue
import com.example.ui.theme.IceBlueTint
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey
import com.example.ui.theme.deepGradientPairForKey

private val PhoneMovieFilters = listOf(
    "All",
    "Playable in UTV",
    "Open Cinema",
    "Trending",
    "Recently Released",
    "Popular",
    "Upcoming",
    "Telugu",
    "Telugu Dubbed",
    "Hindi",
    "Hindi Dubbed",
    "English",
    "English Dubbed",
    "Documentary",
    "Sci-Fi",
    "Action",
    "Drama",
)
private val PhoneTvFilters = listOf(
    "All",
    "Playable in UTV",
    "Trending Web Series",
    "Popular Web Series",
    "Telugu Web Series",
    "Hindi Web Series",
    "English Web Series",
    "Metadata Guide",
    "Drama",
    "Sci-Fi",
    "Comedy",
)
private val PhoneClassicsFilters = listOf(
    "All Classics",
    "Classic TV Series",
    "Hindi & Mythology",
    "Telugu Classics",
    "Classic Feature Films",
    "Classic Cartoons",
)

@Composable
fun PhoneMoviesScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_movies_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.nav_movies))
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PhoneMovieFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.moviesFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        if (uiState.isLoadingMoviesFilter) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(uiState.displayedMovies, key = { it.id }) { movie ->
                    CinematicPosterCard(
                        item = movie,
                        cardWidth = 128.dp,
                        onClick = { onOpenDetails(movie) },
                    )
                }
            }
        }
    }
}

@Composable
fun PhoneTvShowsScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_tv_shows_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.nav_tv_shows))
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PhoneTvFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.tvFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 116.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(uiState.displayedTvShows, key = { it.id }) { show ->
                CinematicPosterCard(
                    item = show,
                    cardWidth = 128.dp,
                    onClick = { onOpenDetails(show) },
                )
            }
        }
    }
}

@Composable
fun PhoneClassicsScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_classics_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.nav_classics))
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PhoneClassicsFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.classicsFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        val items = uiState.displayedClassics
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                FrostedPanel(
                    elevation = FrostedElevation.Charcoal,
                    contentPadding = PaddingValues(20.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No matching classic archives", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("Select All Classics to browse vintage films, Classic TV, and public-domain reels.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { classic ->
                    CinematicPosterCard(
                        item = classic,
                        cardWidth = 128.dp,
                        onClick = { onOpenDetails(classic) },
                    )
                }
            }
        }
    }
}

@Composable
fun PhoneGenresScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onOpenGenre: (GenreTile) -> Unit,
    onCloseGenre: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = uiState.selectedGenre
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_genres_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (active == null) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.genres_title))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(UtvDiscoveryGenres, key = { it.id }) { tile ->
                    val shape = RoundedCornerShape(12.dp)
                    val tileAccent = accentColorForKey(tile.id)
                    val tileGrad = deepGradientPairForKey(tile.id)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(shape)
                            .background(Brush.linearGradient(colors = listOf(tileGrad.first, tileGrad.second, DeepBlack)))
                            .border(1.dp, tileAccent.copy(alpha = 0.42f), shape)
                            .clickable { onOpenGenre(tile) }
                            .padding(12.dp),
                    ) {
                        MatteBadge(
                            text = tile.badge,
                            tone = BadgeTone.GOLD,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(text = tile.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(
                                text = tile.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = onCloseGenre, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = TextPrimary)
                }
                Text(text = active.label, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }
            if (uiState.isLoadingGenre) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 116.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uiState.genreItems, key = { it.id }) { item ->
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
}

@Composable
fun PhoneSearchScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectFilter: (SearchMediaFilter) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_search_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.nav_search))
        }

        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_placeholder), color = TextMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = IceBlue) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear), tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(uiState.searchQuery) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = IceBlue,
                unfocusedBorderColor = SubtleDivider,
                focusedContainerColor = DarkGraphite,
                unfocusedContainerColor = DarkGraphite,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = IceBlue,
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("phone_search_input"),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SearchMediaFilter.entries, key = { "p_filter_${it.name}" }) { filter ->
                FrostedFilterChip(
                    label = filter.label,
                    selected = uiState.searchMediaFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
            items(uiState.recentSearches, key = { "p_recent_$it" }) { q ->
                FrostedFilterChip(
                    label = q,
                    selected = uiState.searchQuery.equals(q, ignoreCase = true),
                    onClick = { onSubmitSearch(q) },
                )
            }
            if (uiState.recentSearches.isNotEmpty()) {
                item(key = "p_clear_recent") {
                    FrostedFilterChip(
                        label = "Clear",
                        selected = false,
                        leadingIcon = Icons.Filled.DeleteOutline,
                        onClick = onClearHistory,
                    )
                }
            }
        }

        when {
            uiState.isSearching -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
                }
            }

            uiState.searchQuery.trim().length < 2 -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Search playable Telugu, Hindi & English films, Modern Open Cinema, NASA HD & web series.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }

            uiState.filteredSearchResults.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.search_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextSecondary,
                    )
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 116.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uiState.filteredSearchResults, key = { it.id }) { item ->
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
}

@Composable
fun PhoneWatchlistScreen(
    items: List<MediaItem>,
    onOpenDrawer: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onBrowseHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag("phone_watchlist_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.watchlist_title))
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(24.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null, tint = IceBlue, modifier = Modifier.size(32.dp))
                        Text(stringResource(R.string.watchlist_empty_title), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text(stringResource(R.string.watchlist_empty_subtitle), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        FrostedActionButton(text = "Browse Home", isPrimary = true, onClick = onBrowseHome)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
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

@Composable
fun PhoneProfileScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onSelectProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .testTag("phone_profile_screen"),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.profile_title))
        }
        items(uiState.profiles, key = { it.id }) { profile ->
            val selected = profile.id == uiState.activeProfileId
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected) IceBlueTint else DarkGraphite)
                    .border(1.dp, if (selected) SoftBlue else SubtleDivider, shape)
                    .clickable { onSelectProfile(profile.id) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(ElevatedSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(profile.initials, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = IceBlue)
                }
                Column {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("${profile.roleLabel} • ${profile.preferredLanguage.displayName}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(uiState.watchlistItems.size.toString(), style = MaterialTheme.typography.titleLarge, color = IceBlue)
                        Text("Watchlist", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(uiState.continueWatching.size.toString(), style = MaterialTheme.typography.titleLarge, color = IceBlue)
                        Text("In Progress", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(uiState.allItems.size.toString(), style = MaterialTheme.typography.titleLarge, color = IceBlue)
                        Text("Titles", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneSettingsScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
    onSetPlatformMode: (UiPlatformMode) -> Unit,
    onSetPreferredAudio: (AudioLanguage) -> Unit,
    onSetSubtitlesEnabled: (Boolean) -> Unit,
    onSetPreferredQuality: (QualityTarget) -> Unit,
    onClearWatchHistory: () -> Unit,
    onToggleProviderAdapter: (providerId: String, enabled: Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .testTag("phone_settings_screen"),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.settings_title))
        }

        item {
            PhoneSettingsCard(title = stringResource(R.string.settings_platform_mode)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(UiPlatformMode.entries, key = { it.name }) { mode ->
                        FrostedFilterChip(
                            label = mode.label,
                            selected = uiState.platformMode == mode,
                            onClick = { onSetPlatformMode(mode) },
                        )
                    }
                }
            }
        }

        item {
            PhoneSettingsCard(title = stringResource(R.string.settings_preferred_audio)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AudioLanguage.entries, key = { it.name }) { lang ->
                        FrostedFilterChip(
                            label = lang.displayName,
                            selected = uiState.preferredAudio == lang,
                            onClick = { onSetPreferredAudio(lang) },
                        )
                    }
                }
            }
        }

        item {
            PhoneSettingsCard(title = stringResource(R.string.settings_quality)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QualityTarget.entries, key = { it.name }) { q ->
                        FrostedFilterChip(
                            label = q.label,
                            selected = uiState.preferredQuality == q,
                            onClick = { onSetPreferredQuality(q) },
                        )
                    }
                }
            }
        }

        item {
            PhoneSettingsCard(title = stringResource(R.string.settings_subtitles)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrostedFilterChip(label = "On", selected = uiState.subtitlesEnabled, onClick = { onSetSubtitlesEnabled(true) })
                    FrostedFilterChip(label = "Off", selected = !uiState.subtitlesEnabled, onClick = { onSetSubtitlesEnabled(false) })
                }
            }
        }

        item {
            PhoneSettingsCard(title = stringResource(R.string.settings_clear_history)) {
                FrostedActionButton(
                    text = "Clear Watch History",
                    icon = Icons.Filled.DeleteOutline,
                    onClick = onClearWatchHistory,
                )
            }
        }

        item {
            val context = LocalContext.current
            val latestDiag by PlaybackDiagnosticsStore.latestReport.collectAsStateWithLifecycle()
            PhoneSettingsCard(title = "Playback Diagnostics (Redacted)") {
                val report = latestDiag
                if (report == null) {
                    Text(
                        text = "No playback session recorded yet. Start any playable movie or episode to capture real Media3 diagnostics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                } else {
                    Text(
                        text = "${report.contentTitle} • ${report.exoPlayerState}",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "${report.providerName} (${report.selectedFormat}) • HTTP ${report.httpStatusCode ?: "—"} • ${report.surfaceType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Text(
                        text = "URL: ${report.redactedUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Video: ${if (report.videoWidth > 0) "${report.videoWidth}x${report.videoHeight} (${report.aspectRatioLabel})" else "Not rendered"} • First frame: ${report.firstFrameRenderMs?.let { "${it}ms" } ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (!report.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "Error (${report.errorCodeName ?: "UNKNOWN"}): ${report.errorMessage}",
                            style = MaterialTheme.typography.bodySmall,
                            color = com.example.ui.theme.StatusError,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrostedActionButton(
                            text = "Copy Log",
                            icon = Icons.Filled.ContentCopy,
                            onClick = { PlaybackDiagnosticsExporter.copyToClipboard(context, report, isTelevision = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("phone_settings_copy_diag"),
                        )
                        FrostedActionButton(
                            text = "Export",
                            icon = Icons.Filled.Share,
                            onClick = { PlaybackDiagnosticsExporter.shareReport(context, report, isTelevision = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("phone_settings_export_diag"),
                        )
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("phone_settings_providers_panel"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_providers_title), style = MaterialTheme.typography.titleSmall, color = IceBlue)
                    Text(stringResource(R.string.settings_providers_body), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    if (uiState.providerAdapters.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.providerAdapters.forEach { adapterState ->
                                val desc = adapterState.descriptor
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "${desc.providerName} (${desc.supportedFormats.joinToString("/") { it.label }})",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = desc.licenceName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    FrostedFilterChip(
                                        label = if (adapterState.isEnabled) "On" else "Off",
                                        selected = adapterState.isEnabled,
                                        onClick = {
                                            onToggleProviderAdapter(desc.providerId, !adapterState.isEnabled)
                                        },
                                        modifier = Modifier.testTag("phone_provider_toggle_${desc.providerId}"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("phone_settings_tmdb_attribution_panel"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tmdb_attribution_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = IceBlue,
                    )
                    if (uiState.tmdbAuthStatusLabel.isNotBlank()) {
                        Text(
                            text = "Status: ${uiState.tmdbAuthStatusLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.tmdb_attribution_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneSettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    FrostedPanel(
        elevation = FrostedElevation.Charcoal,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            content()
        }
    }
}
