package dev.loklifay.kitsu.ui.components.miniplayer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.screens.settings.components.ReorderableToggleList
import dev.loklifay.kitsu.ui.screens.settings.components.ToggleRow

/** The eye shows a button, the handle moves it; "Reset" returns to the chosen style's own set. */
@Composable
fun MiniPlayerButtonsEditor(
    buttonsJson: String,
    style: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = parseMiniPlayerButtons(buttonsJson, style)
    Column(modifier = modifier.fillMaxWidth()) {
        ReorderableToggleList(
            rows = miniPlayerButtonsEditorOrder(shown).map { button ->
                ToggleRow(
                    id = button.id,
                    label = stringResource(button.labelRes),
                    visible = button in shown,
                    icon = button.icon(),
                )
            },
            onOrderChange = { ids ->
                onChange(encodeMiniPlayerButtons(ids.mapNotNull(MiniPlayerButton::fromId).filter { it in shown }))
            },
            onToggleVisible = { id ->
                val button = MiniPlayerButton.fromId(id) ?: return@ReorderableToggleList
                onChange(encodeMiniPlayerButtons(if (button in shown) shown - button else shown + button))
            },
        )
        if (buttonsJson.isNotBlank()) {
            TextButton(
                onClick = { onChange("") },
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
                Text(stringResource(R.string.mini_player_buttons_reset))
            }
        }
    }
}

val MiniPlayerButton.labelRes: Int
    get() = when (this) {
        MiniPlayerButton.PREVIOUS -> R.string.player_previous
        MiniPlayerButton.PLAY_PAUSE -> R.string.mini_player_button_play
        MiniPlayerButton.NEXT -> R.string.player_next
        MiniPlayerButton.FAVORITE -> R.string.player_favorite
    }

@Composable
fun MiniPlayerButton.icon(): ImageVector = when (this) {
    MiniPlayerButton.PREVIOUS -> lucideFilled(Lucide.drawable.lucide_ic_skip_back)
    MiniPlayerButton.PLAY_PAUSE -> lucideFilled(Lucide.drawable.lucide_ic_play)
    MiniPlayerButton.NEXT -> lucideFilled(Lucide.drawable.lucide_ic_skip_forward)
    MiniPlayerButton.FAVORITE -> lucide(Lucide.drawable.lucide_ic_heart)
}
