package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Track
import kotlinx.coroutines.launch

/** Goes straight to a single artist, offers a choice for several, and notes when none is in the library. */
@Composable
fun rememberArtistNavigation(resolve: suspend (Track) -> List<Artist>, onNavigate: (Long) -> Unit): (Track) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentResolve by rememberUpdatedState(resolve)
    val currentNavigate by rememberUpdatedState(onNavigate)
    var choices by remember { mutableStateOf<List<Artist>>(emptyList()) }

    if (choices.size > 1) {
        ArtistChooserSheet(
            artists = choices,
            onPick = { artist ->
                choices = emptyList()
                currentNavigate(artist.id)
            },
            onDismiss = { choices = emptyList() },
        )
    }

    return remember(scope, context) {
        { track ->
            scope.launch {
                val artists = currentResolve(track)
                when (artists.size) {
                    0 -> context.showToast(R.string.artist_not_found, ToastType.WARNING)
                    1 -> currentNavigate(artists.single().id)
                    else -> choices = artists
                }
            }
        }
    }
}

@Composable
private fun ArtistChooserSheet(artists: List<Artist>, onPick: (Artist) -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            Text(
                text = stringResource(R.string.go_to_artist_choose),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        },
    ) {
        ActionGroup {
            artists.forEach { artist ->
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_user_round),
                    label = artistLabel(artist.name),
                    onClick = { onPick(artist) },
                )
            }
        }
    }
}
