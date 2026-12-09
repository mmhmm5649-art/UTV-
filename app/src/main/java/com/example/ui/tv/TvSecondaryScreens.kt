package com.example.ui.tv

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.example.ui.theme.SelectedSurface
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey
import com.example.ui.theme.deepGradientPairForKey

private val MovieFilters = listOf(
    "All",
    "Playable in UTV",
    "Open Cinema",
    "Telugu",
    "Hindi",
    "English",
    "Documentary",
    "Sci-Fi",
    "Action",
    "Drama",
)
private val TvShowFilters = listOf("All", "Playable in UTV", "Metadata Guide", "Drama", "Sci-Fi", "Comedy")
private val ClassicsFilters = listOf(
    "All Classics",
    "Classic TV Series",
    "Hindi & Mythology",
    "Telugu Classics",
    "Classic Feature Films",
    "Classic Cartoons",
)

@Composable
fun TvMoviesScreen(
    uiState: UtvUiState,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_movies_screen"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = stringResource(R.string.nav_movies),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Text(
                text = "Directly playable Telugu, Hindi & English features, Modern Open Cinema HLS/MP4 & open archives",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.focusGroup(),
        ) {
            items(MovieFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.moviesFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    modifier = Modifier.testTag("tv_movies_filter_${filter.lowercase().replace(' ', '_')}"),
                )
            }
        }

        if (uiState.isLoadingMoviesFilter) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
            }
        } else {
            val items = uiState.displayedMovies
            if (items.isEmpty()) {
                TvEmptyStateCard(
                    title = "No movies in this category right now",
                    subtitle = "Try another genre or language filter to load archival releases.",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { movie ->
                        CinematicPosterCard(
                            item = movie,
                            onClick = { onOpenDetails(movie) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvShowsScreen(
    uiState: UtvUiState,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_shows_screen"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = stringResource(R.string.nav_tv_shows),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Text(
                text = "Directly playable web series & Classic TV seasons streaming inside UTV's native Media3 player",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.focusGroup(),
        ) {
            items(TvShowFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.tvFilter == filter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        val shows = uiState.displayedTvShows
        if (shows.isEmpty()) {
            TvEmptyStateCard(
                title = "No matching TV series",
                subtitle = "Select All or Playable in UTV to browse connected series or explore Classic TV in Classics.",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(shows, key = { it.id }) { show ->
                    CinematicPosterCard(
                        item = show,
                        onClick = { onOpenDetails(show) },
                    )
                }
            }
        }
    }
}

@Composable
fun TvClassicsScreen(
    uiState: UtvUiState,
    onSelectFilter: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_classics_screen"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = stringResource(R.string.nav_classics),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Text(
                text = "Vintage Internet Archive cinema, Mahabharat & Classic TV serials, and public-domain animated shorts",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.focusGroup(),
        ) {
            items(ClassicsFilters, key = { it }) { filter ->
                FrostedFilterChip(
                    label = filter,
                    selected = uiState.classicsFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    modifier = Modifier.testTag("tv_classics_filter_${filter.lowercase().replace(' ', '_')}"),
                )
            }
        }

        val items = uiState.displayedClassics
        if (items.isEmpty()) {
            TvEmptyStateCard(
                title = "No matching classic archives",
                subtitle = "Select All Classics to browse vintage feature films, Classic TV serials, and cartoons.",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { classic ->
                    CinematicPosterCard(
                        item = classic,
                        onClick = { onOpenDetails(classic) },
                    )
                }
            }
        }
    }
}

@Composable
fun TvGenresScreen(
    uiState: UtvUiState,
    onOpenGenre: (GenreTile) -> Unit,
    onCloseGenre: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeGenre = uiState.selectedGenre

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_genres_screen"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (activeGenre != null) {
                FrostedActionButton(
                    text = stringResource(R.string.action_back),
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onCloseGenre,
                )
            }
            Column {
                Text(
                    text = activeGenre?.label ?: stringResource(R.string.genres_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                Text(
                    text = activeGenre?.subtitle ?: stringResource(R.string.genres_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        if (activeGenre == null) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 240.dp),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(UtvDiscoveryGenres, key = { it.id }) { tile ->
                    TvGenreTileCard(
                        tile = tile,
                        onClick = { onOpenGenre(tile) },
                    )
                }
            }
        } else if (uiState.isLoadingGenre) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
            }
        } else if (uiState.genreItems.isEmpty()) {
            TvEmptyStateCard(
                title = "No titles returned for ${activeGenre.label}",
                subtitle = "Check network connectivity or pick another open-archive category.",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(uiState.genreItems, key = { it.id }) { item ->
                    CinematicPosterCard(
                        item = item,
                        onClick = { onOpenDetails(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvGenreTileCard(
    tile: GenreTile,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val tileAccent = remember(tile.id) { accentColorForKey(tile.id) }
    val tileGrad = remember(tile.id) { deepGradientPairForKey(tile.id) }
    val tileBrush = remember(tile.id) {
        Brush.linearGradient(colors = listOf(tileGrad.first, tileGrad.second, DeepBlack))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(tileBrush)
            .border(
                border = if (isFocused) BorderStroke(2.dp, tileAccent) else BorderStroke(1.dp, tileAccent.copy(alpha = 0.35f)),
                shape = shape,
            )
            .testTag("tv_genre_tile_${tile.id}")
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = tileAccent),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(18.dp),
    ) {
        MatteBadge(
            text = tile.badge,
            tone = if (isFocused) BadgeTone.ACCENT else BadgeTone.GOLD,
            modifier = Modifier.align(Alignment.TopEnd),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = tile.label,
                style = MaterialTheme.typography.titleLarge,
                color = if (isFocused) tileAccent else TextPrimary,
            )
            Text(
                text = tile.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TvSearchScreen(
    uiState: UtvUiState,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectFilter: (SearchMediaFilter) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val quickQueries = listOf("Telugu", "Hindi", "Tears of Steel", "Blender", "NASA", "Classic TV", "Drama")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_search_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.nav_search),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            color = TextMuted,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = IceBlue)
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
                        .weight(1f)
                        .testTag("tv_search_input"),
                )

                FrostedActionButton(
                    text = "Search",
                    icon = Icons.Filled.Search,
                    isPrimary = true,
                    onClick = { onSubmitSearch(uiState.searchQuery) },
                )

                if (uiState.searchQuery.isNotEmpty()) {
                    FrostedActionButton(
                        text = stringResource(R.string.action_clear),
                        icon = Icons.Filled.Clear,
                        onClick = { onQueryChange("") },
                    )
                }
            }

            // Recent Searches (Room-persisted) + Quick Discovery Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.focusGroup(),
            ) {
                items(SearchMediaFilter.entries, key = { "filter_${it.name}" }) { filter ->
                    FrostedFilterChip(
                        label = filter.label,
                        selected = uiState.searchMediaFilter == filter,
                        onClick = { onSelectFilter(filter) },
                    )
                }
                if (uiState.recentSearches.isNotEmpty()) {
                    items(uiState.recentSearches, key = { "recent_$it" }) { past ->
                        FrostedFilterChip(
                            label = "Recent: $past",
                            selected = uiState.searchQuery.equals(past, ignoreCase = true),
                            onClick = { onSubmitSearch(past) },
                        )
                    }
                    item(key = "clear_recent") {
                        FrostedFilterChip(
                            label = "Clear History",
                            selected = false,
                            leadingIcon = Icons.Filled.DeleteOutline,
                            onClick = onClearHistory,
                        )
                    }
                } else {
                    items(quickQueries, key = { "quick_$it" }) { suggestion ->
                        FrostedFilterChip(
                            label = suggestion,
                            selected = uiState.searchQuery.equals(suggestion, ignoreCase = true),
                            onClick = { onSubmitSearch(suggestion) },
                        )
                    }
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
                TvEmptyStateCard(
                    title = "Search Playable In-App Streaming",
                    subtitle = "Search playable Telugu, Hindi & English cinema, Modern Open Cinema, NASA HD films & web series.",
                )
            }

            uiState.filteredSearchResults.isEmpty() -> {
                TvEmptyStateCard(
                    title = stringResource(R.string.search_empty_title),
                    subtitle = stringResource(R.string.search_empty_subtitle),
                )
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(uiState.filteredSearchResults, key = { it.id }) { item ->
                        CinematicPosterCard(
                            item = item,
                            onClick = { onOpenDetails(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvWatchlistScreen(
    items: List<MediaItem>,
    onOpenDetails: (MediaItem) -> Unit,
    onBrowseHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(top = 28.dp)
            .testTag("tv_watchlist_screen"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(
                text = stringResource(R.string.watchlist_title),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Text(
                text = "${items.size} saved title${if (items.size == 1) "" else "s"} persisted on device",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp),
                contentAlignment = Alignment.Center,
            ) {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(32.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = null,
                            tint = IceBlue,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = stringResource(R.string.watchlist_empty_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = stringResource(R.string.watchlist_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FrostedActionButton(
                            text = "Explore Home",
                            isPrimary = true,
                            onClick = onBrowseHome,
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
                    CinematicPosterCard(
                        item = item,
                        onClick = { onOpenDetails(item) },
                    )
                }
            }
        }
    }
}

@Composable
fun TvProfileScreen(
    uiState: UtvUiState,
    onSelectProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .testTag("tv_profile_screen"),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "Switch viewer preferences and review your local streaming library",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.focusGroup(),
            ) {
                uiState.profiles.forEach { profile ->
                    val selected = profile.id == uiState.activeProfileId
                    val interactionSource = remember { MutableInteractionSource() }
                    val isFocused by interactionSource.collectIsFocusedAsState()
                    val shape = RoundedCornerShape(14.dp)

                    Column(
                        modifier = Modifier
                            .width(210.dp)
                            .clip(shape)
                            .background(if (isFocused) SelectedSurface else if (selected) IceBlueTint else DarkGraphite)
                            .border(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) IceBlue else if (selected) SoftBlue else SubtleDivider,
                                shape = shape,
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(color = IceBlue),
                                onClick = { onSelectProfile(profile.id) },
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(ElevatedSurface)
                                .border(1.5.dp, if (selected || isFocused) IceBlue else SubtleDivider, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = profile.initials,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = IceBlue,
                            )
                        }
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "${profile.roleLabel} • ${profile.preferredLanguage.displayName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ProfileStatBlock("Watchlist", uiState.watchlistItems.size.toString())
                    ProfileStatBlock("Continue Watching", uiState.continueWatching.size.toString())
                    ProfileStatBlock("Recent Searches", uiState.recentSearches.size.toString())
                    ProfileStatBlock("Loaded Titles", uiState.allItems.size.toString())
                }
            }
        }
    }
}

@Composable
private fun ProfileStatBlock(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.headlineMedium, color = IceBlue)
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
fun TvSettingsScreen(
    uiState: UtvUiState,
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
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .testTag("tv_settings_screen"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "Configure adaptive interface mode, playback defaults, and storage",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        item {
            SettingsOptionGroup(title = stringResource(R.string.settings_platform_mode)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusGroup()) {
                    UiPlatformMode.entries.forEach { mode ->
                        FrostedFilterChip(
                            label = mode.label,
                            selected = uiState.platformMode == mode,
                            onClick = { onSetPlatformMode(mode) },
                            modifier = Modifier.testTag("tv_setting_platform_${mode.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        item {
            SettingsOptionGroup(title = stringResource(R.string.settings_preferred_audio)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusGroup()) {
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
            SettingsOptionGroup(title = stringResource(R.string.settings_quality)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusGroup()) {
                    QualityTarget.entries.forEach { quality ->
                        FrostedFilterChip(
                            label = quality.label,
                            selected = uiState.preferredQuality == quality,
                            onClick = { onSetPreferredQuality(quality) },
                        )
                    }
                }
            }
        }

        item {
            SettingsOptionGroup(title = stringResource(R.string.settings_subtitles)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusGroup()) {
                    FrostedFilterChip(
                        label = "Subtitles On",
                        selected = uiState.subtitlesEnabled,
                        onClick = { onSetSubtitlesEnabled(true) },
                    )
                    FrostedFilterChip(
                        label = "Subtitles Off",
                        selected = !uiState.subtitlesEnabled,
                        onClick = { onSetSubtitlesEnabled(false) },
                    )
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_clear_history),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Removes all Continue Watching resume positions stored in Room.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    FrostedActionButton(
                        text = "Clear History",
                        icon = Icons.Filled.DeleteOutline,
                        onClick = onClearWatchHistory,
                        modifier = Modifier.testTag("tv_clear_history_button"),
                    )
                }
            }
        }

        item {
            val context = LocalContext.current
            val latestDiag by PlaybackDiagnosticsStore.latestReport.collectAsStateWithLifecycle()
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_settings_diagnostics_panel"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BugReport,
                            contentDescription = null,
                            tint = IceBlue,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Playback Diagnostics (Redacted)",
                            style = MaterialTheme.typography.titleMedium,
                            color = IceBlue,
                        )
                    }
                    val report = latestDiag
                    if (report == null) {
                        Text(
                            text = "No playback session recorded yet. Start any movie or episode to capture real Media3 diagnostics (URL, HTTP status, decoder, resolution, buffering, and error codes).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    } else {
                        Text(
                            text = "${report.contentTitle}  •  ${report.providerName}  •  ${report.exoPlayerState}",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Source: ${report.selectedSourceLabel} [${report.selectedFormat}]  •  HTTP: ${report.httpStatusCode ?: "—"}  •  Surface: ${report.surfaceType}",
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
                            text = "Video: ${if (report.videoWidth > 0) "${report.videoWidth}x${report.videoHeight} (${report.aspectRatioLabel})" else "Not rendered"}  •  Decoder: ${report.videoDecoderName ?: "—"}  •  First frame: ${report.firstFrameRenderMs?.let { "${it}ms" } ?: "—"}",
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.focusGroup(),
                        ) {
                            FrostedActionButton(
                                text = "Copy Log",
                                icon = Icons.Filled.ContentCopy,
                                onClick = { PlaybackDiagnosticsExporter.copyToClipboard(context, report, isTelevision = true) },
                                modifier = Modifier.testTag("tv_settings_copy_diag"),
                            )
                            FrostedActionButton(
                                text = "Export Log",
                                icon = Icons.Filled.Share,
                                onClick = { PlaybackDiagnosticsExporter.shareReport(context, report, isTelevision = true) },
                                modifier = Modifier.testTag("tv_settings_export_diag"),
                            )
                        }
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_settings_providers_panel"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_providers_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = IceBlue,
                    )
                    Text(
                        text = stringResource(R.string.settings_providers_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (uiState.providerAdapters.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.focusGroup(),
                        ) {
                            uiState.providerAdapters.forEach { adapterState ->
                                val desc = adapterState.descriptor
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "${desc.providerName}  •  ${desc.supportedFormats.joinToString("/") { it.label }}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = "${desc.licenceName} — ${desc.apiTermsSummary}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    FrostedFilterChip(
                                        label = if (adapterState.isEnabled) "Enabled" else "Disabled",
                                        selected = adapterState.isEnabled,
                                        onClick = {
                                            onToggleProviderAdapter(desc.providerId, !adapterState.isEnabled)
                                        },
                                        modifier = Modifier.testTag("tv_provider_toggle_${desc.providerId}"),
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
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_settings_tmdb_attribution_panel"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.tmdb_attribution_title),
                        style = MaterialTheme.typography.titleMedium,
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
private fun SettingsOptionGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    FrostedPanel(
        elevation = FrostedElevation.Charcoal,
        contentPadding = PaddingValues(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            content()
        }
    }
}

@Composable
private fun TvEmptyStateCard(
    title: String,
    subtitle: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        FrostedPanel(
            elevation = FrostedElevation.Charcoal,
            contentPadding = PaddingValues(28.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}
