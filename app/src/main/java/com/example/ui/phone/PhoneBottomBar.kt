package com.example.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppSection
import com.example.ui.theme.CinemaAzure
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.CinemaTeal
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.IceBlueTint
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.tv.sectionIcon

private val PhonePrimaryTabs = listOf(
    AppSection.HOME,
    AppSection.MOVIES,
    AppSection.TV_SHOWS,
    AppSection.CLASSICS,
    AppSection.SEARCH,
)

private val ActivePillGradient = Brush.horizontalGradient(
    colors = listOf(CinemaAzure, CinemaTeal),
)

private val ActiveRailGradient = Brush.verticalGradient(
    colors = listOf(CinemaCrimson, CinemaCoral),
)

@Composable
fun PhoneBottomBar(
    activeSection: AppSection,
    onSelectSection: (AppSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DeepBlack)
            .navigationBarsPadding()
            .testTag("phone_bottom_bar"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(SubtleDivider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhonePrimaryTabs.forEach { section ->
                val selected = activeSection == section
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("phone_tab_${section.name.lowercase()}")
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(color = CinemaAzure),
                            role = Role.Tab,
                            onClick = { onSelectSection(section) },
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .then(
                                if (selected) {
                                    Modifier.background(ActivePillGradient)
                                } else {
                                    Modifier.background(Color.Transparent)
                                },
                            ),
                    )
                    Icon(
                        imageVector = sectionIcon(section, filled = selected),
                        contentDescription = section.label,
                        tint = if (selected) CinemaAzure else TextMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = section.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) TextPrimary else TextMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Compact vertical navigation rail for phones in landscape orientation so content keeps maximum vertical height.
 */
@Composable
fun PhoneLandscapeRail(
    activeSection: AppSection,
    onSelectSection: (AppSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(DeepBlack)
            .displayCutoutPadding()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("phone_landscape_rail"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(74.dp)
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PhonePrimaryTabs.forEach { section ->
                val selected = activeSection == section
                val interactionSource = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) IceBlueTint else Color.Transparent)
                        .testTag("phone_rail_${section.name.lowercase()}")
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(color = CinemaAzure),
                            role = Role.Tab,
                            onClick = { onSelectSection(section) },
                        )
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .then(
                                if (selected) {
                                    Modifier.background(ActiveRailGradient)
                                } else {
                                    Modifier.background(Color.Transparent)
                                },
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = sectionIcon(section, filled = selected),
                            contentDescription = section.label,
                            tint = if (selected) CinemaAzure else TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (selected) TextPrimary else TextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(SubtleDivider),
        )
    }
}
