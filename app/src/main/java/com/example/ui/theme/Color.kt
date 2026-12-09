package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

// UTV — Colourful Cinematic OTT Palette (Deep Obsidian Cinema + Luminous OTT Accents)
val MidnightBlack = Color(0xFF06080E)
val DeepBlack = Color(0xFF090C14)
val MidnightNavy = Color(0xFF0F172A)
val DarkGraphite = Color(0xFF141A26)
val ElevatedSurface = Color(0xFF1C2436)
val SelectedSurface = Color(0xFF23304A)

// Luminous OTT Accents (Crimson, Coral, Electric Azure, Warm Gold, Emerald, Teal)
val CinemaCrimson = Color(0xFFE11D48)
val CinemaCoral = Color(0xFFF43F5E)
val CinemaAzure = Color(0xFF38BDF8)
val CinemaRoyalBlue = Color(0xFF2563EB)
val CinemaGold = Color(0xFFF59E0B)
val CinemaEmerald = Color(0xFF10B981)
val CinemaTeal = Color(0xFF14B8A6)
val CinemaIndigo = Color(0xFF4F46E5)

val CinemaCrimsonTint = Color(0xFF2D0F1B)
val CinemaAmberTint = Color(0xFF2A1D0A)
val CinemaEmeraldTint = Color(0xFF0A261E)
val CinemaTealTint = Color(0xFF0D242B)

// Ice-Blue & Silver Accents (Preserved tokens + brighter clarity)
val IceBlue = Color(0xFF7CC4FA)
val SoftBlue = Color(0xFF3B82F6)
val SilverBlue = Color(0xFFCBD5E1)
val IceBlueTint = Color(0xFF132540)

// Subtle Borders & Dividers
val SubtleDivider = Color(0xFF242E42)
val SubtleRim = Color(0xFF334155)

// Typography
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFCBD5E1)
val TextMuted = Color(0xFF8494AA)

// Scrims (Artwork legibility over vibrant backdrops)
val ScrimSolid = Color(0xFF06080E)
val ScrimStrong = Color(0xEE06080E)
val ScrimMedium = Color(0xA606080E)
val ScrimSoft = Color(0x4706080E)
val ScrimClear = Color(0x0006080E)

// Progress & Status
val ProgressTrack = Color(0xFF28344A)
val StatusPlayable = Color(0xFF34D399)
val StatusError = Color(0xFFF87171)

private val DeterministicAccentPalette = listOf(
    CinemaAzure,
    CinemaCrimson,
    CinemaTeal,
    CinemaGold,
    CinemaCoral,
    CinemaRoyalBlue,
    CinemaEmerald,
    CinemaIndigo,
)

private val DeterministicDeepGradPalette = listOf(
    Color(0xFF1D3557) to Color(0xFF0B1320),
    Color(0xFF4C1D2E) to Color(0xFF110A14),
    Color(0xFF134E4A) to Color(0xFF07161B),
    Color(0xFF4A2B0D) to Color(0xFF130D06),
    Color(0xFF1E3A8A) to Color(0xFF091026),
    Color(0xFF3B1F47) to Color(0xFF0D0A14),
)

/**
 * Picks a deterministic, diverse vibrant accent hue based on title/category/provider ID
 * so hero blooms, poster fallback gradients, and genre tiles feel rich and non-monotonous.
 */
fun accentColorForKey(key: String): Color {
    val idx = abs(key.hashCode()) % DeterministicAccentPalette.size
    return DeterministicAccentPalette[idx]
}

fun deepGradientPairForKey(key: String): Pair<Color, Color> {
    val idx = abs(key.hashCode()) % DeterministicDeepGradPalette.size
    return DeterministicDeepGradPalette[idx]
}
