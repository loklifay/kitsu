package dev.loklifay.kitsu.ui.screens.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.LyricsWord
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.LyricsAlignment
import dev.loklifay.kitsu.ui.viewmodels.LyricsDisplay
import dev.loklifay.kitsu.ui.viewmodels.LyricsSource
import kotlinx.coroutines.flow.StateFlow

/**
 * Follows playback until a drag stops it for [RESUME_FOLLOW_MS]. Only timed lines are seek targets.
 * [baseColor] is white in the player, the theme's elsewhere.
 */
@Composable
fun SyncedLyricsDisplay(
    lines: List<LyricsLine>,
    currentLineIndex: Int,
    accentColor: Color,
    baseColor: Color,
    display: LyricsDisplay,
    onLineClick: (LyricsLine) -> Unit,
    modifier: Modifier = Modifier,
    onLineLongClick: ((index: Int) -> Unit)? = null,
    /** Present only for enhanced LRC. */
    positionFlow: StateFlow<Long>? = null,
    /** Added to the position before comparing with word times, as the line lookup does. */
    offsetMs: Long = 0L,
) {
    val listState = rememberLazyListState()
    val motion = currentMotion()
    val timed = remember(lines) { lines.isTimed() }
    val follow = remember { LyricsFollow(RESUME_FOLLOW_MS) }
    val following = follow.following
    val dragged by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(listState) {
        follow.watch(snapshotFlow { ListActivity(dragged = dragged, scrolling = listState.isScrollInProgress) })
    }

    // +1 for the top spacer; the line settles a third of the way down the viewport.
    LaunchedEffect(currentLineIndex, following) {
        if (!following || currentLineIndex < 0) return@LaunchedEffect
        val offset = -listState.layoutInfo.viewportSize.height / CURRENT_LINE_VIEWPORT_SHARE
        if (motion.decorates) {
            listState.animateScrollToItem(index = currentLineIndex + 1, scrollOffset = offset)
        } else {
            listState.scrollToItem(index = currentLineIndex + 1, scrollOffset = offset)
        }
    }

    val scale = display.textSizePercent / PERCENT
    val textAlign = if (display.alignment == LyricsAlignment.START) TextAlign.Start else TextAlign.Center
    val alignStart = display.alignment == LyricsAlignment.START
    val lineAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally
    val seekLabel = stringResource(R.string.lyrics_seek_to_line)
    val markLabel = stringResource(R.string.lyrics_mark_line_now)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "top_spacer", contentType = LYRICS_SPACER) { Spacer(modifier = Modifier.height(TOP_SPACE)) }

            // The index alone is no identity: a new track would reuse the old nodes and animateColorAsState
            // would animate from the previous line's colour.
            itemsIndexed(
                items = lines,
                key = { index, line -> "$index:${line.timestampMs}:${line.text}" },
                contentType = { _, _ -> LYRICS_LINE },
            ) { index, line ->
                val isCurrentLine = index == currentLineIndex
                val isPastLine = index < currentLineIndex

                val textColor by animateColorAsState(
                    targetValue = when {
                        isCurrentLine -> accentColor
                        isPastLine -> baseColor.copy(alpha = PAST_ALPHA)
                        else -> baseColor.copy(alpha = UPCOMING_ALPHA)
                    },
                    animationSpec = motion.spec(tween(COLOR_FADE_MS)),
                    label = "lyrics_color",
                )

                val lineStyle = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = (if (isCurrentLine) CURRENT_LINE_SP else OTHER_LINE_SP).sp * scale,
                    fontWeight = if (isCurrentLine) FontWeight.Bold else FontWeight.Normal,
                    lineHeight = LINE_HEIGHT_SP.sp * scale,
                )
                val secondaryStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = SECONDARY_LINE_SP.sp * scale,
                    lineHeight = SECONDARY_LINE_HEIGHT_SP.sp * scale,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (timed) {
                                Modifier.combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = seekLabel,
                                    onLongClickLabel = markLabel.takeIf { onLineLongClick != null },
                                    onLongClick = onLineLongClick?.let { hold ->
                                        {
                                            follow.resume()
                                            hold(index)
                                        }
                                    },
                                ) {
                                    follow.resume()
                                    onLineClick(line)
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = lineAlignment,
                ) {
                    val words = line.words
                    if (isCurrentLine && !words.isNullOrEmpty() && positionFlow != null) {
                        KaraokeLine(
                            words = words,
                            positionFlow = positionFlow,
                            offsetMs = offsetMs,
                            style = lineStyle,
                            textAlign = textAlign,
                            sungColor = accentColor,
                            pendingColor = baseColor.copy(alpha = KARAOKE_PENDING_ALPHA),
                        )
                    } else {
                        Text(
                            text = line.text,
                            style = lineStyle,
                            color = textColor,
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    listOfNotNull(line.romanization, line.translation).forEach { secondary ->
                        Text(
                            text = secondary,
                            style = secondaryStyle,
                            color = textColor.copy(alpha = textColor.alpha * SECONDARY_ALPHA),
                            textAlign = textAlign,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                        )
                    }
                }
            }

            item(key = "bottom_spacer", contentType = LYRICS_SPACER) {
                Spacer(modifier = Modifier.height(BOTTOM_SPACE))
            }
        }

        // Derived, so scrolling re-reads the layout without recomposing the lines.
        val currentLineOnScreen by remember(currentLineIndex) {
            derivedStateOf {
                val info = listState.layoutInfo
                info.visibleItemsInfo.any { item ->
                    item.index == currentLineIndex + 1 &&
                        item.offset >= info.viewportStartOffset &&
                        item.offset + item.size <= info.viewportEndOffset
                }
            }
        }
        AnimatedVisibility(
            visible = !following && timed && currentLineIndex >= 0 && !currentLineOnScreen,
            enter = motion.enter(fadeIn()),
            exit = motion.exit(fadeOut()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        ) {
            BackToCurrentLinePill(accentColor = accentColor, onClick = follow::resume)
        }
    }
}

