package dev.loklifay.kitsu.ui.components.navigation

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * [pagePosition] (page plus offset fraction) makes the pill follow a swipe;
 * without it the pill animates to [selectedIndex].
 */
@Composable
fun FloatingTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icons: List<Int>? = null,
    pagePosition: (() -> Float)? = null,
    highlight: NavTabHighlight = NavTabHighlight.PILL,
) {
    val shape = RoundedCornerShape(KitsuRadius.XXL)
    val animated = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = currentMotion().spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "tab_pill",
    )
    val pillColor = MaterialTheme.colorScheme.primary.copy(alpha = PILL_ALPHA)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        // An icon truncates a long title, so icons are shown only where every tab has room.
        val showIcons = icons != null && maxWidth / tabs.size.coerceAtLeast(1) >= ICON_TAB_MIN_WIDTH
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 4.dp)
                    .slidingPill(
                        enabled = highlight == NavTabHighlight.PILL,
                        position = pagePosition ?: { animated.value },
                        count = tabs.size,
                        vertical = false,
                        color = pillColor,
                    ),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, title ->
                    FloatingTab(
                        title = title,
                        icon = icons?.getOrNull(index)?.takeIf { showIcons },
                        isSelected = index == selectedIndex,
                        onClick = { onTabSelect(index) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingTab(
    title: String,
    @DrawableRes icon: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = UNSELECTED_ALPHA)
        },
        animationSpec = currentMotion().spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "tab_color",
    )

    Row(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                selected = isSelected
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(lucide(icon), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = color,
        )
    }
}

private const val PILL_ALPHA = 0.12f
private val ICON_TAB_MIN_WIDTH = 112.dp
private const val UNSELECTED_ALPHA = 0.6f
