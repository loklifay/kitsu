package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val VISIBLE_ITEMS = 5
private val ITEM_HEIGHT = 44.dp
private val DIALOG_WHEEL_WIDTH = 88.dp
private val PRESET_HEIGHT = 36.dp
private const val DECIMAL_SEPARATORS = ".,"

/**
 * The centre row can be tapped to type a value. A plain wheel is padded with blank rows so its ends reach the centre;
 * a [cyclic] one repeats [values] far enough that no finger reaches an end.
 */
@Composable
fun NumberWheel(
    values: List<Int>,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onTick: () -> Unit = {},
    format: (Int) -> String = { it.toString().padStart(2, '0') },
    /** Reads a typed value written the way [format] shows it; null types whole numbers only. */
    parse: ((String) -> Int?)? = null,
    cyclic: Boolean = false,
) {
    // A wheel with nothing to scroll is a caller bug; it must not crash the screen.
    if (values.isEmpty()) return

    val itemHeightPx = with(LocalDensity.current) { ITEM_HEIGHT.roundToPx() }
    val rows = remember(values, cyclic) { WheelRows(values, cyclic, VISIBLE_ITEMS / 2) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = rows.firstVisibleFor(rows.initialRow(value)))
    val scope = rememberCoroutineScope()
    val reportValue by rememberUpdatedState(onValueChange)
    val reportTick by rememberUpdatedState(onTick)
    var editing by remember { mutableStateOf(false) }
    // While the wheel runs to a value set from outside, the rows it passes are not choices.
    var following by remember { mutableStateOf(false) }

    val centeredRow by remember(rows) {
        derivedStateOf {
            val rounded = if (listState.firstVisibleItemScrollOffset * 2 >= itemHeightPx) 1 else 0
            rows.centeredRow(listState.firstVisibleItemIndex + rounded)
        }
    }

    LaunchedEffect(centeredRow, following) {
        val centered = rows.valueAt(centeredRow)
        if (!following && centered != value) {
            reportTick()
            reportValue(centered)
        }
    }

    // A value set from outside (keypad, preset) rewinds the wheel, but never while a finger is on it.
    LaunchedEffect(value) {
        val target = rows.nearestRow(value, centeredRow) ?: return@LaunchedEffect
        if (target != centeredRow && !listState.isScrollInProgress) {
            following = true
            try {
                listState.animateScrollToItem(rows.firstVisibleFor(target))
            } finally {
                following = false
            }
        }
    }

    Box(
        modifier = modifier.height(ITEM_HEIGHT * VISIBLE_ITEMS),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ITEM_HEIGHT)
                .clip(RoundedCornerShape(KitsuRadius.TILE))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(KeepLeftoverScroll),
            flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Center),
            userScrollEnabled = !editing,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(rows.blanks) { Spacer(modifier = Modifier.height(ITEM_HEIGHT)) }
            items(rows.count, key = if (cyclic) null else values::get) { row ->
                WheelRow(
                    text = format(rows.valueAt(row)),
                    distance = abs(row - centeredRow),
                    onClick = {
                        if (row == centeredRow) {
                            editing = true
                        } else {
                            scope.launch { listState.animateScrollToItem(rows.firstVisibleFor(row)) }
                        }
                    },
                )
            }
            items(rows.blanks) { Spacer(modifier = Modifier.height(ITEM_HEIGHT)) }
        }

        if (editing) {
            WheelKeypadEntry(
                initialText = if (parse != null) format(value) else value.toString(),
                maxLength = values.maxOf { if (parse != null) format(it).length else it.toString().length },
                parse = parse ?: String::toIntOrNull,
                allowsDecimal = parse != null,
                onCommit = { typed ->
                    values.minByOrNull { abs(it - typed) }?.let(onValueChange)
                    editing = false
                },
                onCancel = { editing = false },
            )
        }
    }
}

/**
 * A plain wheel puts [blanks] empty rows before `values[row]`;
 * a cyclic one has none and repeats the values [CYCLIC_REPEATS] times.
 */
