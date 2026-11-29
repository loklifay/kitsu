package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberSheetCloser
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion

private val PREVIEW_SHAPE = RoundedCornerShape(KitsuRadius.L)

/** A style shown rather than named: previews of the chosen one and of all [options]; [preview] is never touchable. */
@Composable
fun StylePickerTile(
    title: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    preview: @Composable (key: String, modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    previewAspect: Float = 2.4f,
    columns: Int = 2,
    inlinePreviewAspect: Float? = null,
) {
    var showSheet by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selectedKey }?.second ?: selectedKey

    Column(modifier = modifier.fillMaxWidth()) {
        SettingsTile(
            title = title,
            subtitle = subtitle ?: selectedLabel,
            icon = icon,
            onClick = { showSheet = true },
            trailing = {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
        if (inlinePreviewAspect != null) {
            PreviewFrame(
                onClick = { showSheet = true },
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .fillMaxWidth()
                    .aspectRatio(inlinePreviewAspect)
                    .clip(PREVIEW_SHAPE),
            ) { preview(selectedKey, Modifier.fillMaxSize()) }
        }
    }

    if (showSheet) {
        StylePickerSheet(
            title = title,
            options = options,
            selectedKey = selectedKey,
            onSelect = onSelect,
            onDismiss = { showSheet = false },
            preview = preview,
            previewAspect = previewAspect,
            columns = columns,
        )
    }
}

/** A preview with a click layer over it, so a seek bar or a mini-player inside cannot take the tap. */
@Composable
private fun PreviewFrame(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier) {
        Box(modifier = Modifier.matchParentSize().clearAndSetSemantics {}) { content() }
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = onClick),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StylePickerSheet(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    preview: @Composable (key: String, modifier: Modifier) -> Unit,
    previewAspect: Float,
    columns: Int,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = rememberSheetCloser(state, onDismiss)

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = state) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SheetTitle(title)
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (key, label) ->
                        StyleCard(
                            label = label,
                            selected = key == selectedKey,
                            previewAspect = previewAspect,
                            onClick = {
                                if (key != selectedKey) onSelect(key)
                                close()
                            },
                            modifier = Modifier.weight(1f),
                        ) { preview(key, Modifier.fillMaxSize()) }
                    }
                    repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StyleCard(
    label: String,
    selected: Boolean,
    previewAspect: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 3.dp else 1.dp,
        animationSpec = currentMotion().spec(spring(dampingRatio = Spring.DampingRatioMediumBouncy), minimal = snap()),
        label = "style_border",
    )
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "style_border_color",
    )
    Column(
        modifier = modifier
            .clip(PREVIEW_SHAPE)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(previewAspect)
                .clip(PREVIEW_SHAPE)
                .border(borderWidth, borderColor, PREVIEW_SHAPE)
                .clearAndSetSemantics {},
        ) {
            content()
            Box(modifier = Modifier.matchParentSize().clickable(onClick = onClick))
        }
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = selected,
                enter = currentMotion().enter(
                    scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                ),
                exit = currentMotion().exit(scaleOut() + fadeOut()),
            ) {
                Row {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_circle_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
