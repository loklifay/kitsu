package dev.loklifay.kitsu.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.glance.state.GlanceStateDefinition
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.util.Constants
import java.io.File

/** A plain delegate, not injected: Glance builds [WidgetStateDefinition] outside Hilt with only a [Context]. */
internal val Context.widgetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = Constants.WIDGET_PREFS_NAME,
)

/** Every widget reads the one store [WidgetPublisher] fills; Glance's per-instance files are never written. */
object WidgetStateDefinition : GlanceStateDefinition<Preferences> {

    override suspend fun getDataStore(context: Context, fileKey: String): DataStore<Preferences> =
        context.applicationContext.widgetDataStore

    override fun getLocation(context: Context, fileKey: String): File =
        context.applicationContext.preferencesDataStoreFile(Constants.WIDGET_PREFS_NAME)
}

object WidgetStateKeys {
    val TRACK_TITLE = stringPreferencesKey(Constants.WIDGET_KEY_TRACK_TITLE)
    val TRACK_ARTIST = stringPreferencesKey(Constants.WIDGET_KEY_TRACK_ARTIST)
    val TRACK_ALBUM = stringPreferencesKey(Constants.WIDGET_KEY_TRACK_ALBUM)
    val ARTWORK_URI = stringPreferencesKey(Constants.WIDGET_KEY_ARTWORK_URI)
    val IS_PLAYING = booleanPreferencesKey(Constants.WIDGET_KEY_IS_PLAYING)
    val POSITION_MS = longPreferencesKey(Constants.WIDGET_KEY_POSITION_MS)
    val DURATION_MS = longPreferencesKey(Constants.WIDGET_KEY_DURATION_MS)
    val SHUFFLE_ENABLED = booleanPreferencesKey(Constants.WIDGET_KEY_SHUFFLE_ENABLED)
    val REPEAT_MODE = stringPreferencesKey(Constants.WIDGET_KEY_REPEAT_MODE)
    val IS_FAVORITE = booleanPreferencesKey(Constants.WIDGET_KEY_IS_FAVORITE)
    val TRACK_ID = longPreferencesKey(Constants.WIDGET_KEY_TRACK_ID)
    val LYRIC_LINE = stringPreferencesKey(Constants.WIDGET_KEY_LYRIC_LINE)
    val LYRIC_NEXT_LINE = stringPreferencesKey(Constants.WIDGET_KEY_LYRIC_NEXT_LINE)
    val BACKGROUND_TRANSPARENCY = intPreferencesKey(Constants.WIDGET_KEY_BACKGROUND_TRANSPARENCY)
    val THEME = stringPreferencesKey("widget_theme")

    /** The cover [WIDGET_ARTWORK_FILE] holds, written after the file; empty when there is none. */
    val ARTWORK_FILE_URI = stringPreferencesKey("widget_artwork_file_uri")

    /** Day and night ARGB of the accent; absent means the launcher's dynamic colour. */
    val ACCENT_DAY = intPreferencesKey("widget_accent_day")
    val ACCENT_NIGHT = intPreferencesKey("widget_accent_night")

    /** The app's locales; a change recomposes a running session, whose strings come from its context. */
    val LOCALES = stringPreferencesKey("widget_locales")
}

data class WidgetPlaybackState(
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbum: String = "",
    val artworkUri: String = "",
    val artworkFileUri: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: String = RepeatMode.OFF.name,
    val isFavorite: Boolean = false,
    val trackId: Long = 0L,
    val lyricLine: String = "",
    val lyricNextLine: String = "",
    val backgroundTransparency: Int = 0,
    val theme: WidgetTheme = WidgetTheme.DARK,
    val accent: WidgetAccent? = null,
    val locales: String = "",
) {
    val hasTrack: Boolean get() = trackTitle.isNotEmpty()

    val progress: Float
        get() = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f

    val hasLyrics: Boolean get() = lyricLine.isNotEmpty() || lyricNextLine.isNotEmpty()

    /** The mode buttons are drawn lit or faded, so the two states the icon cannot show are named. */
    val repeatIsOff: Boolean get() = repeatMode == RepeatMode.OFF.name

    val repeatIsOne: Boolean get() = repeatMode == RepeatMode.ONE.name
}

internal fun prefsToState(prefs: Preferences): WidgetPlaybackState = WidgetPlaybackState(
    trackTitle = prefs[WidgetStateKeys.TRACK_TITLE, ""],
    trackArtist = prefs[WidgetStateKeys.TRACK_ARTIST, ""],
    trackAlbum = prefs[WidgetStateKeys.TRACK_ALBUM, ""],
    artworkUri = prefs[WidgetStateKeys.ARTWORK_URI, ""],
    artworkFileUri = prefs[WidgetStateKeys.ARTWORK_FILE_URI, ""],
    isPlaying = prefs[WidgetStateKeys.IS_PLAYING, false],
    positionMs = prefs[WidgetStateKeys.POSITION_MS, 0L],
    durationMs = prefs[WidgetStateKeys.DURATION_MS, 0L],
    shuffleEnabled = prefs[WidgetStateKeys.SHUFFLE_ENABLED, false],
    repeatMode = prefs[WidgetStateKeys.REPEAT_MODE, RepeatMode.OFF.name],
    isFavorite = prefs[WidgetStateKeys.IS_FAVORITE, false],
    trackId = prefs[WidgetStateKeys.TRACK_ID, 0L],
    lyricLine = prefs[WidgetStateKeys.LYRIC_LINE, ""],
    lyricNextLine = prefs[WidgetStateKeys.LYRIC_NEXT_LINE, ""],
    backgroundTransparency = prefs[WidgetStateKeys.BACKGROUND_TRANSPARENCY, 0],
    theme = WidgetTheme.fromKey(prefs[WidgetStateKeys.THEME]),
    accent = prefs[WidgetStateKeys.ACCENT_DAY]?.let { day ->
        WidgetAccent(day, prefs[WidgetStateKeys.ACCENT_NIGHT] ?: day)
    },
    locales = prefs[WidgetStateKeys.LOCALES, ""],
)

private operator fun <T> Preferences.get(key: Preferences.Key<T>, fallback: T): T = this[key] ?: fallback

/** Decoded in composition: `provideGlance` runs once per session and would pin a stale cover. */
internal fun loadWidgetArtwork(context: Context): Bitmap? {
    val artFile = File(context.filesDir, WIDGET_ARTWORK_FILE)
    return if (artFile.exists()) BitmapFactory.decodeFile(artFile.absolutePath) else null
}

internal const val WIDGET_ARTWORK_FILE = "widget_artwork.jpg"
