package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion

/** Independent switches folded under one row; a search hit on the title opens it. [emptySummary] says nothing is on. */
@Composable
fun ExpandableChoicesTile(
    title: String,
    options: List<Pair<String, String>>,
    selectedKeys: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    emptySummary: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val searchHit = LocalSettingsSearchTarget.current?.title == title
    LaunchedEffect(searchHit) { if (searchHit) expanded = true }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) HALF_TURN else 0f,
        animationSpec = currentMotion().spec(tween(ANIM_MS), minimal = snap()),
        label = "choices_chevron",
    )
    val summary = options.filter { it.first in selectedKeys }.joinToString(", ") { it.second }.ifEmpty { emptySummary }
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)

    Column(modifier = modifier.fillMaxWidth()) {
        SettingsTile(
            title = title,
            subtitle = summary,
            icon = icon,
            onClick = { expanded = !expanded },
        )
        AnimatedVisibility(
            visible = expanded,
            enter = currentMotion().enter(expandVertically(tween(ANIM_MS)) + fadeIn(tween(ANIM_MS))),
            exit = currentMotion().exit(shrinkVertically(tween(ANIM_MS)) + fadeOut(tween(ANIM_MS))),
        ) {
            NestedSettings(visible = true) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    options.forEach { (key, label) ->
                        SwitchSettingsTile(
                            title = label,
                            checked = key in selectedKeys,
                            onCheckedChange = { on ->
                                onSelectionChange(if (on) selectedKeys + key else selectedKeys - key)
                            },
                        )
                    }
                    if (selectedKeys.isEmpty()) {
                        Text(
                            text = emptySummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(KitsuRadius.M))
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = state }
                .height(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevron),
            )
        }
    }
}

private const val HALF_TURN = 180f
private const val ANIM_MS = 220
