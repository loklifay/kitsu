package dev.loklifay.kitsu.ui.components.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.BottomNavItem

/** "About" stays at the bottom; the middle scrolls so a short landscape window reaches every row. */
@Composable
@Suppress("LongParameterList")
fun ColumnScope.KitsuDrawerSheet(
    navItems: List<BottomNavItem<*>>,
    isSelected: (BottomNavItem<*>) -> Boolean,
    nowPlayingTitle: String?,
    onTab: (BottomNavItem<*>) -> Unit,
    onNowPlaying: () -> Unit,
    onTool: (DrawerTool) -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
    )
    Column(
        modifier = modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        if (nowPlayingTitle != null) {
            DrawerRow(
                label = stringResource(R.string.queue_now_playing),
                icon = Lucide.drawable.lucide_ic_audio_lines,
                subtitle = nowPlayingTitle,
                selected = false,
                onClick = onNowPlaying,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        navItems.forEach { item ->
            DrawerRow(
                label = stringResource(item.labelResId),
                icon = item.iconRes,
                selected = isSelected(item),
                onClick = { onTab(item) },
            )
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
        Text(
            text = stringResource(R.string.drawer_tools),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
        )
        DrawerTool.entries.forEach { tool ->
            DrawerRow(
                label = stringResource(tool.label),
                icon = tool.icon,
                selected = false,
                onClick = { onTool(tool) },
            )
        }
    }
    DrawerRow(
        label = stringResource(R.string.about_title),
        icon = Lucide.drawable.lucide_ic_info,
        selected = false,
        onClick = onAbout,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

/** The label names the row, so the icon is decorative. */
@Composable
private fun DrawerRow(
    label: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    NavigationDrawerItem(
        label = {
            Column {
                Text(label)
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        icon = { Icon(imageVector = lucide(icon), contentDescription = null) },
        selected = selected,
        onClick = onClick,
        modifier = modifier.padding(horizontal = 12.dp),
    )
}
