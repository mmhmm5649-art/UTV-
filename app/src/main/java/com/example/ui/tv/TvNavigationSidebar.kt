package com.example.ui.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppSection
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.SelectedSurface
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

val TV_SIDEBAR_COLLAPSED_WIDTH = 76.dp
val TV_SIDEBAR_EXPANDED_WIDTH = 232.dp

private val SidebarCollapsedBrush = Brush.verticalGradient(
    colors = listOf(MidnightBlack, DeepBlack),
)

private val SidebarExpandedOverlayBrush = Brush.horizontalGradient(
    0.0f to MidnightBlack,
    0.72f to MidnightNavy.copy(alpha = 0.97f),
    1.0f to ScrimClear,
)

/**
 * UTV — CINEMATIC Expandable Left Overlay Sidebar for Android TV.
 * Compact icon-only rail (76.dp) when unfocused; smoothly expands as a dark overlay
 * (232.dp) when focused without pushing or reflowing main screen artwork.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvNavigationSidebar(
    activeSection: AppSection,
    watchlistCount: Int,
    isJellyfinConnected: Boolean,
    onSelectSection: (AppSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hasFocusInside by remember { mutableStateOf(false) }
    val activeItemRequester = remember { FocusRequester() }
    val railWidth by animateDpAsState(
        targetValue = if (hasFocusInside) TV_SIDEBAR_EXPANDED_WIDTH else TV_SIDEBAR_COLLAPSED_WIDTH,
        animationSpec = tween(durationMillis = 170),
        label = "utv_tv_sidebar_width",
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(if (hasFocusInside) TV_SIDEBAR_EXPANDED_WIDTH + 64.dp else TV_SIDEBAR_COLLAPSED_WIDTH)
            .background(if (hasFocusInside) SidebarExpandedOverlayBrush else SidebarCollapsedBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(railWidth)
                .background(if (hasFocusInside) Color.Transparent else MidnightBlack)
                .onFocusChanged { hasFocusInside = it.hasFocus }
                .focusRestorer { activeItemRequester }
                .focusGroup()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top UTV Official 3D Brand Crest
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MidnightBlack)
                        .border(1.dp, SubtleDivider, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_utv_icon_clean_1796728772661),
                        contentDescription = stringResource(R.string.brand_wordmark),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp),
                    )
                }

                AnimatedVisibility(
                    visible = hasFocusInside,
                    enter = fadeIn(tween(130)),
                    exit = fadeOut(tween(90)),
                ) {
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        Text(
                            text = stringResource(R.string.brand_wordmark),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = "CINEMATIC",
                            style = MaterialTheme.typography.labelSmall,
                            color = IceBlue,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Primary Navigation Destinations (including Jellyfin Media Server)
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val primaryItems = listOf(
                    AppSection.HOME,
                    AppSection.MOVIES,
                    AppSection.TV_SHOWS,
                    AppSection.CLASSICS,
                    AppSection.GENRES,
                    AppSection.SEARCH,
                    AppSection.WATCHLIST,
                    AppSection.JELLYFIN,
                    AppSection.EXTENSIONS,
                )
                primaryItems.forEach { section ->
                    val isSelected = section == activeSection
                    val statusTag = when {
                        section == AppSection.WATCHLIST && watchlistCount > 0 -> watchlistCount.toString()
                        section == AppSection.JELLYFIN && isJellyfinConnected -> "ON"
                        else -> null
                    }
                    SidebarItemRow(
                        section = section,
                        expanded = hasFocusInside,
                        selected = isSelected,
                        statusTag = statusTag,
                        onClick = { onSelectSection(section) },
                        modifier = if (isSelected) Modifier.focusRequester(activeItemRequester) else Modifier,
                    )
                }
            }

            // Bottom Profile & Settings Destinations
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(SubtleDivider),
                )
                listOf(AppSection.PROFILE, AppSection.SETTINGS).forEach { section ->
                    val isSelected = section == activeSection
                    SidebarItemRow(
                        section = section,
                        expanded = hasFocusInside,
                        selected = isSelected,
                        statusTag = null,
                        onClick = { onSelectSection(section) },
                        modifier = if (isSelected) Modifier.focusRequester(activeItemRequester) else Modifier,
                    )
                }
            }
        }

        // Subtle right hairline when collapsed
        if (!hasFocusInside) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(SubtleDivider),
            )
        }
    }
}

@Composable
private fun SidebarItemRow(
    section: AppSection,
    expanded: Boolean,
    selected: Boolean,
    statusTag: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)

    val containerColor = when {
        isFocused -> SelectedSurface
        selected -> DarkGraphite
        else -> Color.Transparent
    }
    val borderStroke = when {
        isFocused -> BorderStroke(1.5.dp, IceBlue)
        selected -> BorderStroke(1.dp, SubtleDivider)
        else -> null
    }
    val iconTint = when {
        isFocused -> IceBlue
        selected -> TextPrimary
        else -> TextMuted
    }
    val labelColor = when {
        isFocused || selected -> TextPrimary
        else -> TextSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(containerColor)
            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
            .testTag("tv_nav_${section.name.lowercase()}")
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = IceBlue),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Vertical 3dp Ice-Blue Active Indicator
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    when {
                        isFocused -> IceBlue
                        selected -> SoftBlue
                        else -> Color.Transparent
                    },
                ),
        )

        Spacer(modifier = Modifier.width(10.dp))

        Icon(
            imageVector = sectionIcon(section, filled = selected || isFocused),
            contentDescription = section.label,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(80)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = section.label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = labelColor,
                    maxLines = 1,
                )
                if (statusTag != null) {
                    Text(
                        text = statusTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = IceBlue,
                    )
                }
            }
        }
    }
}

internal fun sectionIcon(section: AppSection, filled: Boolean): ImageVector = when (section) {
    AppSection.HOME -> if (filled) Icons.Filled.Home else Icons.Outlined.Home
    AppSection.MOVIES -> if (filled) Icons.Filled.Movie else Icons.Outlined.Movie
    AppSection.TV_SHOWS -> if (filled) Icons.Filled.Tv else Icons.Outlined.Tv
    AppSection.CLASSICS -> if (filled) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary
    AppSection.GENRES -> if (filled) Icons.Filled.Category else Icons.Outlined.Category
    AppSection.SEARCH -> if (filled) Icons.Filled.Search else Icons.Outlined.Search
    AppSection.WATCHLIST -> if (filled) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder
    AppSection.JELLYFIN -> if (filled) Icons.Filled.Dns else Icons.Outlined.Dns
    AppSection.EXTENSIONS -> if (filled) Icons.Filled.Category else Icons.Outlined.Category
    AppSection.PROFILE -> if (filled) Icons.Filled.Person else Icons.Outlined.Person
    AppSection.SETTINGS -> if (filled) Icons.Filled.Settings else Icons.Outlined.Settings
}
