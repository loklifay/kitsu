package dev.loklifay.kitsu.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.service.DynamicColorService
import dev.loklifay.kitsu.util.DecodePolicy
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.useShaped
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Writes what the widgets draw and pushes it to the ones that are placed. Widgets are addressed by
 * the manifest-pinned receiver [ComponentName], not `updateAll`, whose class-name lookup R8 may merge.
 */
@Singleton
class WidgetPublisher @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val dynamicColorService: DynamicColorService,
) {

    private val artworkMutex = Mutex()

    /** The cover in the file, empty for none; null until this process has compared the two. */
    @Volatile
    private var lastCachedArtworkUri: String? = null

    private val lyricsWidgetPlacedState by lazy { MutableStateFlow(placed(listOf(fullWidget)).isNotEmpty()) }

    /** Whether a 4×4 widget, the only one that prints lyrics, is placed. */
    val lyricsWidgetPlaced: StateFlow<Boolean> get() = lyricsWidgetPlacedState

    fun setLyricsWidgetPlaced(placed: Boolean) {
        lyricsWidgetPlacedState.value = placed
    }

    /** State is written even with no widget, so one added later renders at once; only live widgets get a cover. */
    suspend fun publish(state: PlaybackState, lyricLine: String, lyricNextLine: String) {
        context.widgetDataStore.edit { prefs ->
            val track = state.currentTrack
            prefs[WidgetStateKeys.TRACK_TITLE] = track?.title ?: ""
            // Outside Compose, so the empty artist tag is named here rather than by `artistLabel`.
            prefs[WidgetStateKeys.TRACK_ARTIST] =
                track?.let { it.artist.ifBlank { context.getString(R.string.unknown_artist) } }.orEmpty()
            prefs[WidgetStateKeys.TRACK_ALBUM] = track?.album ?: ""
            prefs[WidgetStateKeys.ARTWORK_URI] = track?.artworkUri ?: ""
            prefs[WidgetStateKeys.IS_PLAYING] = state.isPlaying
            prefs[WidgetStateKeys.DURATION_MS] = state.durationMs
            prefs[WidgetStateKeys.SHUFFLE_ENABLED] = state.shuffleEnabled
            prefs[WidgetStateKeys.REPEAT_MODE] = state.repeatMode.name
            prefs[WidgetStateKeys.IS_FAVORITE] = track?.isFavorite ?: false
            prefs[WidgetStateKeys.TRACK_ID] = track?.id ?: 0L
            prefs.writeProgress(state.positionMs, lyricLine, lyricNextLine)
        }
        WidgetProgress.current =
            WidgetProgress.Tick(state.currentTrack?.id ?: 0L, state.positionMs, lyricLine, lyricNextLine)

        val targets = placed(allWidgets)
        if (targets.isEmpty()) return
        cacheArtworkForWidget(state.currentTrack?.artworkUri)
        writeLook(state.currentTrack?.artworkUri)
        push(targets)
    }

    /**
     * Brings the cover and look up to the stored track for instances the launcher adds or restores:
     * [publish] skips both while no widget is placed.
     */
    suspend fun prepareForNewWidgets() {
        val state = context.widgetDataStore.data.first()
        val artworkUri = state[WidgetStateKeys.ARTWORK_URI].orEmpty()
        if (artworkUri == lastCachedArtworkUri || artworkFileHolds(artworkUri, state)) return
        cacheArtworkForWidget(artworkUri)
        writeLook(artworkUri)
        push(placed(allWidgets))
    }

    /** The in-memory memo dies with the process; the file and its key do not. */
    private suspend fun artworkFileHolds(artworkUri: String, state: Preferences): Boolean {
        if (state[WidgetStateKeys.ARTWORK_FILE_URI].orEmpty() != artworkUri) return false
        val exists = withContext(Dispatchers.IO) { File(context.filesDir, WIDGET_ARTWORK_FILE).exists() }
        return exists == artworkUri.isNotEmpty()
    }

    suspend fun refreshLook() {
        writeLook(context.widgetDataStore.data.first()[WidgetStateKeys.ARTWORK_URI])
        push(placed(allWidgets))
    }

    suspend fun refreshLanguage(languageTags: String) {
        context.widgetDataStore.edit { it[WidgetStateKeys.LOCALES] = languageTags }
        push(placed(allWidgets))
    }

    /** The look the widgets draw in, written beside the playback state and read from the settings on every publish. */
    private suspend fun writeLook(artworkUri: String?) {
        val appearance = preferences.appearancePreferences.first()
        val source = WidgetColorSource.fromKey(appearance.widgetColorSource)
        val artwork = if (source == WidgetColorSource.ARTWORK) {
            dynamicColorService.extractColors(artworkUri?.ifBlank { null })
        } else {
            null
        }
        val accent = widgetAccentOf(
            source = source,
            theme = preferences.themePreferences.first(),
            artwork = artwork,
            dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        )
        context.widgetDataStore.edit { prefs ->
            prefs[WidgetStateKeys.THEME] = WidgetTheme.fromKey(appearance.widgetTheme).key
            if (accent == null) {
                prefs.remove(WidgetStateKeys.ACCENT_DAY)
                prefs.remove(WidgetStateKeys.ACCENT_NIGHT)
            } else {
                prefs[WidgetStateKeys.ACCENT_DAY] = accent.day
                prefs[WidgetStateKeys.ACCENT_NIGHT] = accent.night
            }
        }
    }

    /** Position and lyric line tick every second and are kept in memory, not on disk. */
    suspend fun publishProgress(positionMs: Long, lyricLine: String, lyricNextLine: String) {
        val tick = WidgetProgress.current ?: return
        WidgetProgress.current =
            tick.copy(positionMs = positionMs, lyricLine = lyricLine, lyricNextLine = lyricNextLine)
        push(placed(progressWidgets))
    }

    /** Written and pushed separately from playback state, and only when it differs. */
    suspend fun setBackgroundTransparency(percent: Int) {
        if (context.widgetDataStore.data.first()[WidgetStateKeys.BACKGROUND_TRANSPARENCY] == percent) return
        context.widgetDataStore.edit { it[WidgetStateKeys.BACKGROUND_TRANSPARENCY] = percent }
        push(placed(allWidgets))
    }

    /** A full reset: the widgets forget the last track, its cover and their look, and draw empty. */
    suspend fun clear() {
        artworkMutex.withLock {
            withContext(Dispatchers.IO) { File(context.filesDir, WIDGET_ARTWORK_FILE).delete() }
            lastCachedArtworkUri = ""
        }
        WidgetProgress.current = null
        context.widgetDataStore.edit { it.clear() }
        push(placed(allWidgets))
    }

    fun hasProgressWidgets(): Boolean = placed(progressWidgets).isNotEmpty()

    private fun MutablePreferences.writeProgress(positionMs: Long, lyricLine: String, lyricNextLine: String) {
        this[WidgetStateKeys.POSITION_MS] = positionMs
        this[WidgetStateKeys.LYRIC_LINE] = lyricLine
        this[WidgetStateKeys.LYRIC_NEXT_LINE] = lyricNextLine
    }

    private suspend fun push(targets: List<PlacedWidget>) {
        if (targets.isEmpty()) return
        val manager = GlanceAppWidgetManager(context)
        for (target in targets) {
            target.ids.forEach { target.widget.update(context, manager.getGlanceIdBy(it)) }
        }
    }

    private fun placed(widgets: List<WidgetBinding>): List<PlacedWidget> {
        val manager = AppWidgetManager.getInstance(context) ?: return emptyList()
        return widgets.mapNotNull { binding ->
            manager.getAppWidgetIds(ComponentName(context, binding.receiver))
                .takeIf { it.isNotEmpty() }
                ?.let { PlacedWidget(binding.widget(), it) }
        }
    }

    /** 256 px because a RemoteViews bitmap crosses Binder on every update; renamed into place for readers. */
    @VisibleForTesting
    internal suspend fun cacheArtworkForWidget(trackArtworkUri: String?) = artworkMutex.withLock {
        val artworkUri = trackArtworkUri.orEmpty()
        if (artworkUri == lastCachedArtworkUri) return@withLock
        if (lastCachedArtworkUri == null && artworkFileHolds(artworkUri, context.widgetDataStore.data.first())) {
            lastCachedArtworkUri = artworkUri
            return@withLock
        }
        val artFile = File(context.filesDir, WIDGET_ARTWORK_FILE)
        val written = artworkUri.isNotBlank() && withContext(Dispatchers.IO) { writeArtwork(artworkUri, artFile) }
        if (!written) withContext(Dispatchers.IO) { artFile.delete() }
        // Widgets reload the file when this key changes, so it is written only once the file is in place.
        context.widgetDataStore.edit { it[WidgetStateKeys.ARTWORK_FILE_URI] = artworkUri.takeIf { written }.orEmpty() }
        lastCachedArtworkUri = artworkUri
    }

    // Whatever a content URI or a decoder throws, the widget draws its placeholder instead.
    @Suppress("TooGenericExceptionCaught")
    private fun writeArtwork(artworkUri: String, artFile: File): Boolean {
        val part = File(artFile.path + ".part")
        return try {
            // Decoded from the stream at about the widget's size; the full cover is never held in memory.
            val decoded = decodeSampledBitmap(context, Uri.parse(artworkUri), WIDGET_ART_SIZE, DecodePolicy.CROP)
                ?: return false
            decoded.useShaped(WIDGET_ART_SIZE, DecodePolicy.CROP) { square ->
                FileOutputStream(part).use { square.compress(Bitmap.CompressFormat.JPEG, WIDGET_ART_QUALITY, it) }
            }
            part.renameTo(artFile)
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Widget cover not written for $artworkUri", e, ErrorCategory.PLAYBACK)
            part.delete()
            false
        }
    }

    private companion object {
        const val TAG = "WidgetPublisher"
    }
}

/** A widget and the manifest-declared receiver that owns its instances. */
private class WidgetBinding(val widget: () -> GlanceAppWidget, val receiver: Class<*>)

private class PlacedWidget(val widget: GlanceAppWidget, val ids: IntArray)

private val fullWidget = WidgetBinding(::FullWidget, FullWidgetReceiver::class.java)

private val progressWidgets = listOf(
    WidgetBinding(::LargeWidget, LargeWidgetReceiver::class.java),
    fullWidget,
)

private val allWidgets = listOf(
    WidgetBinding(::MiniWidget, MiniWidgetReceiver::class.java),
    WidgetBinding(::StandardWidget, StandardWidgetReceiver::class.java),
) + progressWidgets

private const val WIDGET_ART_SIZE = 256
private const val WIDGET_ART_QUALITY = 85
