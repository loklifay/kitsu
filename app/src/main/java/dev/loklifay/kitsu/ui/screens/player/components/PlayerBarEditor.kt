package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.player.MAX_PLAYER_BAR_ACTIONS
import dev.loklifay.kitsu.ui.screens.player.PlayerBarAction
import dev.loklifay.kitsu.ui.screens.player.PlayerBarState
import dev.loklifay.kitsu.ui.screens.player.encodePlayerBar
import dev.loklifay.kitsu.ui.screens.player.parsePlayerBar
import dev.loklifay.kitsu.ui.screens.player.playerBarAfterToggle
import dev.loklifay.kitsu.ui.screens.player.playerBarEditorOrder
import dev.loklifay.kitsu.ui.screens.settings.components.ReorderableToggleList
import dev.loklifay.kitsu.ui.screens.settings.components.ToggleRow
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** The eye puts a button on the bar, the handle moves it. The stored list is exactly what the bar shows. */
@Composable
fun PlayerBarEditor(barJson: String, onBarChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shown = parsePlayerBar(barJson)
    val limitWarning = stringResource(R.string.player_bar_limit, MAX_PLAYER_BAR_ACTIONS)

    Column(modifier = modifier.fillMaxWidth()) {
        // Preview of the bar on the player's dark background; decorative.
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(KitsuRadius.L))
                .background(Color(PREVIEW_GROUND))
                .padding(vertical = 8.dp)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (shown.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_bar_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = EMPTY_ALPHA),
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                PlayerActionBar(actions = shown, state = PlayerBarState(), onAction = {}, onEdit = {})
            }
        }
        ReorderableToggleList(
            rows = playerBarEditorOrder(shown).map { action ->
                ToggleRow(
                    id = action.id,
                    label = stringResource(action.labelRes),
                    visible = action in shown,
                    icon = action.icon(),
                )
            },
            onOrderChange = { ids ->
                onBarChange(encodePlayerBar(ids.mapNotNull(PlayerBarAction::fromId).filter { it in shown }))
            },
            onToggleVisible = { id ->
                val action = PlayerBarAction.fromId(id) ?: return@ReorderableToggleList
                val next = playerBarAfterToggle(shown, action)
                if (next == null) ToastManager.warning(limitWarning) else onBarChange(encodePlayerBar(next))
            },
        )
        if (barJson.isNotBlank()) {
            TextButton(
                onClick = { onBarChange("") },
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .align(Alignment.End),
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.player_bar_reset))
            }
        }
    }
}

private const val PREVIEW_GROUND = 0xFF1C1B1F
private const val EMPTY_ALPHA = 0.6f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBarEditorSheet(barJson: String, onBarChange: (String) -> Unit, onDismiss: () -> Unit) {
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            SheetTitle(
                text = stringResource(R.string.player_bar_title),
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Text(
                text = stringResource(R.string.player_bar_hint, MAX_PLAYER_BAR_ACTIONS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
            )
            PlayerBarEditor(barJson = barJson, onBarChange = onBarChange)
        }
    }
}
