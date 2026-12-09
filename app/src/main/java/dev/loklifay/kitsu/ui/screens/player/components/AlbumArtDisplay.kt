package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion

private const val FULL_TURN = 360f
private const val VINYL_TURN_MS = 8000
private const val GROOVE_COUNT = 26
private const val ARM_REST_DEGREES = 55f

/**
 * Purely presentational: the player owns every tap.
 * With [fitArtwork] the square is only a limit and covers keep their own proportions inside it.
 */
@Composable
fun AlbumArtDisplay(
    artworkUri: String?,
    albumTitle: String?,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    style: String = "card",
    cornerRadius: Int = 16,
    isPlaying: Boolean = false,
    trackId: Long = 0L,
    fitArtwork: Boolean = false,
    /** The vinyl style's label, where its cover sits; the corner of a circle. */
    labelModifier: (corner: Dp) -> Modifier = { Modifier },
) {
    Box(modifier = modifier) {
        when (style) {
            "fullscreen" -> FullscreenArt(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                cornerRadius = cornerRadius,
                fit = fitArtwork,
            )

            "vinyl" -> VinylArt(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                isPlaying = isPlaying,
                trackId = trackId,
                labelModifier = labelModifier,
            )

            "compact" -> CompactArt(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                cornerRadius = cornerRadius,
                fit = fitArtwork,
                coverModifier = coverModifier,
            )

            else -> CardArt(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                cornerRadius = cornerRadius,
                fit = fitArtwork,
                coverModifier = coverModifier,
            )
        }
    }
}

@Composable
private fun CardArt(
    artworkUri: String?,
    albumTitle: String?,
    cornerRadius: Int,
    fit: Boolean,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    var aspect by remember(artworkUri) { mutableFloatStateOf(1f) }
    Box(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .aspectRatio(if (fit) aspect else 1f)
                .then(coverModifier),
            shape = RoundedCornerShape(cornerRadius.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
        ) {
            ArtContent(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                modifier = Modifier.fillMaxSize(),
                onAspect = { aspect = it },
            )
        }
    }
}

@Composable
private fun FullscreenArt(
    artworkUri: String?,
    albumTitle: String?,
    cornerRadius: Int,
    fit: Boolean,
    modifier: Modifier = Modifier,
) {
    var aspect by remember(artworkUri) { mutableFloatStateOf(1f) }
    Box(
        modifier = modifier
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        ArtContent(
            artworkUri = artworkUri,
            albumTitle = albumTitle,
            modifier = Modifier
                .aspectRatio(if (fit) aspect else 1f)
                .clip(RoundedCornerShape(cornerRadius.dp)),
            onAspect = { aspect = it },
        )
    }
}

