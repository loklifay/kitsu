package dev.loklifay.kitsu.ui.screens.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.Preferences
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.HomePreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys

/**
 * [id] is what the stored section order names, so it must not change. [systemPlaylist] is the
 * system playlist a row mirrors, which its «Все» opens.
 */
enum class HomeSection(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconRes: Int,
    val visibilityKey: Preferences.Key<Boolean>,
    val isShown: (HomePreferences) -> Boolean,
    val systemPlaylist: String? = null,
) {
    CONTINUE_PLAYBACK(
        "continue_playback",
        R.string.home_continue_playback,
        Lucide.drawable.lucide_ic_circle_play,
        PreferenceKeys.HOME_SECTION_CONTINUE_PLAYBACK,
        HomePreferences::continuePlayback,
    ),
    RECENTLY_PLAYED(
        "recently_played",
        R.string.home_recently_played,
        Lucide.drawable.lucide_ic_history,
        PreferenceKeys.HOME_SECTION_RECENTLY_PLAYED,
        HomePreferences::recentlyPlayed,
        "recently_played",
    ),
    MOST_PLAYED(
        "most_played",
        R.string.home_most_played,
        Lucide.drawable.lucide_ic_flame,
        PreferenceKeys.HOME_SECTION_MOST_PLAYED,
        HomePreferences::mostPlayed,
        "most_played",
    ),
    RECENTLY_ADDED(
        "recently_added",
        R.string.home_recently_added,
        Lucide.drawable.lucide_ic_list_plus,
        PreferenceKeys.HOME_SECTION_RECENTLY_ADDED,
        HomePreferences::recentlyAdded,
        "recently_added",
    ),
    FAVORITES(
        "favorites",
        R.string.home_favorites,
        Lucide.drawable.lucide_ic_heart,
        PreferenceKeys.HOME_SECTION_FAVORITES,
        HomePreferences::favorites,
        "favorites",
    ),
    DAILY_MIX(
        "daily_mix",
        R.string.home_daily_mix,
        Lucide.drawable.lucide_ic_disc_3,
        PreferenceKeys.HOME_SECTION_DAILY_MIX,
        HomePreferences::dailyMix,
    ),
    STATS(
        "stats",
        R.string.home_stats,
        Lucide.drawable.lucide_ic_chart_bar,
        PreferenceKeys.HOME_SECTION_STATS,
        HomePreferences::stats,
    ),
    RANDOM_TRACK(
        "random_track",
        R.string.home_random_track,
        Lucide.drawable.lucide_ic_dices,
        PreferenceKeys.HOME_SECTION_RANDOM_TRACK,
        HomePreferences::randomTrack,
    ),
    QUEUE_PREVIEW(
        "queue_preview",
        R.string.home_queue_preview,
        Lucide.drawable.lucide_ic_list_music,
        PreferenceKeys.HOME_SECTION_QUEUE_PREVIEW,
        HomePreferences::queuePreview,
    ),
    WIFI_TRANSFER(
        "wifi_transfer",
        R.string.home_wifi_transfer,
        Lucide.drawable.lucide_ic_wifi,
        PreferenceKeys.HOME_SECTION_WIFI_TRANSFER,
        HomePreferences::wifiTransfer,
    ),
    SHUFFLE_ALL(
        "shuffle_all",
        R.string.home_shuffle_all,
        Lucide.drawable.lucide_ic_shuffle,
        PreferenceKeys.HOME_SECTION_SHUFFLE_ALL,
        HomePreferences::shuffleAll,
    ),
    ACTIVITY_CALENDAR(
        "activity_calendar",
        R.string.home_activity_calendar,
        Lucide.drawable.lucide_ic_calendar_days,
        PreferenceKeys.HOME_SECTION_ACTIVITY_CALENDAR,
        HomePreferences::activityCalendar,
    ),
    ON_THIS_DAY(
        "on_this_day",
        R.string.home_on_this_day,
        Lucide.drawable.lucide_ic_calendar,
        PreferenceKeys.HOME_SECTION_ON_THIS_DAY,
        HomePreferences::onThisDay,
    ),
    RADIO(
        "radio",
        R.string.home_radio,
        Lucide.drawable.lucide_ic_radio,
        PreferenceKeys.HOME_SECTION_RADIO,
        HomePreferences::radio,
    ),
    ;

    companion object {
        fun fromId(id: String): HomeSection? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Every section in the stored order; a section missing from the stored order is appended.
 */
fun orderedHomeSections(stored: List<String>): List<HomeSection> {
    val known = stored.mapNotNull(HomeSection::fromId).distinct()
    return known + HomeSection.entries.filter { it !in known }
}

/**
 * The order with [section] swapped with the nearest shown section [step] away, or null at an end.
 * Hidden sections keep their slots.
 */
fun movedHomeSection(stored: List<String>, prefs: HomePreferences, section: HomeSection, step: Int): List<String>? {
    val order = orderedHomeSections(stored)
    val shown = order.filter { it.isShown(prefs) }
    val neighbour = shown.getOrNull(shown.indexOf(section) + step) ?: return null
    if (section !in shown) return null
    val from = order.indexOf(section)
    val to = order.indexOf(neighbour)
    return order.toMutableList().apply {
        this[from] = neighbour
        this[to] = section
    }.map { it.id }
}
