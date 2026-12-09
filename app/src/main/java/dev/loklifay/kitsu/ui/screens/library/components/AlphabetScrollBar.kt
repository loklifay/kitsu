package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.loklifay.kitsu.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val BUBBLE_SIZE = 44.dp

/** What a grid leaves free at its end while the rail is shown, so no cell lies under the letters. */
val ALPHABET_RAIL_WIDTH = 28.dp
private val BUBBLE_GAP = 12.dp
private val LETTER_SIZE = 9.sp
private val LETTER_SIZE_ACTIVE = 12.sp
private const val TAP_BUBBLE_LINGER_MS = 700L

/** Smallest row a letter still reads in, as a multiple of its own size. */
private const val ROW_HEIGHT_FACTOR = 1.45f

/**
 * What the bar does when there are more first letters than rows fit;
 * a mixed Latin/Cyrillic/CJK library reaches hundreds.
 */
enum class AlphabetBarMode {
    /** Shows a window of letters, centred on where the list actually is and sliding along with it. */
    SCROLL,

    /** Keeps every letter reachable at a glance: neighbours share a row and the first one stands in. */
    GROUPED,
    ;

    companion object {
        fun fromKey(key: String): AlphabetBarMode = if (key == GROUPED_KEY) GROUPED else SCROLL

        const val SCROLL_KEY = "scroll"
        const val GROUPED_KEY = "grouped"
    }
}

/**
 * The slice of the letter list the bar spans right now, over [heightPx] pixels.
 * Both modes reduce to it, so the hit test and the row positions share one computation.
 */
private data class BarSpan(val start: Int, val size: Int, val heightPx: Int) {
    val rowHeightPx: Float get() = if (size > 0) heightPx.toFloat() / size else 0f

    fun indexAt(y: Float): Int = if (heightPx > 0) start + ((y / heightPx) * size).toInt() else start

    fun centerY(index: Int): Float = (index - start + 0.5f) * rowHeightPx
}

/**
 * @param currentLetter where the list stands; read inside the bar, so scrolling recomposes only it
 */
