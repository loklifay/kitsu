package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.theme.currentMotion

/** Left indent of a nested block; puts the rail level with where the parent row's text starts. */
private val NESTED_INDENT = 16.dp

/** Width of the accent rail tying nested rows to their parent. */
private val NESTED_RAIL_WIDTH = 3.dp

/** Vertical inset so the rail does not touch the neighbouring rows. */
private val NESTED_RAIL_INSET = 6.dp

private const val NESTED_RAIL_ALPHA = 0.5f

@Composable
fun SettingsSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = modifier) {
        SectionLabel(title, Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
        content()
    }
}

/** Rows that apply only while the setting above is on, tied to it by an accent rail. [visible] drives the animation. */
@Composable
fun NestedSettings(visible: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = currentMotion().enter(expandVertically(tween(ANIM_MS)) + fadeIn(tween(ANIM_MS))),
        exit = currentMotion().exit(shrinkVertically(tween(ANIM_MS)) + fadeOut(tween(ANIM_MS))),
    ) {
        val railColor = MaterialTheme.colorScheme.primary.copy(alpha = NESTED_RAIL_ALPHA)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = NESTED_INDENT)
                .drawBehind {
                    val railWidth = NESTED_RAIL_WIDTH.toPx()
                    val inset = NESTED_RAIL_INSET.toPx()
                    drawRoundRect(
                        color = railColor,
                        topLeft = Offset(0f, inset),
                        size = Size(railWidth, (size.height - inset * 2).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(railWidth / 2),
                    )
                },
            content = content,
        )
    }
}

private const val ANIM_MS = 220