internal class WheelRows(private val values: List<Int>, private val cyclic: Boolean, private val padCount: Int) {
    val blanks = if (cyclic) 0 else padCount
    val count = if (cyclic) values.size * CYCLIC_REPEATS else values.size

    fun valueAt(row: Int): Int = values[row.mod(values.size)]

    fun centeredRow(firstVisibleItem: Int): Int = (firstVisibleItem + padCount - blanks).coerceIn(0, count - 1)

    fun firstVisibleFor(row: Int): Int = row + blanks - padCount

    /** A cyclic wheel starts halfway through its repeats so it can turn far either way. */
    fun initialRow(value: Int): Int {
        val index = values.indexOf(value).coerceAtLeast(0)
        return if (cyclic) values.size * (CYCLIC_REPEATS / 2) + index else index
    }

    /** The row showing [value] nearest [fromRow]; a cyclic wheel turns the short way. */
    fun nearestRow(value: Int, fromRow: Int): Int? {
        val index = values.indexOf(value).takeIf { it >= 0 } ?: return null
        if (!cyclic) return index
        val lapStart = fromRow - fromRow.mod(values.size) + index
        return listOf(lapStart - values.size, lapStart, lapStart + values.size)
            .filter { it in 0..<count }
            .minBy { abs(it - fromRow) }
    }

    private companion object {
        const val CYCLIC_REPEATS = 1000
    }
}

private object KeepLeftoverScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** [NumberWheel] in a confirm dialog, for rarely picked values. [presets] become one-tap values under the wheel. */
@Composable
fun NumberWheelDialog(
    title: String,
    values: List<Int>,
    initialValue: Int,
    confirmText: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    unitLabel: String? = null,
    onTick: () -> Unit = {},
    format: (Int) -> String = { it.toString() },
    parse: ((String) -> Int?)? = null,
    presets: List<Int> = emptyList(),
    presetFormat: (Int) -> String = format,
) {
    var pending by remember { mutableIntStateOf(initialValue) }

    KitsuDialog(
        onDismiss = onDismiss,
        title = title,
        confirm = DialogAction(confirmText) { onConfirm(pending) },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NumberWheel(
                values = values,
                value = pending,
                onValueChange = { pending = it },
                modifier = Modifier.width(DIALOG_WHEEL_WIDTH),
                onTick = onTick,
                format = format,
                parse = parse,
            )
            if (unitLabel != null) {
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (presets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            PresetRow(presets = presets, selected = pending, label = presetFormat, onSelect = { pending = it })
        }
    }
}

@Composable
fun <T> PresetRow(
    presets: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        presets.forEach { preset ->
            val isSelected = preset == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(PRESET_HEIGHT)
                    .clip(CircleShape)
                    .background(if (isSelected) scheme.primary else scheme.surfaceContainerHigh)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(preset) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(preset),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) scheme.onPrimary else scheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WheelRow(text: String, distance: Int, onClick: () -> Unit) {
    val isSelected = distance == 0
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ITEM_HEIGHT)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = if (isSelected) {
                MaterialTheme.typography.headlineMedium
            } else {
                MaterialTheme.typography.titleLarge
            },
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (distance == 1) 0.55f else 0.25f)
            },
        )
    }
}

/** Laid over the wheel's centre row so the neighbouring values stay in view. */
@Composable
private fun WheelKeypadEntry(
    initialText: String,
    maxLength: Int,
    parse: (String) -> Int?,
    allowsDecimal: Boolean,
    onCommit: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val text = rememberTextFieldState(initialText)
    var hadFocus by remember { mutableStateOf(false) }

    val commit = {
        val typed = parse(text.text.toString())
        if (typed == null) onCancel() else onCommit(typed)
    }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(ITEM_HEIGHT),
        shape = RoundedCornerShape(KitsuRadius.TILE),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 3.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            BasicTextField(
                state = text,
                inputTransformation = remember(maxLength, allowsDecimal) {
                    filteringInput(maxLength) { it.isDigit() || (allowsDecimal && it in DECIMAL_SEPARATORS) }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (allowsDecimal) KeyboardType.Decimal else KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { commit() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            hadFocus = true
                        } else if (hadFocus) {
                            commit()
                        }
                    },
            )
        }
    }
}
