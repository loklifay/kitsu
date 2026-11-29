package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.LocalPlayingTrackAccent
import dev.loklifay.kitsu.ui.LocalTrackCoverSize
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.pinnedLine
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.trackCoverIconSize
import dev.loklifay.kitsu.util.formatDuration

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** What the row is called; an album under a work header names a movement instead. */
    title: String = track.title,
    onLongClick: () -> Unit = {},
    /** Null drops the "more" button: a row in a picker has nothing behind it. */
    onMoreClick: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    showTrackNumber: Boolean = false,
    showDuration: Boolean = true,
    coverSize: Dp = LocalTrackCoverSize.current,
    /** Read while drawing, so the position ticking does not recompose the row. */
    playbackProgress: (() -> Float)? = null,
    /** How far a track that is not playing was listened to; see [resumeFraction]. */
    resumeProgress: Float? = null,
    isHighlighted: Boolean = false,
    /** Sits before the duration: a play count, a badge. */
    trailing: (@Composable () -> Unit)? = null,
    /** What a tap and a long press do, for TalkBack; null keeps its generic wording. */
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    /** A search query whose words are marked in the title. */
    titleHighlight: String? = null,
) {
    val highlightColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
        } else {
            Color.Transparent
        },
        animationSpec = currentMotion().spec(tween(durationMillis = if (isHighlighted) 200 else 600)),
        label = "track_highlight",
    )

    // Only the playing row subscribes to the accent, so a new cover's colour recomposes one row.
    val playingAccent = if (isPlaying) LocalPlayingTrackAccent.current else null
    val playingColor = playingAccent ?: MaterialTheme.colorScheme.primary
    // A selection outranks the playing tint.
    val rowColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.secondaryContainer
            playingAccent != null -> playingAccent.copy(alpha = PLAYING_ROW_ALPHA)
            else -> Color.Transparent
        },
        label = "track_row",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(highlightColor)
            .drawBehind {
                if (rowColor.alpha == 0f) return@drawBehind
                val inset = PLAYING_ROW_INSET.toPx()
                drawRoundRect(
                    color = rowColor,
                    topLeft = Offset(inset, 0f),
                    size = Size(size.width - inset * 2, size.height),
                    cornerRadius = CornerRadius(PLAYING_ROW_RADIUS.toPx()),
                )
            }
            .combinedClickable(
                onClickLabel = onClickLabel,
                onLongClickLabel = onLongClickLabel,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .semantics { selected = isSelected },
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showTrackNumber && track.trackNumber != null) {
                    Text(
                        text = "${track.trackNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isPlaying) playingColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(28.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(coverSize)
                        .clip(RoundedCornerShape(KitsuRadius.S)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (track.artworkUri != null) {
                        AsyncImage(
                            model = track.artworkUri,
                            contentDescription = track.album,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(coverSize),
                        )
                    } else {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_music),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(trackCoverIconSize(coverSize)),
                        )
                    }
                    SelectionCheck(selected = isSelected, checkSize = coverSize * SELECTION_CHECK_SHARE)
                }

                Spacer(modifier = Modifier.width(12.dp))

                val titleStyle = MaterialTheme.typography.bodyLarge
                val subtitleStyle = MaterialTheme.typography.bodySmall
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = matchedText(title, titleHighlight),
                        style = titleStyle,
                        color = if (isPlaying) playingColor else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (playingAccent != null) FontWeight.Bold else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.pinnedLine(titleStyle),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // A track cut out of a disc image: its file is shared, so its menu is shorter.
                        if (track.cue != null) {
                            Icon(
                                imageVector = lucide(Lucide.drawable.lucide_ic_disc_3),
                                contentDescription = stringResource(R.string.file_info_cue_track),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(CUE_BADGE_SIZE),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = buildString {
                                append(artistLabel(track.artist))
                                if (track.album != null) {
                                    append(" • ")
                                    append(track.album)
                                }
                            },
                            style = subtitleStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.pinnedLine(subtitleStyle),
                        )
                    }
                }

                if (trailing != null) {
                    trailing()
                    Spacer(modifier = Modifier.width(8.dp))
                }

                if (showDuration) {
                    Text(
                        text = track.duration.formatDuration(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }

                if (onMoreClick != null) {
                    IconButton(onClick = onMoreClick) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                            contentDescription = stringResource(R.string.action_more),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Live position for the playing track; for the rest, where they were left unfinished.
            val liveProgress = playbackProgress?.takeIf { isPlaying }
            if (liveProgress != null || resumeProgress != null) {
                LinearProgressIndicator(
                    progress = liveProgress ?: { resumeProgress ?: 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .padding(horizontal = 16.dp),
                    color = if (isPlaying) {
                        playingColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = RESUME_BAR_ALPHA)
                    },
                    // A resume mark shows only what was heard: a full-width rail on every
                    // half-finished row would read as a divider.
                    trackColor = if (isPlaying) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                )
            }
        }
    }
}

/** How far into a track the listener stopped, or null when it was never left unfinished. */
fun Map<Long, Long>.resumeFraction(track: Track): Float? {
    val saved = this[track.id] ?: return null
    if (track.duration <= 0L) return null
    return (saved.toFloat() / track.duration).coerceIn(0f, 1f)
}

private const val RESUME_BAR_ALPHA = 0.5f

/** The queue's current-row tint, so the playing track reads the same in every list. */
private const val PLAYING_ROW_ALPHA = 0.12f
private val PLAYING_ROW_INSET = 8.dp
private val PLAYING_ROW_RADIUS = KitsuRadius.L
private const val SELECTION_CHECK_SHARE = 0.5f
private val CUE_BADGE_SIZE = 12.dp