@Composable
private fun VinylArt(
    artworkUri: String?,
    albumTitle: String?,
    isPlaying: Boolean,
    trackId: Long,
    modifier: Modifier = Modifier,
    labelModifier: (corner: Dp) -> Modifier = { Modifier },
) {
    val rotationAngle = remember { Animatable(0f) }
    var spinningTrackId by remember { mutableLongStateOf(trackId) }
    val spins = currentMotion().decorates

    // Reset and spin share one effect: a separate snapTo(0f) effect would abort the rotation as it starts.
    LaunchedEffect(isPlaying, trackId, spins) {
        if (trackId != spinningTrackId) {
            spinningTrackId = trackId
            rotationAngle.snapTo(0f)
        }
        if (isPlaying && spins) {
            rotationAngle.animateTo(
                targetValue = rotationAngle.value + FULL_TURN,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = VINYL_TURN_MS, easing = LinearEasing),
                ),
            )
        }
    }

    val armAngle by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -22f,
        animationSpec = currentMotion().spec(tween(600)),
        label = "vinyl_tonearm",
    )

    BoxWithConstraints(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        val discSize = minOf(maxWidth, maxHeight)
        val labelSize = discSize * 0.38f

        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer { rotationZ = rotationAngle.value }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF2A2A2A), Color(0xFF101010), Color(0xFF050505)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val grooveStart = radius * 0.42f
                val grooveEnd = radius * 0.97f
                val grooveGap = (grooveEnd - grooveStart) / GROOVE_COUNT
                repeat(GROOVE_COUNT) { i ->
                    drawCircle(
                        color = Color.White.copy(alpha = if (i % 4 == 0) 0.055f else 0.025f),
                        radius = grooveStart + i * grooveGap,
                        style = Stroke(width = 1f),
                    )
                }
                // Sheen across the record so the spin is readable even on a dark cover.
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.10f),
                            Color.Transparent,
                            Color.Transparent,
                            Color.White.copy(alpha = 0.05f),
                        ),
                    ),
                    radius = radius,
                )
            }
        }

        // The label is laid out apart from the disc: a flying cover lands on an upright square, and a rotated
        // disc reports a bounding box that changes as it spins.
        Box(
            modifier = labelModifier(labelSize / 2).size(labelSize),
            contentAlignment = Alignment.Center,
        ) {
            ArtContent(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotationAngle.value }
                    .clip(CircleShape),
            )

            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A0A0A)),
            )
        }

        Tonearm(
            angle = armAngle,
            discSize = discSize,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
private fun Tonearm(angle: Float, discSize: Dp, modifier: Modifier = Modifier) {
    val armLength = discSize * 0.52f

    Box(modifier = modifier.size(armLength + 24.dp), contentAlignment = Alignment.TopEnd) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pivot = Offset(size.width - 10.dp.toPx(), 10.dp.toPx())
            val length = armLength.toPx()
            val radians = Math.toRadians((ARM_REST_DEGREES + angle).toDouble())
            val end = Offset(
                x = pivot.x - (length * kotlin.math.cos(radians)).toFloat(),
                y = pivot.y + (length * kotlin.math.sin(radians)).toFloat(),
            )

            drawCircle(color = Color(0xFF2E2E2E), radius = 9.dp.toPx(), center = pivot)
            drawCircle(color = Color(0xFF585858), radius = 4.dp.toPx(), center = pivot)
            drawLine(
                color = Color(0xFFBDBDBD),
                start = pivot,
                end = end,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = Color(0xFFE0E0E0), radius = 5.dp.toPx(), center = end)
        }
    }
}

@Composable
private fun CompactArt(
    artworkUri: String?,
    albumTitle: String?,
    cornerRadius: Int,
    fit: Boolean,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    var aspect by remember(artworkUri) { mutableFloatStateOf(1f) }
    Box(
        modifier = modifier
            .fillMaxWidth(0.45f)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .aspectRatio(if (fit) aspect else 1f)
                .then(coverModifier),
            shape = RoundedCornerShape(cornerRadius.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
        ) {
            ArtContent(
                artworkUri = artworkUri,
                albumTitle = albumTitle,
                modifier = Modifier.fillMaxSize(),
                onAspect = { aspect = it },
            )
        }
    }
}

@Composable
private fun ArtContent(
    artworkUri: String?,
    albumTitle: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    onAspect: (Float) -> Unit = {},
) {
    Box(
        modifier = modifier.background(Color(0xFF121212)),
        contentAlignment = Alignment.Center,
    ) {
        if (artworkUri != null) {
            SubcomposeAsyncImage(
                model = artworkUri,
                contentDescription = albumTitle,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { success -> aspectOf(success.painter.intrinsicSize)?.let(onAspect) },
                // Placeholder shown while a large cover decodes.
                loading = { PlayerArtPlaceholder() },
                error = { PlayerArtPlaceholder() },
            )
        } else {
            PlayerArtPlaceholder()
        }
    }
}

internal fun aspectOf(size: Size): Float? {
    if (size.isUnspecified || size.width <= 0f || size.height <= 0f) return null
    return size.width / size.height
}

/** Placeholder with no MaterialTheme dependency, for the player's dark background. */
@Composable
private fun PlayerArtPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1E1E1E)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_music),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.3f),
            modifier = Modifier.fillMaxSize(0.35f),
        )
    }
}
