package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel

/** Where a track screen's rows lead, handed down from the nav graph as one value. */
@Immutable
class TrackNavigation(
    val toArtist: (Long) -> Unit = {},
    val toAlbum: (Long) -> Unit = {},
    val toFolder: (Long) -> Unit = {},
    val toTagEditor: (Long) -> Unit = {},
    val toGenre: (String) -> Unit = {},
    val toComposer: (String) -> Unit = {},
) {
    companion object {
        /** Leads nowhere: previews and tests. */
        val NONE = TrackNavigation()
    }
}

/** What a detail screen over a [TrackOrder] plays on a tap, and what its rows' menus do. */
class OrderTrackScreen(val playback: OrderPlayback, val actions: TrackScreenActions)

/** The pair every detail screen over a [TrackOrder] builds the same way; its own menus stay its own. */
@Composable
fun rememberOrderTrackScreen(
    order: TrackOrder?,
    source: PlaybackSource,
    navigation: TrackNavigation,
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
): OrderTrackScreen {
    val playback = rememberOrderPlayback(order, source, playerViewModel::playOrder)
    val actions = rememberTrackScreenActions(
        onPlayNow = playback::playTrack,
        navigation = navigation,
    )
    return remember(playback, actions) { OrderTrackScreen(playback, actions) }
}
