package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.theme.LocalLargeControls
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion

@Composable
fun PlayerControls(
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onRestart: () -> Unit,
    onNext: () -> Unit,
    onSeekForward: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    onSeekBack: () -> Unit = {},
    tapSeek: TapSeek? = null,
    failed: Boolean = false,
    filledPlayButton: Boolean = false,
) {
    val largeControls = LocalLargeControls.current
    val smallIconSize = if (largeControls) 36.dp else 28.dp
    val mediumIconSize = if (largeControls) 52.dp else 40.dp
    val playButtonSize = if (largeControls) 80.dp else 64.dp
    val playIconSize = if (largeControls) 60.dp else 48.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val onState = stringResource(R.string.state_on)
        val offState = stringResource(R.string.state_off)

        ControlButton(
            onClick = onToggleShuffle,
            size = smallIconSize,
            role = Role.Switch,
            // The name stays fixed and only the state changes, so TalkBack announces the switch, not the whole button.
            modifier = Modifier.semantics {
                stateDescription = if (shuffleEnabled) onState else offState
            },
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_shuffle),
                contentDescription = stringResource(R.string.player_shuffle),
                tint = if (shuffleEnabled) Color.White else Color.White.copy(alpha = 0.4f),
                modifier = Modifier.size(smallIconSize),
            )
        }

        if (tapSeek == null) {
            ControlButton(
                onClick = onPrevious,
                size = mediumIconSize,
                onLongClick = onRestart,
            ) {
                Icon(
                    imageVector = lucideFilled(Lucide.drawable.lucide_ic_skip_back),
                    contentDescription = stringResource(R.string.player_previous),
                    tint = Color.White,
                    modifier = Modifier.size(mediumIconSize),
                )
            }
        } else {
            ControlButton(
                onClick = onSeekBack,
                size = mediumIconSize,
                onLongClick = onPrevious,
                onLongClickLabel = stringResource(R.string.player_previous),
            ) {
                SeekGlyph(
                    seconds = tapSeek.backSeconds,
                    forward = false,
                    size = mediumIconSize,
                    contentDescription = stringResource(R.string.player_seek_back_by, tapSeek.backSeconds),
                )
            }
        }

        val statusText = when {
            failed -> stringResource(R.string.player_status_error)
            else -> null
        }
        Box(contentAlignment = Alignment.Center) {
            ControlButton(
                onClick = onPlayPause,
                size = playButtonSize,
                modifier = Modifier
                    .semantics { statusText?.let { stateDescription = it } }
                    .then(if (filledPlayButton) Modifier.background(Color.White, CircleShape) else Modifier),
            ) {
                Crossfade(
                    targetState = isPlaying,
                    animationSpec = tween(if (currentMotion() == MotionLevel.OFF) 0 else PLAY_PAUSE_FADE_MS),
                    label = "play_pause_crossfade",
                ) { playing ->
                    Icon(
                        imageVector = if (playing) {
                            lucideFilled(Lucide.drawable.lucide_ic_pause)
                        } else {
                            lucideFilled(Lucide.drawable.lucide_ic_play)
                        },
                        contentDescription = if (playing) {
                            stringResource(R.string.player_pause)
                        } else {
                            stringResource(R.string.player_play)
                        },
                        tint = if (filledPlayButton) Color.Black else Color.White,
                        modifier = Modifier.size(
                            if (filledPlayButton) playIconSize * FILLED_ICON_SHARE else playIconSize,
                        ),
                    )
                }
            }
            if (failed) {
                Icon(
                    imageVector = lucideFilled(Lucide.drawable.lucide_ic_circle_alert),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(ERROR_MARK_SIZE),
                )
            }
        }

        if (tapSeek == null) {
            ControlButton(
                onClick = onNext,
                size = mediumIconSize,
                onLongClick = onSeekForward,
            ) {
                Icon(
                    imageVector = lucideFilled(Lucide.drawable.lucide_ic_skip_forward),
                    contentDescription = stringResource(R.string.player_next),
                    tint = Color.White,
                    modifier = Modifier.size(mediumIconSize),
                )
            }
        } else {
            ControlButton(
                onClick = onSeekForward,
                size = mediumIconSize,
                onLongClick = onNext,
                onLongClickLabel = stringResource(R.string.player_next),
            ) {
                SeekGlyph(
                    seconds = tapSeek.forwardSeconds,
                    forward = true,
                    size = mediumIconSize,
                    contentDescription = stringResource(R.string.player_seek_forward_by, tapSeek.forwardSeconds),
                )
            }
        }

        val repeatState = when (repeatMode) {
            RepeatMode.OFF -> offState
            RepeatMode.ALL -> stringResource(R.string.state_repeat_all)
            RepeatMode.ONE -> stringResource(R.string.state_repeat_one)
        }

        ControlButton(
            onClick = onCycleRepeat,
            size = smallIconSize,
            modifier = Modifier.semantics { stateDescription = repeatState },
        ) {
            Icon(
                imageVector = when (repeatMode) {
                    RepeatMode.OFF -> lucide(Lucide.drawable.lucide_ic_repeat)
                    RepeatMode.ALL -> lucide(Lucide.drawable.lucide_ic_repeat)
                    RepeatMode.ONE -> lucide(Lucide.drawable.lucide_ic_repeat_1)
                },
                contentDescription = stringResource(R.string.player_repeat),
                tint = when (repeatMode) {
                    RepeatMode.OFF -> Color.White.copy(alpha = 0.4f)
                    else -> Color.White
                },
                modifier = Modifier.size(smallIconSize),
            )
        }
    }
}

/** ⏮/⏭ seek by these seconds on a tap and change the track on a hold. */
@Immutable
data class TapSeek(val backSeconds: Int, val forwardSeconds: Int)

@Composable
private fun SeekGlyph(seconds: Int, forward: Boolean, size: Dp, contentDescription: String) {
    Box(
        modifier = Modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(size)
                .graphicsLayer { scaleX = if (forward) -1f else 1f },
        )
        Text(
            text = seconds.toString(),
            color = Color.White,
            fontSize = with(LocalDensity.current) { (size * SEEK_DIGITS_SHARE).toSp() },
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

private const val PLAY_PAUSE_FADE_MS = 200
private const val SEEK_DIGITS_SHARE = 0.3f
private const val FILLED_ICON_SHARE = 0.6f
private val ERROR_MARK_SIZE = 18.dp
