package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.jellyfin.JellyfinConnectionState
import com.example.data.jellyfin.JellyfinSession
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.MediaItem
import com.example.ui.components.CinematicPosterCard
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.FrostedActionButton
import com.example.ui.components.FrostedElevation
import com.example.ui.components.FrostedFilterChip
import com.example.ui.components.FrostedPanel
import com.example.ui.components.MatteBadge
import com.example.ui.state.UtvUiState
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusPlayable
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TvJellyfinScreen(
    uiState: UtvUiState,
    onUpdateServerUrl: (String) -> Unit,
    onUpdateUsername: (String) -> Unit,
    onTestServer: () -> Unit,
    onSignIn: (password: String) -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectLibrary: (String?) -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (val conn = uiState.jellyfinConnectionState) {
        is JellyfinConnectionState.Connected -> {
            TvJellyfinConnectedHub(
                session = conn.session,
                uiState = uiState,
                onRefresh = onRefresh,
                onDisconnect = onDisconnect,
                onSelectLibrary = onSelectLibrary,
                onUpdateSearchQuery = onUpdateSearchQuery,
                onSubmitSearch = onSubmitSearch,
                onOpenDetails = onOpenDetails,
                onResumeContinueWatching = onResumeContinueWatching,
                modifier = modifier,
            )
        }

        is JellyfinConnectionState.Disconnected,
        is JellyfinConnectionState.SessionExpired,
        -> {
            val expiredNotice = (conn as? JellyfinConnectionState.SessionExpired)?.message
            TvJellyfinConnectScreen(
                uiState = uiState,
                expiredMessage = expiredNotice,
                onUpdateServerUrl = onUpdateServerUrl,
                onUpdateUsername = onUpdateUsername,
                onTestServer = onTestServer,
                onSignIn = onSignIn,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun TvJellyfinConnectScreen(
    uiState: UtvUiState,
    expiredMessage: String?,
    onUpdateServerUrl: (String) -> Unit,
    onUpdateUsername: (String) -> Unit,
    onTestServer: () -> Unit,
    onSignIn: (password: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .testTag("tv_jellyfin_connect_screen"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MatteBadge(text = "MEDIA SERVER", accented = true)
                    MatteBadge(text = "HTTPS + MEDIA3")
                }
                Text(
                    text = stringResource(R.string.jellyfin_connect_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(R.string.jellyfin_connect_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.widthIn(max = 720.dp),
                )
            }
        }

        if (expiredMessage != null) {
            item {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(18.dp),
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusError)
                        Text(text = expiredMessage, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Elevated,
                contentPadding = PaddingValues(28.dp),
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Server URL + Test Connection
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = uiState.jellyfinServerUrlInput,
                            onValueChange = onUpdateServerUrl,
                            label = { Text(stringResource(R.string.jellyfin_server_url_label), color = TextSecondary) },
                            placeholder = { Text(stringResource(R.string.jellyfin_server_url_placeholder), color = TextMuted) },
                            leadingIcon = { Icon(Icons.Filled.Dns, contentDescription = null, tint = IceBlue) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                            colors = jellyfinTextFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tv_jellyfin_url_input"),
                        )

                        FrostedActionButton(
                            text = if (uiState.isTestingJellyfinServer) "Checking…" else stringResource(R.string.jellyfin_test_server),
                            enabled = !uiState.isTestingJellyfinServer && uiState.jellyfinServerUrlInput.isNotBlank(),
                            onClick = onTestServer,
                            modifier = Modifier.testTag("tv_jellyfin_test_button"),
                        )
                    }

                    // Validated Server Confirmation
                    uiState.jellyfinValidatedServer?.let { info ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusPlayable, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Connected to ${info.serverName}${if (info.version.isNotBlank()) " (Jellyfin ${info.version})" else ""}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusPlayable,
                            )
                        }
                    }

                    // Username + Password
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = uiState.jellyfinUsernameInput,
                            onValueChange = onUpdateUsername,
                            label = { Text(stringResource(R.string.jellyfin_username_label), color = TextSecondary) },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = IceBlue) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            colors = jellyfinTextFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tv_jellyfin_username_input"),
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.jellyfin_password_label), color = TextSecondary) },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = IceBlue) },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                        tint = TextSecondary,
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val pw = password
                                    password = ""
                                    onSignIn(pw)
                                },
                            ),
                            colors = jellyfinTextFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tv_jellyfin_password_input"),
                        )
                    }

                    // Auth Error Feedback
                    uiState.jellyfinAuthError?.let { errorMsg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
                            Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = StatusError)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        FrostedActionButton(
                            text = if (uiState.isAuthenticatingJellyfin) "Signing In…" else stringResource(R.string.jellyfin_sign_in),
                            isPrimary = true,
                            enabled = !uiState.isAuthenticatingJellyfin &&
                                uiState.jellyfinServerUrlInput.isNotBlank() &&
                                uiState.jellyfinUsernameInput.isNotBlank(),
                            onClick = {
                                val pw = password
                                password = ""
                                onSignIn(pw)
                            },
                            modifier = Modifier.testTag("tv_jellyfin_sign_in_button"),
                        )

                        if (uiState.isAuthenticatingJellyfin || uiState.isTestingJellyfinServer) {
                            CircularProgressIndicator(
                                color = IceBlue,
                                trackColor = ProgressTrack,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.jellyfin_https_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvJellyfinConnectedHub(
    session: JellyfinSession,
    uiState: UtvUiState,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectLibrary: (String?) -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .testTag("tv_jellyfin_connected_screen"),
        contentPadding = PaddingValues(top = 28.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Server Header + Refresh + Disconnect
        item(key = "tv_jf_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MatteBadge(text = "JELLYFIN CONNECTED", accented = true)
                        MatteBadge(text = session.username)
                        if (session.serverVersion.isNotBlank()) {
                            MatteBadge(text = "v${session.serverVersion}")
                        }
                    }
                    Text(
                        text = session.serverName,
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    FrostedActionButton(
                        text = stringResource(R.string.jellyfin_refresh),
                        icon = Icons.Filled.Refresh,
                        enabled = !uiState.isLoadingJellyfinLibrary,
                        onClick = onRefresh,
                        modifier = Modifier.testTag("tv_jellyfin_refresh_button"),
                    )
                    FrostedActionButton(
                        text = stringResource(R.string.jellyfin_disconnect),
                        icon = Icons.Filled.LinkOff,
                        onClick = onDisconnect,
                        modifier = Modifier.testTag("tv_jellyfin_disconnect_button"),
                    )
                }
            }
        }

        // Jellyfin Search Bar
        item(key = "tv_jf_search") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = uiState.jellyfinSearchQuery,
                    onValueChange = onUpdateSearchQuery,
                    placeholder = { Text(stringResource(R.string.jellyfin_search_placeholder), color = TextMuted) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = IceBlue) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(uiState.jellyfinSearchQuery) }),
                    colors = jellyfinTextFieldColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tv_jellyfin_search_input"),
                )
                FrostedActionButton(
                    text = "Search",
                    icon = Icons.Filled.Search,
                    isPrimary = true,
                    onClick = { onSubmitSearch(uiState.jellyfinSearchQuery) },
                )
                if (uiState.jellyfinSearchQuery.isNotEmpty()) {
                    FrostedActionButton(
                        text = stringResource(R.string.action_clear),
                        icon = Icons.Filled.Clear,
                        onClick = { onUpdateSearchQuery("") },
                    )
                }
            }
        }

        // Library Views Filter Chips
        if (uiState.jellyfinLibraries.isNotEmpty()) {
            item(key = "tv_jf_libraries") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    item(key = "jf_lib_all") {
                        FrostedFilterChip(
                            label = "All Libraries",
                            selected = uiState.jellyfinSelectedLibraryId == null,
                            onClick = { onSelectLibrary(null) },
                        )
                    }
                    items(uiState.jellyfinLibraries, key = { it.id }) { lib ->
                        FrostedFilterChip(
                            label = lib.name,
                            selected = uiState.jellyfinSelectedLibraryId == lib.id,
                            onClick = { onSelectLibrary(lib.id) },
                        )
                    }
                }
            }
        }

        // Error Banner + Retry
        uiState.jellyfinLibraryError?.let { err ->
            item(key = "tv_jf_error") {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(20.dp),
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
                            Text("Connection Issue", style = MaterialTheme.typography.titleMedium, color = StatusError)
                            Text(err, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        FrostedActionButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Filled.Refresh,
                            onClick = onRefresh,
                        )
                    }
                }
            }
        }

        // Active Search Results Mode
        if (uiState.jellyfinSearchQuery.trim().length >= 2) {
            item(key = "tv_jf_search_results") {
                Column(
                    modifier = Modifier.padding(horizontal = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "Jellyfin Search Results",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    when {
                        uiState.isSearchingJellyfin -> {
                            CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
                        }

                        uiState.jellyfinSearchResults.isEmpty() -> {
                            Text(
                                text = "No movies or TV shows matched \"${uiState.jellyfinSearchQuery}\" on ${session.serverName}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }

                        else -> {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.focusGroup(),
                            ) {
                                items(uiState.jellyfinSearchResults, key = { it.id }) { item ->
                                    CinematicPosterCard(item = item, onClick = { onOpenDetails(item) })
                                }
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // Loading Indicator
        if (uiState.isLoadingJellyfinLibrary &&
            uiState.jellyfinMovies.isEmpty() &&
            uiState.jellyfinTvShows.isEmpty() &&
            uiState.jellyfinContinueWatching.isEmpty()
        ) {
            item(key = "tv_jf_loading") {
                Row(
                    modifier = Modifier.padding(horizontal = 40.dp, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack, modifier = Modifier.size(26.dp))
                    Text(
                        text = "Loading libraries from ${session.serverName}…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
            return@LazyColumn
        }

        // Empty Connected Server State
        val allEmpty = uiState.jellyfinContinueWatching.isEmpty() &&
            uiState.jellyfinRecentlyAdded.isEmpty() &&
            uiState.jellyfinMovies.isEmpty() &&
            uiState.jellyfinTvShows.isEmpty()

        if (allEmpty && !uiState.isLoadingJellyfinLibrary) {
            item(key = "tv_jf_empty") {
                FrostedPanel(
                    elevation = FrostedElevation.Charcoal,
                    contentPadding = PaddingValues(28.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "No Movies or TV Shows Found",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Your Jellyfin account is connected to ${session.serverName}, but this library returned no playable movies or series.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // Jellyfin Continue Watching
        if (uiState.jellyfinContinueWatching.isNotEmpty()) {
            item(key = "tv_jf_continue") {
                val firstFocus = remember { FocusRequester() }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Jellyfin Continue Watching",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 40.dp),
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRestorer { firstFocus }
                            .focusGroup(),
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        itemsIndexed(uiState.jellyfinContinueWatching, key = { _, e -> e.contentKey }) { idx, entry ->
                            ContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeContinueWatching(entry) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            )
                        }
                    }
                }
            }
        }

        // Jellyfin Recently Added
        if (uiState.jellyfinRecentlyAdded.isNotEmpty()) {
            item(key = "tv_jf_recent") {
                TvJellyfinMediaRail(
                    title = "Jellyfin Recently Added",
                    items = uiState.jellyfinRecentlyAdded,
                    onOpenDetails = onOpenDetails,
                )
            }
        }

        // Jellyfin Movies
        if (uiState.jellyfinMovies.isNotEmpty()) {
            item(key = "tv_jf_movies") {
                TvJellyfinMediaRail(
                    title = "Jellyfin Movies",
                    items = uiState.jellyfinMovies,
                    onOpenDetails = onOpenDetails,
                )
            }
        }

        // Jellyfin TV Shows
        if (uiState.jellyfinTvShows.isNotEmpty()) {
            item(key = "tv_jf_shows") {
                TvJellyfinMediaRail(
                    title = "Jellyfin TV Shows",
                    items = uiState.jellyfinTvShows,
                    onOpenDetails = onOpenDetails,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvJellyfinMediaRail(
    title: String,
    items: List<MediaItem>,
    onOpenDetails: (MediaItem) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer { firstFocus }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(items, key = { _, item -> "${title}_${item.id}" }) { idx, item ->
                CinematicPosterCard(
                    item = item,
                    onClick = { onOpenDetails(item) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
internal fun jellyfinTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = IceBlue,
    unfocusedBorderColor = SubtleDivider,
    focusedContainerColor = DarkGraphite,
    unfocusedContainerColor = DarkGraphite,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = IceBlue,
)