@Composable
fun AlphabetScrollBar(
    onLetterSelect: (Char) -> Unit,
    modifier: Modifier = Modifier,
    availableLetters: Set<Char> = emptySet(),
    mode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    currentLetter: () -> Char? = { null },
    /** A finger reached another letter: the detent the rail gives, since the finger hides the letter. */
    onLetterChange: () -> Unit = {},
) {
    val letters = remember(availableLetters) {
        if (availableLetters.isEmpty()) {
            listOf('#') + ('A'..'Z').toList()
        } else {
            val sorted = mutableListOf<Char>()
            val hasDigitOrSpecial = availableLetters.any { !it.isLetter() }
            if (hasDigitOrSpecial) sorted.add('#')

            for (c in 'A'..'Z') {
                if (c in availableLetters) sorted.add(c)
            }
            for (c in 'А'..'Я') {
                if (c in availableLetters) sorted.add(c)
            }
            val covered = sorted.toSet() + setOf('#')
            availableLetters.filter { it.isLetter() && it !in covered }
                .sorted()
                .forEach { sorted.add(it) }

            sorted
        }
    }

    var selectedIndex by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var tapVisible by remember { mutableStateOf(false) }
    var barHeight by remember { mutableIntStateOf(0) }
    // Where the drag started, in bar pixels and in letters: the finger is mapped from that anchor
    // rather than accumulated, so the window sliding under it cannot drift the selection.
    var dragAnchorY by remember { mutableFloatStateOf(0f) }
    var dragAnchorIndex by remember { mutableIntStateOf(0) }
    var dragWindowStart by remember { mutableIntStateOf(0) }
    val bubbleVisible = dragging || tapVisible

    val rowMinPx = with(LocalDensity.current) { LETTER_SIZE.toPx() } * ROW_HEIGHT_FACTOR
    val capacity = if (barHeight <= 0) letters.size else (barHeight / rowMinPx).toInt()
    val windowSize = capacity.coerceIn(1, letters.size.coerceAtLeast(1))

    // Where the bar points when no finger is on it: the letter the library is actually showing.
    val listIndex = currentLetter()?.let { letters.indexOf(it) }?.coerceAtLeast(0) ?: 0
    val activeIndex = if (bubbleVisible) selectedIndex else listIndex
    val maxWindowStart = (letters.size - windowSize).coerceAtLeast(0)

    val span = when (mode) {
        AlphabetBarMode.GROUPED -> BarSpan(0, letters.size, barHeight)

        AlphabetBarMode.SCROLL -> {
            val start = if (dragging) {
                dragWindowStart
            } else {
                (activeIndex - windowSize / 2).coerceIn(0, maxWindowStart)
            }
            BarSpan(start, windowSize, barHeight)
        }
    }

    // The gestures must not read the span captured when they were installed: it slides under the
    // finger, and in GROUPED mode it changes with every library rescan.
    val liveSpan = rememberUpdatedState(span)
    val liveLetters = rememberUpdatedState(letters)
    val currentOnLetterChange by rememberUpdatedState(onLetterChange)
    val railLabel = stringResource(R.string.alphabet_rail)

    fun select(index: Int, force: Boolean) {
        val all = liveLetters.value
        if (all.isEmpty()) return
        val clamped = index.coerceIn(0, all.lastIndex)
        if (force || clamped != selectedIndex) {
            if (clamped != selectedIndex) currentOnLetterChange()
            selectedIndex = clamped
            onLetterSelect(all[clamped])
        }
    }

    // A tap has no release gesture to hide on, so its bubble fades out on its own.
    LaunchedEffect(tapVisible, selectedIndex) {
        if (!tapVisible) return@LaunchedEffect
        delay(TAP_BUBBLE_LINGER_MS)
        tapVisible = false
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(ALPHABET_RAIL_WIDTH)
            .onSizeChanged { barHeight = it.height }
            // TalkBack cannot aim at a 9 sp letter, so the rail reads as a slider over the letters.
            .semantics {
                contentDescription = railLabel
                stateDescription = letters.getOrNull(activeIndex)?.toString().orEmpty()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = activeIndex.toFloat(),
                    range = 0f..letters.lastIndex.coerceAtLeast(0).toFloat(),
                    steps = (letters.size - 2).coerceAtLeast(0),
                )
                setProgress { target ->
                    select(target.roundToInt(), force = true)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    tapVisible = true
                    select(liveSpan.value.indexAt(offset.y), force = true)
                }
            }
            .pointerInput(mode) {
                detectDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        tapVisible = false
                        val current = liveSpan.value
                        dragWindowStart = current.start
                        dragAnchorY = offset.y
                        dragAnchorIndex = current.indexAt(offset.y)
                        select(dragAnchorIndex, force = true)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onDrag = { change, _ ->
                        change.consume()
                        val current = liveSpan.value
                        if (mode == AlphabetBarMode.GROUPED) {
                            select(current.indexAt(change.position.y), force = false)
                            return@detectDragGestures
                        }
                        // Rows count from where the finger landed; the window trails only once the selection
                        // would leave it, which pins the letter under the fingertip.
                        if (current.rowHeightPx <= 0f) return@detectDragGestures
                        val travelled = ((change.position.y - dragAnchorY) / current.rowHeightPx).toInt()
                        val index = (dragAnchorIndex + travelled).coerceIn(0, liveLetters.value.lastIndex)
                        dragWindowStart = dragWindowStart
                            .coerceAtMost(index)
                            .coerceAtLeast(index - current.size + 1)
                            .coerceIn(0, (liveLetters.value.size - current.size).coerceAtLeast(0))
                        select(index, force = false)
                    },
                )
            },
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            when (mode) {
                AlphabetBarMode.GROUPED -> {
                    val step = ((letters.size + windowSize - 1) / windowSize).coerceAtLeast(1)
                    for (start in letters.indices step step) {
                        val end = minOf(start + step - 1, letters.lastIndex)
                        LetterRow(
                            letter = letters[start],
                            active = activeIndex in start..end,
                            weight = (end - start + 1).toFloat(),
                        )
                    }
                }

                AlphabetBarMode.SCROLL -> {
                    for (index in span.start until minOf(span.start + span.size, letters.size)) {
                        LetterRow(
                            letter = letters[index],
                            active = index == activeIndex,
                            weight = 1f,
                        )
                    }
                }
            }
        }

        // The bubble is centred in the bar, so its offset runs from the bar's centre to the selected row's centre.
        val bubbleY by animateFloatAsState(
            targetValue = span.centerY(selectedIndex) - barHeight / 2f,
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            label = "alphabet_bubble_y",
        )
        val bubbleX = -(ALPHABET_RAIL_WIDTH / 2 + BUBBLE_GAP + BUBBLE_SIZE / 2)

        AnimatedVisibility(
            // Offset outside the transition on purpose: inside it, the scale would grow from the
            // bar's centre instead of from the bubble's own position.
            visible = bubbleVisible,
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(x = bubbleX.roundToPx(), y = bubbleY.roundToInt()) },
            enter = fadeIn() + scaleIn(initialScale = 0.7f),
            exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(
                modifier = Modifier
                    .size(BUBBLE_SIZE)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letters.getOrNull(selectedIndex)?.toString().orEmpty(),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.LetterRow(letter: Char, active: Boolean, weight: Float) {
    Box(
        modifier = Modifier
            .weight(weight)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter.toString(),
            fontSize = if (active) LETTER_SIZE_ACTIVE else LETTER_SIZE,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            },
        )
    }
}
