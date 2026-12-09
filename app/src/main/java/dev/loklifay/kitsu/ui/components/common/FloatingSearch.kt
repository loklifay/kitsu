package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.KitsuRadius

@Composable
fun FloatingSearchField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    ReleaseFocusWithKeyboard(focused)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(FIELD_HEIGHT / 2),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .height(FIELD_HEIGHT)
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    state = state,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged {
                            focused = it.isFocused
                            onFocusChange(it.isFocused)
                        },
                )
            }
            if (state.text.isNotEmpty()) {
                FieldButton(
                    icon = Lucide.drawable.lucide_ic_x,
                    contentDescription = stringResource(R.string.action_clear),
                    onClick = state::clearText,
                )
            }
            trailing()
        }
    }
}

/**
 * A search field's text, owned by the field so fast typing never waits on a flow, and handed to
 * [onQueryChange] after every change. Seeded with [initial]; set it with `setTextAndPlaceCursorAtEnd`.
 */
@Composable
fun rememberQueryState(initial: String, onQueryChange: (String) -> Unit): TextFieldState {
    val state = rememberTextFieldState(initial)
    val forward by rememberUpdatedState(onQueryChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { forward(it) }
    }
    return state
}

@Composable
fun FieldButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(
            lucide(icon),
            contentDescription = contentDescription,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun CountPill(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(KitsuRadius.TILE),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 2.dp,
        shadowElevation = 3.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/**
 * Slides away while the list scrolls down and returns on the way up; always shown at the top.
 * Attach [connection] with `nestedScroll`.
 */
@Stable
class HideOnScroll {
    var visible by mutableStateOf(true)
        private set

    private var atTopState by mutableStateOf(true)

    /**
     * Set by the list. Reaching the top shows the header even without a gesture:
     * an alphabet-rail jump bypasses [connection].
     */
    var atTop: Boolean
        get() = atTopState
        set(value) {
            atTopState = value
            if (value) visible = true
        }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            when {
                atTop -> visible = true
                available.y < -SCROLL_SLOP -> visible = false
                available.y > SCROLL_SLOP -> visible = true
            }
            return Offset.Zero
        }
    }
}

@Composable
fun rememberHideOnScroll(): HideOnScroll = remember { HideOnScroll() }

private val FIELD_HEIGHT = 44.dp
private const val SCROLL_SLOP = 2f
