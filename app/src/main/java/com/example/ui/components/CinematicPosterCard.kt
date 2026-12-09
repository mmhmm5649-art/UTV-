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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.domain.model.ArtworkSource
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.MediaItem
import com.example.ui.theme.CinemaAzure
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.CinemaGold
import com.example.ui.theme.IceBlue
import com.example.ui.theme.MidnightBlack
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ProgressTrack
import com.example.ui.theme.ScrimClear
import com.example.ui.theme.ScrimMedium
import com.example.ui.theme.ScrimStrong
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.accentColorForKey
import com.example.ui.theme.deepGradientPairForKey

private val FocusedCardRim = Brush.linearGradient(
    colors = listOf(CinemaAzure, CinemaCoral),
)

private val WideBottomScrim = Brush.verticalGradient(
    0.0f to ScrimClear,
    0.42f to ScrimMedium,
    1.0f to ScrimStrong,
)

private val PosterBottomScrim = Brush.verticalGradient(
    0.55f to ScrimClear,
    1.0f to ScrimStrong,
)

@Composable
fun CinematicArtworkImage(
    artwork: ArtworkSource,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackSeed: String = contentDescription.orEmpty(),
) {
    val context = LocalContext.current
    val (gradTop, gradBottom) = remember(fallbackSeed) { deepGradientPairForKey(fallbackSeed) }
    val imageRequest = remember(artwork) {
        val builder = ImageRequest.Builder(context)
            .crossfade(180)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
        when (artwork) {
            is ArtworkSource.RemoteUrl -> {
                builder.data(artwork.url)
                artwork.headers.forEach { (k, v) ->
                    builder.addHeader(k, v)
                }
                artwork.fallbackRes?.let { fallback ->
                    builder.error(fallback).fallback(fallback)
                }
            }

            is ArtworkSource.LocalDrawable -> {
                builder.data(artwork.drawableRes)
            }
        }
        builder.build()
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(gradTop, gradBottom)),
        ),
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Colourful global OTT poster card:
 * - Crisp 2:3 artwork with subtle deterministic gradient fallback
 * - Top-right honest playability status badge (PLAYABLE vs INFO)
 * - Bottom-left authentic language code + genuine DUB pill only when dubbed metadata is present
 * - Smooth 1.07x scale + Azure-to-Coral luminous rim on TV D-pad focus
 */
