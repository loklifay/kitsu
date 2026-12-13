package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.DecodePolicy
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.drawCentreCropped
import dev.loklifay.kitsu.util.recycleAfter
import dev.loklifay.kitsu.util.toArtworkUri
import dev.loklifay.kitsu.util.useShaped
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PlaylistCoverService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playlistDao: PlaylistDao,
) {
    private val coverDir: File
        get() = File(context.filesDir, COVER_DIR).also { it.mkdirs() }

    /** A square mosaic of up to four covers, each cropped to its tile. */
    suspend fun generateMosaic(artworkUris: List<String>, playlistId: Long): String? = withContext(Dispatchers.IO) {
        val bitmaps = artworkUris.take(MAX_TILES).mapNotNull { loadBitmap(Uri.parse(it)) }
        if (bitmaps.isEmpty()) return@withContext null
        try {
            Bitmap.createBitmap(MOSAIC_SIZE, MOSAIC_SIZE, Bitmap.Config.ARGB_8888).recycleAfter { mosaic ->
                val canvas = Canvas(mosaic)
                bitmaps.zip(tilesFor(bitmaps.size)).forEach { (bitmap, tile) -> canvas.drawCentreCropped(bitmap, tile) }
                saveCover(mosaic, playlistId, "mosaic")
            }
        } finally {
            bitmaps.forEach(Bitmap::recycle)
        }
    }

    suspend fun setCoverFromUri(sourceUri: Uri, playlistId: Long): String? = withContext(Dispatchers.IO) {
        val bitmap = loadBitmap(sourceUri) ?: return@withContext null
        bitmap.useShaped(MOSAIC_SIZE, DecodePolicy.CROP) { square -> saveCover(square, playlistId, "custom") }
    }

    /** A copy of the track's cover in the playlist's own store: the track's file goes with its last track. */
    suspend fun setCoverFromTrackArt(artworkUri: String, playlistId: Long): String? =
        setCoverFromUri(Uri.parse(artworkUri), playlistId)

    suspend fun resetCover(playlistId: Long) {
        playlistDao.updateCoverUri(playlistId, null)
        deleteUnreferenced()
    }

    /** Copies every playlist cover that still points into the library's artwork before that artwork is cleared. */
    suspend fun adoptBorrowedCovers() {
        val own = coverDir.toArtworkUri()
        playlistDao.getCovers()
            .filterNot { it.coverUri.startsWith(own) }
            .forEach { setCoverFromUri(Uri.parse(it.coverUri), it.id) }
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        coverDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Deletes cover files no playlist row points at; a duplicated playlist shares its original's file.
     * A file younger than [SWEEP_GRACE_MS] may belong to a row not yet written.
     */
    suspend fun deleteUnreferenced() {
        val referenced = playlistDao.getAllCoverUris().toHashSet()
        withContext(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - SWEEP_GRACE_MS
            coverDir.listFiles()
                ?.filter { it.lastModified() < cutoff && it.toArtworkUri() !in referenced }
                ?.forEach { it.delete() }
        }
    }

    private suspend fun saveCover(cover: Bitmap, playlistId: Long, kind: String): String? {
        val file = newCoverFile(playlistId, kind)
        val written = try {
            writeAtomically(file) { out -> cover.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Could not save the playlist cover", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
        if (!written) return null
        val uri = file.toArtworkUri()
        playlistDao.updateCoverUri(playlistId, uri)
        deleteUnreferenced()
        return uri
    }

    /**
     * The bytes of [coverUri] if it is this app's file; null past [MAX_BACKUP_COVER_BYTES].
     * Throws an [IOException] when the file exists and cannot be read.
     */
    suspend fun coverBytes(coverUri: String?): ByteArray? = withContext(Dispatchers.IO) {
        val file = coverUri?.let { Uri.parse(it).path }?.let(::File)?.takeIf { it.isFile } ?: return@withContext null
        if (file.length() > MAX_BACKUP_COVER_BYTES) {
            KitsuLog.w(
                TAG,
                "Playlist cover ${file.name} is too large for the backup",
                category = ErrorCategory.FILE_SYSTEM,
            )
            return@withContext null
        }
        file.readBytes()
    }

    suspend fun restoreCover(bytes: ByteArray, playlistId: Long): String? = withContext(Dispatchers.IO) {
        val file = newCoverFile(playlistId, "restored")
        val written = try {
            writeAtomically(file) { out ->
                out.write(bytes)
                true
            }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Could not restore the playlist cover", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
        if (!written) return@withContext null
        file.toArtworkUri().also { playlistDao.updateCoverUri(playlistId, it) }
    }

    /** A fresh name per save: the image loader caches by URI and would keep the previous cover. */
    private fun newCoverFile(playlistId: Long, kind: String): File =
        File(coverDir, "playlist_${playlistId}_${kind}_${System.currentTimeMillis()}.jpg")

    private fun loadBitmap(uri: Uri): Bitmap? = try {
        decodeSampledBitmap(context, uri, MOSAIC_SIZE, DecodePolicy.CROP)
    } catch (e: IOException) {
        KitsuLog.i(TAG, "Cannot read the cover $uri: ${e.message}")
        null
    } catch (e: SecurityException) {
        KitsuLog.i(TAG, "Cannot read the cover $uri: ${e.message}")
        null
    }

    private fun tilesFor(count: Int): List<Rect> {
        val size = MOSAIC_SIZE
        val half = size / 2
        return when (count) {
            1 -> listOf(Rect(0, 0, size, size))

            2 -> listOf(Rect(0, 0, half, size), Rect(half, 0, size, size))

            3 -> listOf(Rect(0, 0, half, size), Rect(half, 0, size, half), Rect(half, half, size, size))

            else -> listOf(
                Rect(0, 0, half, half),
                Rect(half, 0, size, half),
                Rect(0, half, half, size),
                Rect(half, half, size, size),
            )
        }
    }

    private companion object {
        const val TAG = "PlaylistCoverService"
        const val COVER_DIR = "playlist_covers"
        const val MOSAIC_SIZE = 512
        const val MAX_TILES = 4
        const val JPEG_QUALITY = 90
        const val SWEEP_GRACE_MS = 60_000L

        /** Covers this app saves are a few hundred kilobytes. */
        const val MAX_BACKUP_COVER_BYTES = 4L * 1024 * 1024
    }
}
