package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.composersOf

/** Goes straight to a single composer; offers a choice when the tag names several ("Bach; Gounod"). */
@Composable
fun rememberComposerNavigation(onNavigate: (String) -> Unit): (Track) -> Unit {
    val currentNavigate by rememberUpdatedState(onNavigate)
    var choices by remember { mutableStateOf<List<String>>(emptyList()) }

    if (choices.size > 1) {
        ActionSheet(
            onDismiss = { choices = emptyList() },
            header = {
                Text(
                    text = stringResource(R.string.go_to_composer_choose),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                )
            },
        ) {
            ActionGroup {
                choices.forEach { composer ->
                    ActionRow(
                        icon = lucide(Lucide.drawable.lucide_ic_feather),
                        label = composer,
                        onClick = {
                            choices = emptyList()
                            currentNavigate(composer)
                        },
                    )
                }
            }
        }
    }

    return remember {
        { track ->
            val composers = composersOf(track.extended.composer)
            if (composers.size == 1) currentNavigate(composers.single()) else choices = composers
        }
    }
}
