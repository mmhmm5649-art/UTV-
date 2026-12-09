package com.example.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusPlayable
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.tv.jellyfinTextFieldColors

@Composable
fun PhoneJellyfinScreen(
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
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
            PhoneJellyfinConnectedHub(
                session = conn.session,
                uiState = uiState,
                onOpenDrawer = onOpenDrawer,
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
            PhoneJellyfinConnectScreen(
                uiState = uiState,
                expiredMessage = expiredNotice,
                onOpenDrawer = onOpenDrawer,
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
private fun PhoneJellyfinConnectScreen(
    uiState: UtvUiState,
    expiredMessage: String?,
    onOpenDrawer: () -> Unit,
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
            .statusBarsPadding()
            .testTag("phone_jellyfin_connect_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = stringResource(R.string.nav_jellyfin))
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MatteBadge(text = "MEDIA SERVER", accented = true)
                    MatteBadge(text = "HTTPS")
                }
                Text(
                    text = stringResource(R.string.jellyfin_connect_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(R.string.jellyfin_connect_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        if (expiredMessage != null) {
            item {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusError)
                        Text(expiredMessage, style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                }
            }
        }

        item {
            FrostedPanel(
                elevation = FrostedElevation.Elevated,
                contentPadding = PaddingValues(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                            .fillMaxWidth()
                            .testTag("phone_jellyfin_url_input"),
                    )

                    FrostedActionButton(
                        text = if (uiState.isTestingJellyfinServer) "Checking Server…" else stringResource(R.string.jellyfin_test_server),
                        enabled = !uiState.isTestingJellyfinServer && uiState.jellyfinServerUrlInput.isNotBlank(),
                        onClick = onTestServer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phone_jellyfin_test_button"),
                    )

                    uiState.jellyfinValidatedServer?.let { info ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusPlayable, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Reachable: ${info.serverName}${if (info.version.isNotBlank()) " (v${info.version})" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusPlayable,
                            )
                        }
                    }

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
                            .fillMaxWidth()
                            .testTag("phone_jellyfin_username_input"),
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
                            .fillMaxWidth()
                            .testTag("phone_jellyfin_password_input"),
                    )

                    uiState.jellyfinAuthError?.let { err ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
                            Text(text = err, style = MaterialTheme.typography.bodySmall, color = StatusError)
                        }
                    }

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
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phone_jellyfin_sign_in_button"),
                    )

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

@Composable
private fun PhoneJellyfinConnectedHub(
    session: JellyfinSession,
    uiState: UtvUiState,
    onOpenDrawer: () -> Unit,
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
            .statusBarsPadding()
            .testTag("phone_jellyfin_connected_screen"),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                PhoneTopBrandHeader(onOpenDrawer = onOpenDrawer, titleOverride = session.serverName)
            }
        }

        // Connected Status + Refresh / Disconnect
        item {
            FrostedPanel(
                elevation = FrostedElevation.Charcoal,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MatteBadge(text = "CONNECTED", accented = true)
                        MatteBadge(text = session.username)
                        if (session.serverVersion.isNotBlank()) MatteBadge(text = "v${session.serverVersion}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FrostedActionButton(
                            text = stringResource(R.string.jellyfin_refresh),
                            icon = Icons.Filled.Refresh,
                            enabled = !uiState.isLoadingJellyfinLibrary,
                            onClick = onRefresh,
                            modifier = Modifier.weight(1f),
                        )
                        FrostedActionButton(
                            text = stringResource(R.string.jellyfin_disconnect),
                            icon = Icons.Filled.LinkOff,
                            onClick = onDisconnect,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Jellyfin Search Field
        item {
            OutlinedTextField(
                value = uiState.jellyfinSearchQuery,
                onValueChange = onUpdateSearchQuery,
                placeholder = { Text(stringResource(R.string.jellyfin_search_placeholder), color = TextMuted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = IceBlue) },
                trailingIcon = {
                    if (uiState.jellyfinSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onUpdateSearchQuery("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear), tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(uiState.jellyfinSearchQuery) }),
                colors = jellyfinTextFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("phone_jellyfin_search_input"),
            )
        }

        // Library Filter Chips
        if (uiState.jellyfinLibraries.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "p_jf_all") {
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

        uiState.jellyfinLibraryError?.let { err ->
            item {
                FrostedPanel(
                    elevation = FrostedElevation.Elevated,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = StatusError)
                        FrostedActionButton(text = stringResource(R.string.action_retry), icon = Icons.Filled.Refresh, onClick = onRefresh)
                    }
                }
            }
        }

        if (uiState.jellyfinSearchQuery.trim().length >= 2) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Jellyfin Search Results",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    when {
                        uiState.isSearchingJellyfin -> {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack)
                            }
                        }

                        uiState.jellyfinSearchResults.isEmpty() -> {
                            Text(
                                text = "No matching titles on ${session.serverName}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }

                        else -> {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(uiState.jellyfinSearchResults, key = { it.id }) { item ->
                                    CinematicPosterCard(item = item, cardWidth = 128.dp, onClick = { onOpenDetails(item) })
                                }
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        if (uiState.isLoadingJellyfinLibrary && uiState.jellyfinMovies.isEmpty() && uiState.jellyfinTvShows.isEmpty()) {
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = IceBlue, trackColor = ProgressTrack, modifier = Modifier.size(22.dp))
                    Text("Loading ${session.serverName}…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
            return@LazyColumn
        }

        val allEmpty = uiState.jellyfinContinueWatching.isEmpty() &&
            uiState.jellyfinRecentlyAdded.isEmpty() &&
            uiState.jellyfinMovies.isEmpty() &&
            uiState.jellyfinTvShows.isEmpty()

        if (allEmpty) {
            item {
                FrostedPanel(
                    elevation = FrostedElevation.Charcoal,
                    contentPadding = PaddingValues(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Text(
                        text = "Connected to ${session.serverName}, but no movies or TV shows were returned for this library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
            return@LazyColumn
        }

        if (uiState.jellyfinContinueWatching.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Jellyfin Continue Watching",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(uiState.jellyfinContinueWatching, key = { it.contentKey }) { entry ->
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

        if (uiState.jellyfinRecentlyAdded.isNotEmpty()) {
            item {
                PhoneJellyfinRail("Jellyfin Recently Added", uiState.jellyfinRecentlyAdded, onOpenDetails)
            }
        }

        if (uiState.jellyfinMovies.isNotEmpty()) {
            item {
                PhoneJellyfinRail("Jellyfin Movies", uiState.jellyfinMovies, onOpenDetails)
            }
        }

        if (uiState.jellyfinTvShows.isNotEmpty()) {
            item {
                PhoneJellyfinRail("Jellyfin TV Shows", uiState.jellyfinTvShows, onOpenDetails)
            }
        }
    }
}

@Composable
private fun PhoneJellyfinRail(
    title: String,
    items: List<MediaItem>,
    onOpenDetails: (MediaItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { "${title}_${it.id}" }) { item ->
                CinematicPosterCard(
                    item = item,
                    cardWidth = 128.dp,
                    onClick = { onOpenDetails(item) },
                )
            }
        }
    }
}
