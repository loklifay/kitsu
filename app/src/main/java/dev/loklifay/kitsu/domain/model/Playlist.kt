package dev.loklifay.kitsu.domain.model

data class Playlist(
    val id: Long = 0,
    val name: String,
    val description: String? = null,
    val coverUri: String? = null,
    val isSmart: Boolean = false,
    val smartRules: SmartPlaylistRuleGroup? = null,
    /** Stored rules that no longer parse; an editor must not save over them. */
    val hasUnreadableRules: Boolean = false,
    val trackCount: Int = 0,
    val totalDuration: Long = 0,
    val isPinned: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** A key of the shared icon set; blank means the default glyph. */
    val icon: String = "",
    /** A key of the track order the playlist screen shows; blank means the playlist's own order. */
    val sortMode: String = "",
)
