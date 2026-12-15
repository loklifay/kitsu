package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.PlaylistShortcut
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.util.DecodePolicy
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.shaped
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Launcher shortcuts for playlists: the app-icon long-press menu and pinned home-screen icons.
 */
@Singleton
class PlaylistShortcutService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playlistDao: PlaylistDao,
) {

    /** Many third-party launchers do not support pinning. */
    fun canPin(): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    suspend fun pinToHomeScreen(playlistId: Long): Boolean {
        val playlist = playlistDao.getShortcutPlaylist(playlistId) ?: return false
        if (!canPin()) return false
        val shortcut = withContext(Dispatchers.IO) { buildShortcut(playlist) }
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcut, null) }
            .onFailure { KitsuLog.w(TAG, "The launcher refused to pin a playlist", it) }
            .getOrDefault(false)
    }

    /** Keeps launcher and pinned shortcuts in step with the stored playlists; runs until cancelled. */
    suspend fun followPlaylists(): Unit = withContext(Dispatchers.IO) {
        launch { playlistDao.observeShortcutPlaylists(MAX_DYNAMIC_SHORTCUTS).distinctUntilChanged().collect(::publish) }
        launch { playlistDao.observeStoredIds().distinctUntilChanged().collect { disableGone(it.toSet()) } }
    }

    private fun publish(playlists: List<PlaylistShortcut>) {
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, playlists.map(::buildShortcut)) }
            .onSuccess { accepted -> if (!accepted) KitsuLog.w(TAG, "The playlist shortcuts were rate-limited") }
            .onFailure { KitsuLog.w(TAG, "The launcher refused the playlist shortcuts", it) }
    }

    /** An app cannot remove a pinned shortcut, only disable it with a message. */
    private fun disableGone(storedIds: Set<Long>) {
        runCatching {
            val gone = context.getSystemService(ShortcutManager::class.java).pinnedShortcuts
                .filter { it.isEnabled && it.playlistId?.let { id -> id !in storedIds } == true }
                .map { it.id }
            if (gone.isEmpty()) return
            ShortcutManagerCompat.disableShortcuts(context, gone, context.getString(R.string.playlist_shortcut_gone))
        }.onFailure { KitsuLog.w(TAG, "Could not disable the icons of deleted playlists", it) }
    }

    private val ShortcutInfo.playlistId: Long?
        get() = id.takeIf { it.startsWith(SHORTCUT_PREFIX) }?.removePrefix(SHORTCUT_PREFIX)?.toLongOrNull()

    private fun buildShortcut(playlist: PlaylistShortcut): ShortcutInfoCompat {
        // Not ACTION_VIEW: the activity treats VIEW as "open this audio file" and errors without a data URI.
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_PLAYLIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_PLAYLIST_ID, playlist.id)
            putExtra(EXTRA_PLAYLIST_IS_SMART, playlist.isSmart)
        }
        return ShortcutInfoCompat.Builder(context, "$SHORTCUT_PREFIX${playlist.id}")
            .setShortLabel(playlist.name.take(SHORT_LABEL_LIMIT))
            .setLongLabel(playlist.name.take(LONG_LABEL_LIMIT))
            .setIcon(shortcutIcon(playlist))
            .setIntent(intent)
            .build()
    }

    private fun shortcutIcon(playlist: PlaylistShortcut): IconCompat {
        val bitmap = playlist.coverUri?.let(::loadBitmap) ?: glyphBitmap(playlist)
        return bitmap?.let(IconCompat::createWithAdaptiveBitmap)
            ?: IconCompat.createWithResource(context, R.mipmap.ic_launcher)
    }

    /** The playlist's own glyph on the launcher icon's white, sized to the adaptive safe zone. */
    private fun glyphBitmap(playlist: PlaylistShortcut): Bitmap? {
        val glyph = ContextCompat.getDrawable(
            context,
            CollectionIcon.forPlaylist(playlist.icon, playlist.isSmart).drawable,
        )?.mutate() ?: return null
        val icon = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        canvas.drawColor(Color.WHITE)
        val inset = (ICON_SIZE * (1 - GLYPH_SHARE) / 2).toInt()
        glyph.setTint(GLYPH_COLOR)
        glyph.setBounds(inset, inset, ICON_SIZE - inset, ICON_SIZE - inset)
        glyph.draw(canvas)
        return icon
    }

    /** Square and no bigger than an adaptive icon: an unsampled 3000 px cover would be decoded in full. */
    private fun loadBitmap(uri: String): Bitmap? {
        val decoded = try {
            decodeSampledBitmap(context, Uri.parse(uri), ICON_SIZE, DecodePolicy.CROP)
        } catch (e: IOException) {
            KitsuLog.i(TAG, "No shortcut icon from $uri: ${e.message}")
            null
        } catch (e: SecurityException) {
            KitsuLog.i(TAG, "No shortcut icon from $uri: ${e.message}")
            null
        } ?: return null
        return decoded.shaped(ICON_SIZE, DecodePolicy.CROP)
    }

    companion object {
        const val ACTION_OPEN_PLAYLIST = "dev.loklifay.kitsu.action.OPEN_PLAYLIST"
        const val EXTRA_PLAYLIST_ID = "dev.loklifay.kitsu.extra.PLAYLIST_ID"
        const val EXTRA_PLAYLIST_IS_SMART = "dev.loklifay.kitsu.extra.PLAYLIST_IS_SMART"
        private const val TAG = "PlaylistShortcuts"
        private const val SHORTCUT_PREFIX = "playlist_"
        private const val MAX_DYNAMIC_SHORTCUTS = 4
        private const val SHORT_LABEL_LIMIT = 16
        private const val LONG_LABEL_LIMIT = 40

        /** 108 dp at xxxhdpi, the full canvas of an adaptive icon. */
        private const val ICON_SIZE = 432
        private const val GLYPH_SHARE = 0.34f
        private const val GLYPH_COLOR = 0xFF1C1B1F.toInt()
    }
}
