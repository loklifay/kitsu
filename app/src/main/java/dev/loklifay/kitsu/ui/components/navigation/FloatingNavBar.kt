package dev.loklifay.kitsu.ui.components.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.loklifay.kitsu.ui.navigation.BottomNavItem
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion

@Composable
fun FloatingNavBar(
    navItems: List<BottomNavItem<*>>,
    selectedIndex: Int,
    onItemSelect: (Any) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    highlight: NavTabHighlight = NavTabHighlight.BRIGHTNESS,
) {
    val shape = RoundedCornerShape(KitsuRadius.XXXL)
    val pillPosition = rememberPillPosition(selectedIndex)
    val pillColor = MaterialTheme.colorScheme.primary.copy(alpha = PILL_ALPHA)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            // A minimum height: with a large font the labels and the bar grow.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (showLabels) 58.dp else 48.dp)
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 6.dp)
                    .slidingPill(
                        enabled = highlight == NavTabHighlight.PILL && selectedIndex >= 0,
                        position = { pillPosition.value },
                        count = navItems.size,
                        vertical = false,
                        color = pillColor,
                    ),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navItems.forEachIndexed { index, item ->
                    // Equal weight: with labels on, intrinsic widths overflow and hide the last tab.
                    FloatingNavItem(
                        item = item,
                        isSelected = index == selectedIndex,
                        showLabel = showLabels,
                        onClick = { onItemSelect(item.route) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/** Vertical bar for a wide window, kept clear of the side a cutout or navigation bar may occupy. */
@Composable
fun FloatingNavRail(
    navItems: List<BottomNavItem<*>>,
    selectedIndex: Int,
    onItemSelect: (Any) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    highlight: NavTabHighlight = NavTabHighlight.BRIGHTNESS,
) {
    val pillPosition = rememberPillPosition(selectedIndex)
    val pillColor = MaterialTheme.colorScheme.primary.copy(alpha = PILL_ALPHA)
    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(KitsuRadius.XXXL),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .width(if (showLabels) 72.dp else 56.dp)
                    .padding(vertical = 6.dp)
                    .slidingPill(
                        enabled = highlight == NavTabHighlight.PILL && selectedIndex >= 0,
                        position = { pillPosition.value },
                        count = navItems.size,
                        vertical = true,
                        color = pillColor,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                navItems.forEachIndexed { index, item ->
                    FloatingNavItem(
                        item = item,
                        isSelected = index == selectedIndex,
                        showLabel = showLabels,
                        onClick = { onItemSelect(item.route) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (showLabels) 56.dp else 48.dp)
                            .padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberPillPosition(selectedIndex: Int): State<Float> = animateFloatAsState(
    targetValue = selectedIndex.toFloat(),
    animationSpec = currentMotion().spec(
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
    ),
    label = "nav_pill",
)

/**
 * Drawn in the draw phase so its travel never recomposes the bar.
 * Tabs share the length equally, so a fraction places it.
 */
internal fun Modifier.slidingPill(
    enabled: Boolean,
    position: () -> Float,
    count: Int,
    vertical: Boolean,
    color: Color,
    inset: Dp = PILL_INSET,
): Modifier = if (!enabled || count == 0) {
    this
} else {
    drawBehind {
        val gap = inset.toPx()
        val slot = (if (vertical) size.height else size.width) / count
        val start = slot * position() + gap
        val length = slot - 2 * gap
        val cross = (if (vertical) size.width else size.height) - 2 * gap
        drawRoundRect(
            color = color,
            topLeft = if (vertical) Offset(gap, start) else Offset(start, gap),
            size = if (vertical) Size(cross, length) else Size(length, cross),
            cornerRadius = CornerRadius(PILL_CORNER.toPx()),
        )
    }
}

@Composable
private fun FloatingNavItem(
    item: BottomNavItem<*>,
    isSelected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = currentMotion()
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.1f else 1f,
        animationSpec = motion.spec(
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        ),
        label = "nav_scale",
    )
    // The press shows under the finger before the tab switches.
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) PRESSED_SCALE else 1f,
        animationSpec = motion.spec(spring(stiffness = Spring.StiffnessHigh)),
        label = "nav_press",
    )

    val tint by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = UNSELECTED_ALPHA)
        },
        animationSpec = motion.spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "nav_tint",
    )

    // One label for the whole tab: the icon description and the caption are the same words, read twice by TalkBack.
    val label = stringResource(item.labelResId)

    Box(
        modifier = modifier
            .clickable(
                indication = null,
                interactionSource = interactions,
                onClick = onClick,
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                selected = isSelected
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        if (showLabel) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(20.dp)
                        .scale(scale),
                    tint = tint,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    color = tint,
                )
            }
        } else {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .size(22.dp)
                    .scale(scale),
                tint = tint,
            )
        }
    }
}

private const val UNSELECTED_ALPHA = 0.5f
private const val PILL_ALPHA = 0.12f
private const val PRESSED_SCALE = 0.9f
private val PILL_INSET = 4.dp
private val PILL_CORNER = KitsuRadius.L
