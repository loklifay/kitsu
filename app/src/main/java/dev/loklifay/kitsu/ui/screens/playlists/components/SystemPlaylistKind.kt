package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R

/** The playlists the app keeps itself. [key] is the route argument and the stored source key: never rename it. */
enum class SystemPlaylistKind(
    val key: String,
    @param:StringRes val title: Int,
    @param:DrawableRes val icon: Int,
    @param:StringRes val emptyMessage: Int,
) {
    FAVORITES(
        "favorites",
        R.string.playlist_favorites,
        Lucide.drawable.lucide_ic_heart,
        R.string.system_playlist_empty_favorites,
    ),
    RECENTLY_PLAYED(
        "recently_played",
        R.string.playlist_recently_played,
        Lucide.drawable.lucide_ic_history,
        R.string.system_playlist_empty_recent,
    ),
    MOST_PLAYED(
        "most_played",
        R.string.playlist_most_played,
        Lucide.drawable.lucide_ic_trending_up,
        R.string.system_playlist_empty_most,
    ),
    RECENTLY_ADDED(
        "recently_added",
        R.string.playlist_recently_added,
        Lucide.drawable.lucide_ic_badge_plus,
        R.string.system_playlist_empty_added,
    ),
    TOP_OF_PERIOD(
        "top_period",
        R.string.playlist_top_period,
        Lucide.drawable.lucide_ic_trophy,
        R.string.system_playlist_empty_top,
    ),
    ;

    companion object {
        fun fromKey(key: String): SystemPlaylistKind? = entries.firstOrNull { it.key == key }
    }
}

/** The playlist's fixed colour, on its card, its tile and its own screen. */
val SystemPlaylistKind.iconTint: Color
    get() = when (this) {
        SystemPlaylistKind.FAVORITES -> Color(0xFFE91E63)
        SystemPlaylistKind.RECENTLY_PLAYED -> Color(0xFF2196F3)
        SystemPlaylistKind.MOST_PLAYED -> Color(0xFFFF9800)
        SystemPlaylistKind.RECENTLY_ADDED -> Color(0xFF4CAF50)
        SystemPlaylistKind.TOP_OF_PERIOD -> Color(0xFF9C27B0)
    }