@Composable
fun CinematicPosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 156.dp,
    onFocused: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke()
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "poster_focus_scale",
    )

    val posterShape = RoundedCornerShape(12.dp)
    val accent = remember(item.id) { accentColorForKey(item.id) }

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .testTag("media_card_${item.id}")
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = CinemaAzure),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(posterShape)
                .background(MidnightNavy)
                .then(
                    if (isFocused) {
                        Modifier.border(BorderStroke(2.5.dp, FocusedCardRim), posterShape)
                    } else {
                        Modifier.border(BorderStroke(1.dp, SubtleDivider.copy(alpha = 0.65f)), posterShape)
                    },
                ),
        ) {
            CinematicArtworkImage(
                artwork = item.posterArtwork,
                contentDescription = "${item.title} poster",
                fallbackSeed = item.id,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PosterBottomScrim),
            )
            // Top-right 4-way availability status badge (PLAYABLE / OFFICIAL APP / INFO ONLY / UNAVAILABLE)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp),
            ) {
                val status = item.resolvedAvailability
                MatteBadge(
                    text = status.badgeLabel,
                    tone = availabilityBadgeTone(status),
                )
            }

            // Bottom-left ISO language + genuine DUB badge
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MatteBadge(
                    text = item.primaryLanguage.iso639_2.uppercase(),
                    tone = if (item.primaryLanguage.iso639_2 == "tel") BadgeTone.CRIMSON else BadgeTone.ACCENT,
                )
                if (item.isDubbed) {
                    MatteBadge(
                        text = "DUB",
                        tone = BadgeTone.DUBBED,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = if (isFocused) TextPrimary else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item.rating?.let { rating ->
                Text(
                    text = "★ $rating",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = CinemaGold,
                    maxLines = 1,
                )
            }
            val metaTail = buildList {
                item.releaseYear?.let { add(it.toString()) }
                if (item.genres.isNotEmpty()) add(item.genres.first())
            }.take(2).joinToString(" • ")

            if (metaTail.isNotEmpty()) {
                Text(
                    text = metaTail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFocused) accent else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Wide 16:9 OTT editorial spotlight card for New & Recently Added / Recommended Documentaries.
 */
@Composable
fun SpotlightWideCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 280.dp,
    onFocused: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke()
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "spotlight_focus_scale",
    )

    val cardShape = RoundedCornerShape(12.dp)
    val accent = remember(item.id) { accentColorForKey(item.id) }

    Box(
        modifier = modifier
            .width(cardWidth)
            .aspectRatio(16f / 9f)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag("spotlight_card_${item.id}")
            .clip(cardShape)
            .background(MidnightNavy)
            .then(
                if (isFocused) {
                    Modifier.border(BorderStroke(2.5.dp, FocusedCardRim), cardShape)
                } else {
                    Modifier.border(BorderStroke(1.dp, SubtleDivider.copy(alpha = 0.65f)), cardShape)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = CinemaAzure),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        CinematicArtworkImage(
            artwork = item.backdropArtwork,
            contentDescription = "${item.title} artwork",
            fallbackSeed = item.id,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(WideBottomScrim),
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val status = item.resolvedAvailability
            MatteBadge(
                text = status.badgeLabel,
                tone = availabilityBadgeTone(status),
            )
            MatteBadge(
                text = item.primaryLanguage.iso639_2.uppercase(),
                tone = BadgeTone.ACCENT,
            )
            if (item.isDubbed) {
                MatteBadge(text = "DUB", tone = BadgeTone.DUBBED)
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.providerName.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                maxLines = 1,
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.metadataSummary.ifEmpty { item.primaryLanguage.displayName },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Persisted Continue Watching 16:9 card backed by Room WatchProgressEntity or Jellyfin Resume.
 */
@Composable
fun ContinueWatchingCard(
    entry: ContinueWatchingEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 276.dp,
    onFocused: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke()
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "continue_focus_scale",
    )

    val cardShape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .testTag("continue_card_${entry.contentKey}")
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = CinemaAzure),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(cardShape)
                .background(MidnightNavy)
                .then(
                    if (isFocused) {
                        Modifier.border(BorderStroke(2.5.dp, FocusedCardRim), cardShape)
                    } else {
                        Modifier.border(BorderStroke(1.dp, SubtleDivider.copy(alpha = 0.65f)), cardShape)
                    },
                ),
        ) {
            if (!entry.artworkUrl.isNullOrBlank()) {
                CinematicArtworkImage(
                    artwork = ArtworkSource.RemoteUrl(entry.artworkUrl, headers = entry.artworkHeaders),
                    contentDescription = "${entry.title} resume frame",
                    fallbackSeed = entry.mediaId,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val (gradTop, gradBottom) = remember(entry.mediaId) { deepGradientPairForKey(entry.mediaId) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(gradTop, gradBottom))),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WideBottomScrim),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                MatteBadge(text = "RESUME", tone = BadgeTone.CRIMSON)
            }
            // Vivid Crimson-to-Azure OTT progress bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ProgressTrack),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(entry.progressFraction)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(CinemaCrimson, if (isFocused) CinemaAzure else IceBlue),
                            ),
                        ),
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = if (isFocused) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.episodeTitle?.let {
                        "S${entry.seasonNumber ?: 1}E${entry.episodeNumber ?: 1} • $it"
                    } ?: entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = entry.remainingLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isFocused) CinemaAzure else MidnightBlack.let { if (entry.progressFraction > 0f) IceBlue else TextMuted },
                maxLines = 1,
            )
        }
    }
}
