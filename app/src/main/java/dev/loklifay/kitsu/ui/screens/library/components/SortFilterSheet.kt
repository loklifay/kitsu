package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.lucide

/**
 * The sort choice of a list, as a [SingleChoiceSheet]; changing [direction] keeps the sheet open.
 * [footer] holds [SortSheetAction]s.
 */
@Composable
fun <T> SortFilterSheet(
    title: String,
    options: List<SortOption<T>>,
    selectedMode: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    direction: SortDirection? = null,
    onDirectionChange: (SortDirection) -> Unit = {},
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val icons = options.associate { it.mode to it.icon }
    SingleChoiceSheet(
        title = title,
        options = options.map { it.mode to it.label },
        selectedKey = selectedMode,
        onSelect = onSelect,
        onDismiss = onDismiss,
        optionIcon = { mode ->
            icons[mode]?.let { icon ->
                Icon(imageVector = lucide(icon), contentDescription = null, modifier = Modifier.size(22.dp))
            }
        },
        header = if (direction != null) {
            { SortDirectionControl(direction, onDirectionChange) }
        } else {
            null
        },
        footer = if (footer != null || extraContent != null) {
            {
                extraContent?.invoke(this)
                if (footer != null) {
                    if (extraContent != null) Spacer(modifier = Modifier.height(12.dp))
                    ActionGroup(content = footer)
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun SortDirectionControl(direction: SortDirection, onChange: (SortDirection) -> Unit) {
    SlidingSegmentedControl(
        options = listOf(stringResource(R.string.sort_ascending), stringResource(R.string.sort_descending)),
        selectedIndex = direction.ordinal,
        onSelect = { onChange(SortDirection.entries[it]) },
        icons = listOf(
            lucide(Lucide.drawable.lucide_ic_arrow_up_narrow_wide),
            lucide(Lucide.drawable.lucide_ic_arrow_down_wide_narrow),
        ),
    )
}

@Composable
fun SortSheetAction(label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    ActionRow(icon = lucide(icon), label = label, onClick = onClick)
}
