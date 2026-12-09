package com.example.ui.extension

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.extension.ExtensionCodeValidationResult
import com.example.data.extension.ExtensionCompatibilityStatus
import com.example.data.extension.ExtensionHealthStatus
import com.example.data.extension.ExtensionInstallationStatus
import com.example.data.extension.ExtensionRecord
import com.example.data.extension.UtvExtensionCodeSandbox
import com.example.data.extension.UtvExtensionSpecification
import com.example.ui.state.UtvUiState
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.IceBlue
import com.example.ui.theme.IceBlueTint
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SelectedSurface
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusPlayable
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val ExtensionTabs = listOf(
    "Installed",
    "Available",
    "Add GitHub Repo",
    "Paste Extension Code",
    "Updates",
    "Manifest Spec",
)

/**
 * UTV Extension Manager Screen for Android Phone (Portrait & Landscape) and Android TV (10-foot D-pad).
 * Strictly uses Midnight Black backgrounds, Graphite surfaces, and Ice Blue accents (zero purple/gold).
 */
@Composable
fun UtvExtensionManagerScreen(
    uiState: UtvUiState,
    isTvLayout: Boolean,
    onOpenDrawer: (() -> Unit)? = null,
    onSelectTab: (String) -> Unit,
    onUpdateGitHubUrl: (String) -> Unit,
    onInspectGitHubRepo: () -> Unit,
    onInstallExtension: (ExtensionRecord) -> Unit,
    onUninstallExtension: (String) -> Unit,
    onToggleExtensionEnabled: (String, Boolean) -> Unit,
    onOpenExtensionDetails: (ExtensionRecord) -> Unit,
    onCloseExtensionDetails: () -> Unit,
    onSaveExtensionSettings: (
        extensionId: String,
        preferredLanguageCode: String,
        allowCrossProviderTmdbMatch: Boolean,
        customEndpointOverride: String?,
    ) -> Unit,
    onRunHealthCheck: (String?) -> Unit,
    onCheckUpdates: () -> Unit,
    onApplyUpdate: (String) -> Unit,
    onUpdatePastedName: (String) -> Unit = {},
    onUpdatePastedVersion: (String) -> Unit = {},
    onUpdatePastedCode: (String) -> Unit = {},
    onLoadSampleCodeTemplate: () -> Unit = {},
    onClearPastedCode: () -> Unit = {},
    onValidatePastedCode: () -> Unit = {},
    onInstallValidatedPastedCode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val selectedDetails = uiState.selectedExtensionForDetails
    if (selectedDetails != null) {
        BackHandler { onCloseExtensionDetails() }
        ExtensionDetailsAndSettingsView(
            record = selectedDetails,
            isRunningHealthCheck = uiState.isRunningExtensionHealthCheck,
            onBack = onCloseExtensionDetails,
            onToggleEnabled = { enabled -> onToggleExtensionEnabled(selectedDetails.id, enabled) },
            onInstall = { onInstallExtension(selectedDetails) },
            onUninstall = { onUninstallExtension(selectedDetails.id) },
            onRunHealthCheck = { onRunHealthCheck(selectedDetails.id) },
            onSaveSettings = { lang, allowTmdb, endpoint ->
                onSaveExtensionSettings(selectedDetails.id, lang, allowTmdb, endpoint)
            },
            modifier = modifier
                .fillMaxSize()
                .background(MidnightBlack)
                .testTag("extension_details_screen"),
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBlack)
            .statusBarsPadding()
            .testTag(if (isTvLayout) "tv_extension_manager_screen" else "phone_extension_manager_screen"),
        contentPadding = PaddingValues(
            horizontal = if (isTvLayout) 28.dp else 16.dp,
            vertical = 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Header Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (onOpenDrawer != null) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkGraphite)
                                .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp))
                                .testTag("extensions_drawer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "Open Navigation Drawer",
                                tint = TextPrimary,
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.extensions_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                        )
                        Text(
                            text = stringResource(R.string.extensions_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSelectTab("Paste Extension Code") },
                        border = BorderStroke(1.dp, IceBlue),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IceBlue),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("open_paste_extension_code_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = "Paste Extension Code",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste Extension Code")
                    }
                    OutlinedButton(
                        onClick = { onRunHealthCheck(null) },
                        enabled = !uiState.isRunningExtensionHealthCheck,
                        border = BorderStroke(1.dp, IceBlue),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IceBlue),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("extensions_health_check_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Health Check",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (uiState.isRunningExtensionHealthCheck) "Checking…" else "Health Check")
                    }
                }
            }
        }

        // 2. Security Policy Banner (GitHub-Only Declarative Architecture)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MidnightNavy)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = "Extension Security Policy",
                    tint = IceBlue,
                    modifier = Modifier.size(24.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PUBLIC GITHUB REPOSITORIES ONLY • ZERO REMOTE CODE EXECUTION",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = IceBlue,
                    )
                    Text(
                        text = stringResource(R.string.extensions_security_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        // 3. Section Tabs (Installed, Available, Add GitHub Repo, Updates, Manifest Spec)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExtensionTabs.forEach { tab ->
                    val isSelected = uiState.extensionManagerTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    val isFocused by interactionSource.collectIsFocusedAsState()
                    val badgeCount = when (tab) {
                        "Installed" -> uiState.installedExtensionsCount
                        "Available" -> uiState.discoveredGitHubExtensions.size
                        "Updates" -> uiState.availableUpdatesCount
                        else -> 0
                    }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isFocused -> SelectedSurface
                                    isSelected -> IceBlueTint
                                    else -> DarkGraphite
                                },
                            )
                            .border(
                                width = if (isFocused || isSelected) 1.5.dp else 1.dp,
                                color = if (isFocused || isSelected) IceBlue else SubtleDivider,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .testTag("extension_tab_${tab.lowercase().replace(' ', '_')}")
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(color = IceBlue),
                                onClick = { onSelectTab(tab) },
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = tab,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isSelected || isFocused) TextPrimary else TextSecondary,
                        )
                        if (badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(IceBlue.copy(alpha = 0.2f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = badgeCount.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = IceBlue,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Add GitHub Repository Bar (always accessible in "Add GitHub Repo" or "Available" tabs)
        if (uiState.extensionManagerTab == "Add GitHub Repo" || uiState.extensionManagerTab == "Available") {
            item {
                GitHubRepositoryInspectorCard(
                    urlInput = uiState.githubRepoUrlInput,
                    isInspecting = uiState.isInspectingGitHubRepo,
                    feedback = uiState.githubInspectionFeedback,
                    adapterGuidance = uiState.githubAdapterConversionGuidance,
                    adapterTemplate = uiState.githubAdapterSampleTemplate,
                    onUrlChange = onUpdateGitHubUrl,
                    onInspect = onInspectGitHubRepo,
                )
            }
        }

        // 5. Active Tab Content
        when (uiState.extensionManagerTab) {
            "Installed" -> {
                val installedList = uiState.extensions.filter { it.isInstalled }
                if (installedList.isEmpty()) {
                    item {
                        EmptyExtensionStateCard(
                            title = "No extensions installed",
                            subtitle = "Add a compatible public GitHub repository URL to discover and install declarative UTV extensions.",
                        )
                    }
                } else {
                    items(installedList, key = { it.id }) { record ->
                        ExtensionProviderCard(
                            record = record,
                            onOpenDetails = { onOpenExtensionDetails(record) },
                            onToggleEnabled = { enabled -> onToggleExtensionEnabled(record.id, enabled) },
                            onPrimaryAction = {
                                if (!record.availableUpdateVersion.isNullOrBlank()) {
                                    onApplyUpdate(record.id)
                                } else {
                                    onOpenExtensionDetails(record)
                                }
                            },
                            onUninstall = if (!record.isBuiltIn) {
                                { onUninstallExtension(record.id) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            "Available" -> {
                val availableList = (
                    uiState.discoveredGitHubExtensions +
                        uiState.extensions.filter { !it.isInstalled || it.isDemo }
                    ).distinctBy { it.id }

                if (availableList.isEmpty()) {
                    item {
                        EmptyExtensionStateCard(
                            title = "Paste a Public GitHub Repository URL Above",
                            subtitle = "UTV discovers extensions exclusively from verified public GitHub HTTPS repositories containing a declarative utv-extension.json manifest.",
                        )
                    }
                } else {
                    items(availableList, key = { it.id }) { record ->
                        ExtensionProviderCard(
                            record = record,
                            onOpenDetails = { onOpenExtensionDetails(record) },
                            onToggleEnabled = { enabled -> onToggleExtensionEnabled(record.id, enabled) },
                            onPrimaryAction = {
                                if (!record.isInstalled) {
                                    onInstallExtension(record)
                                } else {
                                    onOpenExtensionDetails(record)
                                }
                            },
                            onUninstall = if (record.isInstalled && !record.isBuiltIn) {
                                { onUninstallExtension(record.id) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            "Add GitHub Repo" -> {
                if (uiState.discoveredGitHubExtensions.isNotEmpty()) {
                    item {
                        Text(
                            text = "Discovered Compatible GitHub Extensions",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                        )
                    }
                    items(uiState.discoveredGitHubExtensions, key = { it.id }) { record ->
                        ExtensionProviderCard(
                            record = record,
                            onOpenDetails = { onOpenExtensionDetails(record) },
                            onToggleEnabled = { enabled -> onToggleExtensionEnabled(record.id, enabled) },
                            onPrimaryAction = { onInstallExtension(record) },
                            onUninstall = null,
                        )
                    }
                }
            }

            "Updates" -> {
                item {
                    ExtensionUpdateManagerHeader(
                        isChecking = uiState.isCheckingExtensionUpdates,
                        updatesCount = uiState.availableUpdatesCount,
                        onCheckUpdates = onCheckUpdates,
                    )
                }
                val updatable = uiState.extensions.filter { !it.availableUpdateVersion.isNullOrBlank() }
                if (updatable.isEmpty()) {
                    item {
                        EmptyExtensionStateCard(
                            title = "All installed extensions are up to date",
                            subtitle = "Tap 'Check Updates' to query each extension's GitHub repository manifest for newer semantic versions.",
                        )
                    }
                } else {
                    items(updatable, key = { it.id }) { record ->
                        ExtensionProviderCard(
                            record = record,
                            onOpenDetails = { onOpenExtensionDetails(record) },
                            onToggleEnabled = { enabled -> onToggleExtensionEnabled(record.id, enabled) },
                            onPrimaryAction = { onApplyUpdate(record.id) },
                            onUninstall = null,
                        )
                    }
                }
            }

            "Paste Extension Code" -> {
                item {
                    PasteExtensionCodeEditorCard(
                        nameInput = uiState.pastedExtensionNameInput,
                        versionInput = uiState.pastedExtensionVersionInput,
                        codeInput = uiState.pastedExtensionCodeInput,
                        validationResult = uiState.pastedCodeValidationResult,
                        installFeedback = uiState.pastedCodeInstallFeedback,
                        onNameChange = onUpdatePastedName,
                        onVersionChange = onUpdatePastedVersion,
                        onCodeChange = onUpdatePastedCode,
                        onLoadSampleTemplate = onLoadSampleCodeTemplate,
                        onClearCode = onClearPastedCode,
                        onValidateCode = onValidatePastedCode,
                        onInstallValidatedCode = onInstallValidatedPastedCode,
                    )
                }
            }

            "Manifest Spec" -> {
                item {
                    ManifestSpecificationCard()
                }
            }
        }
    }
}

@Composable
private fun PasteExtensionCodeEditorCard(
    nameInput: String,
    versionInput: String,
    codeInput: String,
    validationResult: ExtensionCodeValidationResult?,
    installFeedback: String?,
    onNameChange: (String) -> Unit,
    onVersionChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onLoadSampleTemplate: () -> Unit,
    onClearCode: () -> Unit,
    onValidateCode: () -> Unit,
    onInstallValidatedCode: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkGraphite)
            .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
            .padding(16.dp)
            .testTag("paste_extension_code_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Code,
                contentDescription = "Paste Extension Code",
                tint = IceBlue,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Paste Extension Code (Sandboxed UTV Extension SDK v1.0)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = "Paste a sandboxed JavaScript extension (UTV.registerExtension({...})) or declarative JSON manifest. Validated in an isolated zero-I/O sandbox before installation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = nameInput,
                onValueChange = onNameChange,
                label = { Text("Extension Name (optional override)") },
                placeholder = { Text("e.g. Open Cinema Streamer") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IceBlue,
                    unfocusedBorderColor = SubtleDivider,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = IceBlue,
                    unfocusedLabelColor = TextMuted,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("paste_extension_name_input"),
            )

            OutlinedTextField(
                value = versionInput,
                onValueChange = onVersionChange,
                label = { Text("Version (SemVer)") },
                placeholder = { Text("1.0.0") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = IceBlue,
                    unfocusedBorderColor = SubtleDivider,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = IceBlue,
                    unfocusedLabelColor = TextMuted,
                ),
                modifier = Modifier
                    .width(160.dp)
                    .testTag("paste_extension_version_input"),
            )
        }

        OutlinedTextField(
            value = codeInput,
            onValueChange = onCodeChange,
            label = { Text("Extension Source Code (UTV.registerExtension({...}) or JSON)") },
            placeholder = {
                Text("// @utv-sdk 1.0\nUTV.registerExtension({\n  \"id\": \"sdk.open.cinema\",\n  \"name\": \"Open Cinema\",\n  ...\n});")
            },
            minLines = 8,
            maxLines = 16,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = IceBlue,
                unfocusedBorderColor = SubtleDivider,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedLabelColor = IceBlue,
                unfocusedLabelColor = TextMuted,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("paste_extension_code_input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onValidateCode,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SoftBlue,
                    contentColor = TextPrimary,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("paste_extension_validate_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = "Validate Extension Code",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Validate Code")
            }

            Button(
                onClick = onInstallValidatedCode,
                colors = ButtonDefaults.buttonColors(
                    containerColor = IceBlue,
                    contentColor = MidnightBlack,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("paste_extension_install_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = "Install Extension",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Install / Update Extension")
            }

            OutlinedButton(
                onClick = onLoadSampleTemplate,
                border = BorderStroke(1.dp, IceBlue),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = IceBlue),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("paste_extension_load_template_button"),
            ) {
                Text("Load SDK Sample")
            }

            OutlinedButton(
                onClick = onClearCode,
                border = BorderStroke(1.dp, SubtleDivider),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("paste_extension_clear_button"),
            ) {
                Text("Clear")
            }
        }

        if (!installFeedback.isNullOrBlank()) {
            val isRejected = validationResult is ExtensionCodeValidationResult.Rejected
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isRejected) StatusError.copy(alpha = 0.14f) else StatusPlayable.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = if (isRejected) StatusError else StatusPlayable,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(12.dp)
                    .testTag("paste_extension_feedback_banner"),
            ) {
                Text(
                    text = installFeedback,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (isRejected) StatusError else StatusPlayable,
                )
            }
        }

        if (validationResult != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MidnightNavy)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("paste_extension_validation_panel"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (validationResult) {
                    is ExtensionCodeValidationResult.Valid -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusBadgePill(text = "SANDBOX VERIFIED", color = StatusPlayable)
                            StatusBadgePill(text = validationResult.compatibilityStatus.label, color = IceBlue)
                            StatusBadgePill(text = validationResult.detectedFormat, color = SoftBlue)
                        }
                        MetadataRow(label = "Extension ID", value = validationResult.manifest.id)
                        MetadataRow(label = "Extension Name", value = validationResult.manifest.name)
                        MetadataRow(label = "Provider Name", value = validationResult.manifest.providerName)
                        MetadataRow(label = "Version", value = "v${validationResult.manifest.version} (SDK v${validationResult.sdkVersion})")
                        MetadataRow(label = "License / Auth", value = "${validationResult.manifest.licenseSpdx} • ${validationResult.manifest.authorizationType}")
                        MetadataRow(
                            label = "Detected Capabilities",
                            value = validationResult.detectedCapabilities.joinToString(", ") { it.label },
                        )
                        MetadataRow(
                            label = "Catalog & Playability",
                            value = "${validationResult.totalCatalogItemCount} items (${validationResult.playableItemCount} authorized HTTPS streams)",
                            valueColor = if (validationResult.playableItemCount > 0) StatusPlayable else TextSecondary,
                        )
                        MetadataRow(
                            label = "Sandbox Isolation",
                            value = validationResult.sandboxAuditSummary,
                            valueColor = StatusPlayable,
                        )
                    }

                    is ExtensionCodeValidationResult.Rejected -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusBadgePill(text = "REJECTED BY SANDBOX", color = StatusError)
                            StatusBadgePill(text = validationResult.compatibilityStatus.label, color = StatusError)
                        }
                        Text(
                            text = validationResult.reason,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = StatusError,
                        )
                        validationResult.sandboxViolations.forEach { violation ->
                            Text(
                                text = "• $violation",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        // UTV Extension SDK v1.0 Documentation Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ElevatedSurface)
                .border(1.dp, SubtleDivider, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "UTV Extension SDK v1.0 Specification & Sandbox Contract",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = IceBlue,
            )
            Text(
                text = UtvExtensionCodeSandbox.UTV_EXTENSION_SDK_DOCUMENTATION.trim(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun GitHubRepositoryInspectorCard(
    urlInput: String,
    isInspecting: Boolean,
    feedback: String?,
    adapterGuidance: String?,
    adapterTemplate: String?,
    onUrlChange: (String) -> Unit,
    onInspect: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkGraphite)
            .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
            .padding(16.dp)
            .testTag("github_repo_inspector_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.AddLink,
                contentDescription = "Add GitHub Extension Repository",
                tint = IceBlue,
            )
            Column {
                Text(
                    text = "Add Public GitHub Extension Repository",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = "Accepts https://github.com/<owner>/<repo> or https://raw.githubusercontent.com/<owner>/<repo>/<branch>/utv-extension.json",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        OutlinedTextField(
            value = urlInput,
            onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.extensions_github_input_label)) },
            placeholder = { Text(stringResource(R.string.extensions_github_input_placeholder)) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = IceBlue,
                unfocusedBorderColor = SubtleDivider,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedLabelColor = IceBlue,
                unfocusedLabelColor = TextMuted,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("github_repo_url_input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onInspect,
                enabled = !isInspecting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SoftBlue,
                    contentColor = TextPrimary,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("inspect_github_repo_button"),
            ) {
                if (isInspecting) {
                    CircularProgressIndicator(
                        color = TextPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Inspecting GitHub Repository…")
                } else {
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.extensions_action_inspect))
                }
            }
        }

        if (!feedback.isNullOrBlank()) {
            val isError = feedback.contains("Rejected", ignoreCase = true) ||
                feedback.contains("Invalid", ignoreCase = true) ||
                feedback.contains("Violation", ignoreCase = true) ||
                feedback.contains("Malformed", ignoreCase = true) ||
                feedback.contains("Only public GitHub", ignoreCase = true) ||
                feedback.contains("HTTPS is mandatory", ignoreCase = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isError) MidnightNavy else IceBlueTint)
                    .border(
                        width = 1.dp,
                        color = if (isError) StatusError else IceBlue,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(12.dp)
                    .testTag("github_inspection_feedback_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isError) Icons.Filled.Warning else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = if (isError) StatusError else IceBlue,
                )
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                )
            }
        }

        if (!adapterGuidance.isNullOrBlank() && !adapterTemplate.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MidnightBlack)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp))
                    .padding(12.dp)
                    .testTag("github_adapter_conversion_box"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "UTV Manifest Adapter Conversion Guide",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = IceBlue,
                )
                Text(
                    text = adapterGuidance,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Text(
                    text = adapterTemplate,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(DarkGraphite)
                        .padding(10.dp),
                )
            }
        }
    }
}

/**
 * Extension Card displaying all 10 required fields:
 * 1. Extension name
 * 2. Logo or icon
 * 3. Description
 * 4. Provider name
 * 5. Supported languages
 * 6. Supported content types
 * 7. Version
 * 8. Compatibility status
 * 9. Installation status
 * 10. Last health-check result
 */
@Composable
fun ExtensionProviderCard(
    record: ExtensionRecord,
    onOpenDetails: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onPrimaryAction: () -> Unit,
    onUninstall: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isFocused) SelectedSurface else DarkGraphite)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) IceBlue else SubtleDivider,
                shape = RoundedCornerShape(14.dp),
            )
            .testTag("extension_card_${record.id}")
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = IceBlue),
                onClick = onOpenDetails,
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top Row: Icon, Name, Provider, Version, Demo/Built-in Badge, Enable Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MidnightNavy)
                        .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!record.manifest.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = record.manifest.iconUrl,
                            contentDescription = record.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = record.name,
                            tint = IceBlue,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = record.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (record.isDemo) {
                            StatusBadgePill(text = "DEMO", color = IceBlue)
                        } else if (record.isBuiltIn) {
                            StatusBadgePill(text = "BUILT-IN", color = StatusPlayable)
                        }
                    }
                    Text(
                        text = "Provider: ${record.providerName}  •  v${record.version}  •  ${record.manifest.licenseSpdx}",
                        style = MaterialTheme.typography.labelMedium,
                        color = IceBlue,
                    )
                }
            }

            if (record.isInstalled) {
                Switch(
                    checked = record.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TextPrimary,
                        checkedTrackColor = SoftBlue,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = MidnightBlack,
                    ),
                    modifier = Modifier.testTag("extension_switch_${record.id}"),
                )
            }
        }

        // Description
        Text(
            text = record.manifest.description,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        // Metadata Grid: Languages, Content Types, Compatibility, Installation, Health
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MidnightBlack)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MetadataRow(label = "Supported Languages", value = record.formattedLanguages)
            MetadataRow(label = "Content Types & Formats", value = "${record.formattedContentTypes} (${record.formattedFormats})")
            MetadataRow(label = "Compatibility Status", value = record.compatibilityStatus.label)
            MetadataRow(
                label = "Installation Status",
                value = if (!record.availableUpdateVersion.isNullOrBlank()) {
                    "Update Available (v${record.availableUpdateVersion})"
                } else {
                    record.installationStatus.label
                },
            )
            MetadataRow(
                label = "Last Health Check",
                value = "${record.healthStatus.label} — ${record.healthMessage}",
                valueColor = when (record.healthStatus) {
                    ExtensionHealthStatus.HEALTHY -> StatusPlayable
                    ExtensionHealthStatus.UNREACHABLE -> StatusError
                    else -> IceBlue
                },
            )
            MetadataRow(label = "GitHub Repository", value = record.manifest.githubRepositoryUrl)
        }

        // Action Buttons Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!record.isInstalled) {
                Button(
                    onClick = onPrimaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = SoftBlue, contentColor = TextPrimary),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("install_extension_button_${record.id}"),
                ) {
                    Icon(imageVector = Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.extensions_action_install))
                }
            } else if (!record.availableUpdateVersion.isNullOrBlank()) {
                Button(
                    onClick = onPrimaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = SoftBlue, contentColor = TextPrimary),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("update_extension_button_${record.id}"),
                ) {
                    Icon(imageVector = Icons.Filled.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Update to v${record.availableUpdateVersion}")
                }
            }

            OutlinedButton(
                onClick = onOpenDetails,
                border = BorderStroke(1.dp, SubtleDivider),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("details_extension_button_${record.id}"),
            ) {
                Icon(imageVector = Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Details & Settings")
            }

            if (onUninstall != null) {
                OutlinedButton(
                    onClick = onUninstall,
                    border = BorderStroke(1.dp, StatusError),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("uninstall_extension_button_${record.id}"),
                ) {
                    Icon(imageVector = Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.extensions_action_uninstall))
                }
            }
        }
    }
}

