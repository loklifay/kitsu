package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.domain.model.Playlist

/** What the editor sheet holds; a caller that closes the sheet and brings it back keeps one across. */
@Stable
class PlaylistDraft(name: String, description: String, showDescription: Boolean, icon: CollectionIcon) {
    var name by mutableStateOf(name)
    var description by mutableStateOf(description)
    var showDescription by mutableStateOf(showDescription)
    var icon by mutableStateOf(icon)

    companion object {
        fun of(existing: Playlist?) = PlaylistDraft(
            name = existing?.name.orEmpty(),
            description = existing?.description.orEmpty(),
            showDescription = !existing?.description.isNullOrBlank(),
            icon = CollectionIcon.forPlaylist(existing?.icon.orEmpty(), isSmart = false),
        )
    }
}
