package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.util.DecodePolicy
import dev.loklifay.kitsu.util.KeyedMutex
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.embeddedPictureOf
import dev.loklifay.kitsu.util.encodeScaled
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The covers the Wi-Fi server sends: the web list asks for one per row, every time it scrolls. */
@Singleton
class WifiArtwork @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val cache = object : LruCache<String, ByteArray>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    private val renders = KeyedMutex<String>()

    fun clear() = cache.evictAll()

    /** A JPEG of [track]'s cover at most [targetSize] wide, or null when it has none. Call off the main thread. */
    suspend fun render(track: TrackEntity, targetSize: Int): ByteArray? {
        val fromUri = track.artworkUri?.let { uri ->
            renderCached(track.id, uriKey(uri, targetSize), targetSize) {
                decodeSampledBitmap(context, Uri.parse(uri), targetSize, DecodePolicy.FIT)
            }
        }
        return fromUri ?: renderCached(track.id, embeddedKey(File(track.filePath), targetSize), targetSize) {
            embeddedPictureOf(track.filePath)?.let { decodeSampledBitmap(it, targetSize, DecodePolicy.FIT) }
        }
    }

    /** One render per key at a time: the rows of an album ask for their shared cover together. */
    private suspend fun renderCached(trackId: Long, key: String, targetSize: Int, decode: () -> Bitmap?): ByteArray? {
        cache.get(key)?.let { return it }
        return renders.withLock(key) {
            cache.get(key) ?: decodeOrNull(trackId, decode)
                ?.encodeScaled(targetSize, Bitmap.CompressFormat.JPEG, JPEG_QUALITY)
                ?.also { cache.put(key, it) }
        }
    }

    // MediaMetadataRetriever throws unchecked on a file it cannot open; the row then has no picture.
    @Suppress("TooGenericExceptionCaught")
    private fun decodeOrNull(trackId: Long, decode: () -> Bitmap?): Bitmap? = try {
        decode()
    } catch (e: IOException) {
        KitsuLog.i(TAG, "No artwork for track $trackId: ${e.message}")
        null
    } catch (e: RuntimeException) {
        KitsuLog.i(TAG, "No artwork for track $trackId: ${e.message}")
        null
    }

    internal companion object {
        /** A cover file is named by its content, so every track pointing at it shares one render. */
        fun uriKey(artworkUri: String, size: Int): String = "$artworkUri:$size"

        /** A picture inside the audio changes only with the file, so a rewrite gets a new key. */
        fun embeddedKey(audio: File, size: Int): String {
            val version = FileVersion.of(audio)
            return "${audio.path}:${version.length}:${version.lastModified}:$size"
        }

        private const val TAG = "WifiArtwork"
        private const val JPEG_QUALITY = 82
        private const val CACHE_BYTES = 4 * 1024 * 1024
    }
}