@Composable
private fun ExtensionDetailsAndSettingsView(
    record: ExtensionRecord,
    isRunningHealthCheck: Boolean,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onRunHealthCheck: () -> Unit,
    onSaveSettings: (preferredLanguageCode: String, allowCrossProviderTmdbMatch: Boolean, customEndpointOverride: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var preferredLang by remember(record.id, record.preferredLanguageCode) {
        mutableStateOf(record.preferredLanguageCode)
    }
    var allowTmdbMatch by remember(record.id, record.allowCrossProviderTmdbMatch) {
        mutableStateOf(record.allowCrossProviderTmdbMatch)
    }
    var endpointOverride by remember(record.id, record.customEndpointOverride) {
        mutableStateOf(record.customEndpointOverride.orEmpty())
    }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.statusBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkGraphite)
                        .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp))
                        .testTag("extension_details_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = TextPrimary,
                    )
                }
                Column {
                    Text(
                        text = record.name,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    Text(
                        text = "${record.providerName}  •  v${record.version}  •  ${record.manifest.licenseSpdx}",
                        style = MaterialTheme.typography.bodySmall,
                        color = IceBlue,
                    )
                }
            }
        }

        // Overview & Capabilities Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DarkGraphite)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Extension Manifest & Capabilities",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = record.manifest.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                MetadataRow(label = "Extension ID", value = record.id)
                MetadataRow(label = "GitHub Repository", value = record.manifest.githubRepositoryUrl)
                MetadataRow(label = "Manifest Origin", value = record.manifest.manifestUrl)
                MetadataRow(label = "Authorization Type", value = record.manifest.authorizationType)
                MetadataRow(label = "Supported Languages", value = record.formattedLanguages)
                MetadataRow(label = "Content Types", value = record.formattedContentTypes)
                MetadataRow(label = "Stream Formats", value = record.formattedFormats)
                MetadataRow(
                    label = "Declared Capabilities",
                    value = record.manifest.capabilities.joinToString(", ") { it.label },
                )
                MetadataRow(
                    label = "Health Status",
                    value = "${record.healthStatus.label} — ${record.healthMessage}",
                    valueColor = if (record.healthStatus == ExtensionHealthStatus.HEALTHY) StatusPlayable else IceBlue,
                )
            }
        }

        // Security Permissions & Privacy Summary
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MidnightNavy)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Security Permissions & Isolation",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = IceBlue,
                )
                record.manifest.permissions.forEach { perm ->
                    Text(
                        text = "• $perm",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                    )
                }
                Text(
                    text = record.manifest.privacyPolicySummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        // Extension Settings Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DarkGraphite)
                    .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Extension Provider Settings",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Extension Provider", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Include this extension in UTV catalogue discovery and Media3 source resolution",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = record.isEnabled,
                        onCheckedChange = onToggleEnabled,
                        colors = SwitchDefaults.colors(checkedThumbColor = TextPrimary, checkedTrackColor = SoftBlue),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow TMDB Catalogue Cross-Matching", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Match authorized streams from this extension to TMDB movie & series metadata",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = allowTmdbMatch,
                        onCheckedChange = { allowTmdbMatch = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = TextPrimary, checkedTrackColor = SoftBlue),
                    )
                }

                Text(
                    text = "Preferred Discovery Audio Language",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("tel" to "Telugu (tel)", "hin" to "Hindi (hin)", "eng" to "English (eng)").forEach { (code, label) ->
                        val selected = preferredLang == code
                        OutlinedButton(
                            onClick = { preferredLang = code },
                            border = BorderStroke(1.dp, if (selected) IceBlue else SubtleDivider),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) IceBlueTint else Color.Transparent,
                                contentColor = if (selected) IceBlue else TextSecondary,
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(label)
                        }
                    }
                }

                OutlinedTextField(
                    value = endpointOverride,
                    onValueChange = { endpointOverride = it },
                    label = { Text("Custom HTTPS Health/Catalog Endpoint Override (Optional)") },
                    placeholder = { Text(record.manifest.endpoints.baseUrl ?: "https://...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IceBlue,
                        unfocusedBorderColor = SubtleDivider,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onSaveSettings(preferredLang, allowTmdbMatch, endpointOverride.ifBlank { null })
                            savedBanner = "Extension settings saved."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SoftBlue, contentColor = TextPrimary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("save_extension_settings_button"),
                    ) {
                        Text("Save Settings")
                    }

                    OutlinedButton(
                        onClick = onRunHealthCheck,
                        enabled = !isRunningHealthCheck,
                        border = BorderStroke(1.dp, IceBlue),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IceBlue),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("run_single_extension_health_button"),
                    ) {
                        Text(if (isRunningHealthCheck) "Checking…" else stringResource(R.string.extensions_action_health_check))
                    }

                    if (!record.isInstalled) {
                        Button(
                            onClick = onInstall,
                            colors = ButtonDefaults.buttonColors(containerColor = SoftBlue, contentColor = TextPrimary),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.extensions_action_install))
                        }
                    } else if (!record.isBuiltIn) {
                        OutlinedButton(
                            onClick = onUninstall,
                            border = BorderStroke(1.dp, StatusError),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.extensions_action_uninstall))
                        }
                    }
                }

                if (savedBanner != null) {
                    Text(
                        text = savedBanner!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusPlayable,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionUpdateManagerHeader(
    isChecking: Boolean,
    updatesCount: Int,
    onCheckUpdates: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkGraphite)
            .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Extension Update Manager",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Text(
                text = if (updatesCount > 0) {
                    "$updatesCount extension update(s) available from GitHub."
                } else {
                    "Verifies semantic versions against each installed extension's GitHub manifest."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        Button(
            onClick = onCheckUpdates,
            enabled = !isChecking,
            colors = ButtonDefaults.buttonColors(containerColor = SoftBlue, contentColor = TextPrimary),
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("check_extension_updates_button"),
        ) {
            Icon(imageVector = Icons.Filled.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (isChecking) "Checking…" else stringResource(R.string.extensions_action_check_updates))
        }
    }
}

@Composable
private fun ManifestSpecificationCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkGraphite)
            .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
            .padding(16.dp)
            .testTag("extension_manifest_spec_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "UTV Declarative Extension Manifest Specification (v1)",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
        )
        Text(
            text = UtvExtensionSpecification.SPECIFICATION_SUMMARY.trim(),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Text(
            text = com.example.data.extension.BuiltInExtensionCatalog.PUBLIC_DOMAIN_MANIFEST_JSON,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = IceBlue,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MidnightBlack)
                .padding(12.dp),
        )
    }
}

@Composable
private fun EmptyExtensionStateCard(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ElevatedSurface)
            .border(1.dp, SubtleDivider, RoundedCornerShape(14.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}

@Composable
private fun StatusBadgePill(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
        )
    }
}

@Composable
private fun MetadataRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.width(156.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}
