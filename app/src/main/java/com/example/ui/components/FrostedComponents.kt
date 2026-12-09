package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CinemaAmberTint
import com.example.ui.theme.CinemaAzure
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.CinemaCrimsonTint
import com.example.ui.theme.CinemaEmerald
import com.example.ui.theme.CinemaEmeraldTint
import com.example.ui.theme.CinemaGold
import com.example.ui.theme.CinemaRoyalBlue
import com.example.ui.theme.CinemaTeal
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.DeepBlack
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.IceBlue
import com.example.ui.theme.IceBlueTint
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SelectedSurface
import com.example.ui.theme.SilverBlue
import com.example.ui.theme.SoftBlue
import com.example.ui.theme.StatusPlayable
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SubtleRim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Immutable
enum class FrostedElevation {
    Charcoal,
    Elevated,
    Selected,
}

@Immutable
enum class BadgeTone {
    DEFAULT,
    ACCENT,
    PLAYABLE,
    DUBBED,
    GOLD,
    CRIMSON,
    INFO,
    UNAVAILABLE,
}

fun availabilityBadgeTone(status: com.example.domain.model.PlaybackAvailabilityStatus): BadgeTone = when (status) {
    com.example.domain.model.PlaybackAvailabilityStatus.DIRECT_PLAYABLE -> BadgeTone.PLAYABLE
    com.example.domain.model.PlaybackAvailabilityStatus.METADATA_ONLY -> BadgeTone.INFO
    com.example.domain.model.PlaybackAvailabilityStatus.UNAVAILABLE -> BadgeTone.UNAVAILABLE
}

private val GraphiteSurfaceBrush = Brush.verticalGradient(
    colors = listOf(DarkGraphite, DeepBlack),
)

private val ElevatedGraphiteBrush = Brush.verticalGradient(
    colors = listOf(ElevatedSurface, DarkGraphite),
)

private val SelectedNavyBrush = Brush.verticalGradient(
    colors = listOf(SelectedSurface, MidnightNavy),
)

private val FocusedOttBorderBrush = Brush.linearGradient(
    colors = listOf(CinemaAzure, CinemaCoral),
)

private val PrimaryOttCtaBrush = Brush.horizontalGradient(
    colors = listOf(CinemaCrimson, CinemaCoral),
)

private val PrimaryOttCtaFocusedBrush = Brush.horizontalGradient(
    colors = listOf(Color(0xFFFF3355), CinemaCrimson),
)

private val SelectedChipBrush = Brush.horizontalGradient(
    colors = listOf(CinemaRoyalBlue.copy(alpha = 0.50f), CinemaTeal.copy(alpha = 0.35f)),
)

@Composable
fun FrostedPanel(
    modifier: Modifier = Modifier,
    elevation: FrostedElevation = FrostedElevation.Charcoal,
    shape: Shape = RoundedCornerShape(12.dp),
    isFocused: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val backgroundBrush = when (elevation) {
        FrostedElevation.Charcoal -> GraphiteSurfaceBrush
        FrostedElevation.Elevated -> ElevatedGraphiteBrush
        FrostedElevation.Selected -> SelectedNavyBrush
    }
    val borderStroke = if (isFocused) {
        BorderStroke(2.dp, FocusedOttBorderBrush)
    } else {
        BorderStroke(1.dp, SubtleDivider)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(brush = backgroundBrush)
            .border(border = borderStroke, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Global OTT Action CTA:
 * - Primary buttons render with vivid Cinema Crimson-to-Coral gradient and crisp white focus rim.
 * - Secondary actions use elevated glass charcoal with electric Azure/Coral focus highlights.
 */
@Composable
fun FrostedActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(10.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.05f else 1f,
        animationSpec = tween(durationMillis = 130),
        label = "cinematic_button_scale",
    )

    val backgroundBrush = when {
        !enabled -> Brush.linearGradient(listOf(DarkGraphite, DarkGraphite))
        isPrimary && isFocused -> PrimaryOttCtaFocusedBrush
        isPrimary -> PrimaryOttCtaBrush
        isFocused -> SelectedNavyBrush
        isSelected -> Brush.horizontalGradient(listOf(IceBlueTint, CinemaTeal.copy(alpha = 0.28f)))
        else -> ElevatedGraphiteBrush
    }

    val contentColor = when {
        !enabled -> TextMuted
        isPrimary -> TextPrimary
        isSelected || isFocused -> CinemaAzure
        else -> TextPrimary
    }

    val borderStroke = when {
        !enabled -> BorderStroke(1.dp, SubtleDivider)
        isPrimary && isFocused -> BorderStroke(2.5.dp, TextPrimary)
        isFocused -> BorderStroke(2.dp, FocusedOttBorderBrush)
        isSelected -> BorderStroke(1.5.dp, CinemaAzure)
        isPrimary -> BorderStroke(1.dp, CinemaCoral.copy(alpha = 0.55f))
        else -> BorderStroke(1.dp, SubtleRim)
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = 48.dp, minHeight = 46.dp)
            .clip(shape)
            .background(backgroundBrush)
            .border(border = borderStroke, shape = shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = CinemaAzure),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            if (text.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
        if (text.isNotEmpty()) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun FrostedFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "cinematic_chip_scale",
    )
    val shape = RoundedCornerShape(20.dp)
    val bgBrush = when {
        selected -> SelectedChipBrush
        isFocused -> SelectedNavyBrush
        else -> GraphiteSurfaceBrush
    }
    val textColor = when {
        selected || isFocused -> TextPrimary
        else -> TextSecondary
    }
    val borderStroke = when {
        isFocused -> BorderStroke(2.dp, FocusedOttBorderBrush)
        selected -> BorderStroke(1.5.dp, CinemaAzure)
        else -> BorderStroke(1.dp, SubtleDivider)
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .defaultMinSize(minWidth = 48.dp, minHeight = 38.dp)
            .clip(shape)
            .background(bgBrush)
            .border(border = borderStroke, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = CinemaAzure),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (selected || isFocused) CinemaAzure else TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
fun MatteBadge(
    text: String,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    tone: BadgeTone = if (accented) BadgeTone.ACCENT else BadgeTone.DEFAULT,
) {
    val shape = RoundedCornerShape(6.dp)
    val (bgColor, borderColor, textColor) = when (tone) {
        BadgeTone.PLAYABLE -> Triple(CinemaEmeraldTint, CinemaEmerald.copy(alpha = 0.7f), StatusPlayable)
        BadgeTone.DUBBED -> Triple(CinemaAmberTint, CinemaGold.copy(alpha = 0.7f), CinemaGold)
        BadgeTone.GOLD -> Triple(CinemaAmberTint, CinemaGold.copy(alpha = 0.65f), CinemaGold)
        BadgeTone.CRIMSON -> Triple(CinemaCrimsonTint, CinemaCoral.copy(alpha = 0.7f), CinemaCoral)
        BadgeTone.ACCENT -> Triple(IceBlueTint, SoftBlue, CinemaAzure)
        BadgeTone.INFO -> Triple(ElevatedSurface, SubtleRim, SilverBlue)
        BadgeTone.UNAVAILABLE -> Triple(ElevatedSurface.copy(alpha = 0.85f), CinemaCrimson.copy(alpha = 0.45f), TextMuted)
        BadgeTone.DEFAULT -> Triple(ElevatedSurface.copy(alpha = 0.92f), SubtleDivider, TextSecondary)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
fun CinematicSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(DarkGraphite),
    )
}
