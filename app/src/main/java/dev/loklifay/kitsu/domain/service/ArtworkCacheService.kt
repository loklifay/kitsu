package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.compressWebp
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.embeddedPictureOf
import dev.loklifay.kitsu.util.md5Hex
import dev.loklifay.kitsu.util.scaleToMax
import dev.loklifay.kitsu.util.toArtworkUri
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Embedded covers a scan extracts, as WebP in `filesDir` named by the picture's hash. Rows point at
 * them, so they are not a cache: a file goes only once unreferenced ([deleteUnreferenced]).
 */
@Singleton
class ArtworkCacheService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: KitsuDatabase,
    private val trackDao: TrackDao,
    private val albumDao: AlbumDao,
    energySavingManager: EnergySavingManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Only "disk" extracts; "off" and energy saving's "ram" add nothing. */
    private val coverMode = energySavingManager.effectivePerformancePreferences
        .map { it.coverCacheMode }
        .stateIn(scope, SharingStarted.Eagerly, EXTRACTING_MODE)

    private val storeDir: File by lazy {
        File(context.filesDir, Constants.ARTWORK_STORE_DIR).also { it.mkdirs() }
    }

    /** Keeps a sweep from running between the legacy move and the row updates that follow it. */
    private val sweepLock = Mutex()

    /** Null when the file has no cover or covers are not being extracted. */
    // MediaMetadataRetriever throws unchecked on any file it cannot open.
    @Suppress("TooGenericExceptionCaught")
    fun extractAndCache(filePath: String): String? {
        if (coverMode.value != EXTRACTING_MODE) return null
        val picture = try {
            embeddedPictureOf(filePath)
        } catch (e: RuntimeException) {
            KitsuLog.i(TAG, "No cover read from $filePath: ${e.message}")
            null
        } ?: return null

        val target = File(storeDir, "${picture.md5Hex()}.webp")
        // Touched so a concurrent sweep counts it as fresh.
        if (target.exists() && target.setLastModified(System.currentTimeMillis())) return target.toArtworkUri()
        return if (writeCover(picture, target)) target.toArtworkUri() else null
    }

    private fun writeCover(picture: ByteArray, target: File): Boolean {
        val bitmap = decodeSampledBitmap(picture, MAX_ARTWORK_SIZE) ?: return false
        val scaled = scaleToMax(bitmap, MAX_ARTWORK_SIZE)
        return try {
            writeAtomically(target) { out -> scaled.compressWebp(ARTWORK_QUALITY, out) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Failed to store the cover ${target.name}", e, category = ErrorCategory.FILE_SYSTEM)
            false
        } finally {
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
    }

    /** For an already encoded picture, such as a cover set in the tag editor. */
    fun storeEncoded(encoded: ByteArray, extension: String): String? {
        val target = File(storeDir, "${encoded.md5Hex()}.$extension")
        if (target.exists() && target.setLastModified(System.currentTimeMillis())) return target.toArtworkUri()
        val written = try {
            writeAtomically(target) { out ->
                out.write(encoded)
                true
            }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Failed to store a cover", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
        return if (written) target.toArtworkUri() else null
    }

    /** Deletes stored covers no row points at; a recent one may belong to a row not written yet. */
    suspend fun deleteUnreferenced() = sweepLock.withLock {
        val referenced = trackDao.getReferencedArtworkUris().toHashSet()
        val settled = System.currentTimeMillis() - SWEEP_GRACE_MS
        withContext(Dispatchers.IO) {
            storeDir.listFiles()
                ?.filter { it.lastModified() < settled && it.toArtworkUri() !in referenced }
                ?.forEach { it.delete() }
        }
    }

    suspend fun getStoredBytes(): Long = withContext(Dispatchers.IO) {
        storeDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        storeDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Moves covers out of the legacy cache directory, where "clear cache" deletes files rows point at.
     * Rows whose file is already gone lose the URI so the next full scan extracts the cover again.
     */
    suspend fun migrateLegacyCache() = sweepLock.withLock {
        val legacyDir = File(context.cacheDir, LEGACY_CACHE_DIR)
        if (!legacyDir.isDirectory) return@withLock
        try {
            moveLegacyCache(legacyDir)
        } catch (e: SQLiteException) {
            KitsuLog.e(TAG, "Moving the cover cache failed; retried on the next start", e, ErrorCategory.DATABASE)
        }
    }

    private suspend fun moveLegacyCache(legacyDir: File) {
        val legacyPrefix = "${Uri.fromFile(legacyDir)}/"
        val storePrefix = "${Uri.fromFile(storeDir)}/"
        val lost = withContext(Dispatchers.IO) {
            trackDao.getReferencedArtworkUris()
                .filter { it.startsWith(legacyPrefix) }
                .filterNot { uri -> moveIntoStore(File(legacyDir, uri.removePrefix(legacyPrefix))) }
        }
        database.withTransaction {
            for (uri in lost) {
                trackDao.clearArtworkUri(uri)
                albumDao.clearArtworkUri(uri)
            }
            trackDao.rebaseArtworkUris(legacyPrefix, storePrefix)
            albumDao.rebaseArtworkUris(legacyPrefix, storePrefix)
        }
        withContext(Dispatchers.IO) { legacyDir.deleteRecursively() }
        KitsuLog.i(TAG, "Moved the cover cache into the store; ${lost.size} covers were already gone")
    }

    private fun moveIntoStore(file: File): Boolean {
        val target = File(storeDir, file.name)
        return target.exists() || (file.isFile && file.renameTo(target))
    }

    private companion object {
        const val TAG = "ArtworkStore"
        const val EXTRACTING_MODE = "disk"
        const val LEGACY_CACHE_DIR = "artwork_cache"
        const val MAX_ARTWORK_SIZE = 512
        const val ARTWORK_QUALITY = 80
        const val SWEEP_GRACE_MS = 10 * 60 * 1000L
    }
}