@Composable
private fun BackToCurrentLinePill(accentColor: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(accentColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_scan_line),
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.lyrics_back_to_current),
            style = MaterialTheme.typography.labelLarge,
            color = Color.Black,
        )
    }
}

/** A leaf on purpose: the position ticks about four times a second, so collecting it here spares the list. */
@Composable
private fun KaraokeLine(
    words: List<LyricsWord>,
    positionFlow: StateFlow<Long>,
    offsetMs: Long,
    style: TextStyle,
    textAlign: TextAlign,
    sungColor: Color,
    pendingColor: Color,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()

    val text = buildAnnotatedString {
        words.forEachIndexed { index, word ->
            if (index > 0) append(" ")
            withStyle(SpanStyle(color = if (positionMs + offsetMs >= word.timestampMs) sungColor else pendingColor)) {
                append(word.text)
            }
        }
    }

    Text(
        text = text,
        style = style,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun LyricsSourcePill(source: LyricsSource, color: Color, modifier: Modifier = Modifier) {
    val (icon, label) = when (source) {
        LyricsSource.NONE -> return
        LyricsSource.LOCAL_FILE -> Lucide.drawable.lucide_ic_file_text to R.string.lyrics_source_file
        LyricsSource.EMBEDDED -> Lucide.drawable.lucide_ic_tag to R.string.lyrics_source_tags
        LyricsSource.ONLINE -> Lucide.drawable.lucide_ic_globe to R.string.lyrics_source_lrclib
        LyricsSource.USER -> Lucide.drawable.lucide_ic_pencil_line to R.string.lyrics_source_user
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = PILL_ALPHA))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = lucide(icon), contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(label), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

private const val PERCENT = 100f
private const val CURRENT_LINE_SP = 24
private const val OTHER_LINE_SP = 20
private const val LINE_HEIGHT_SP = 32
private const val SECONDARY_LINE_SP = 16
private const val SECONDARY_LINE_HEIGHT_SP = 22
private const val SECONDARY_ALPHA = 0.7f
private const val LYRICS_LINE = "lyrics_line"
private const val LYRICS_SPACER = "lyrics_spacer"
private const val CURRENT_LINE_VIEWPORT_SHARE = 3
private const val RESUME_FOLLOW_MS = 3_000L
private const val COLOR_FADE_MS = 300
private const val PAST_ALPHA = 0.35f
private const val UPCOMING_ALPHA = 0.6f
private const val KARAOKE_PENDING_ALPHA = 0.45f
private const val PILL_ALPHA = 0.14f
private val TOP_SPACE = 100.dp
private val BOTTOM_SPACE = 200.dp
