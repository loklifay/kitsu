package dev.loklifay.kitsu.ui.components.miniplayer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Its buttons are the activity's [android.app.RemoteAction]s, so nothing here is tappable. */
@Composable
fun PipPlayerContent(
    track: Track?,
    modifier: Modifier = Modifier,
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (track?.artworkUri != null) {
            AsyncImage(
                model = track.artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_music),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxSize(0.3f),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = track?.title.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artistLabel(track?.artist),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        PipProgress(
            positionFlow = playerViewModel.positionMs,
            durationFlow = playerViewModel.uiState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Reads the position in the draw phase, so ticks repaint only the line. */
@Composable
private fun PipProgress(
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<PlaybackState>,
    modifier: Modifier = Modifier,
) {
    val position = positionFlow.collectAsStateWithLifecycle()
    val durationMs by remember(durationFlow) { durationFlow.map { it.durationMs }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(0L)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(PROGRESS_HEIGHT),
    ) {
        val fraction = if (durationMs > 0) (position.value.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        drawRect(Color.White.copy(alpha = TRACK_ALPHA))
        drawRect(Color.White, size = Size(size.width * fraction, size.height))
    }
}

private val PROGRESS_HEIGHT = 2.dp
private const val TRACK_ALPHA = 0.25f
