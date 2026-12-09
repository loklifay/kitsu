package dev.loklifay.kitsu.service

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.scanner.NO_ARTIST
import dev.loklifay.kitsu.data.scanner.cleanMetadata
import dev.loklifay.kitsu.data.scanner.parseTagNumber
import dev.loklifay.kitsu.data.scanner.parseTagYear
import dev.loklifay.kitsu.data.scanner.resolveTitle
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.displayNameOf
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns files from "open with" or SEND intents into [Track]s and checks a file is readable; blocking, so apart from
 * [PlaybackManager].
 */
@Singleton
class ExternalMediaResolver @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** Negative, so it never meets a library id, and unique per process: per-track UI state is keyed by id. */
    private val nextSyntheticId = AtomicLong(-1L)

    /** A queue [Track] for an external URI, or a stub when the retriever fails. Blocking. */
    @Suppress("TooGenericExceptionCaught")
    fun parseUri(uri: Uri): Track {
        val syntheticId = nextSyntheticId.getAndDecrement()
        val displayName = context.displayNameOf(uri) ?: uri.lastPathSegment ?: context.getString(R.string.unknown_title)
        val retriever = MediaMetadataRetriever()
        return try {
            when (uri.scheme) {
                "file" -> retriever.setDataSource(uri.path)
                "http", "https" -> retriever.setDataSource(uri.toString(), emptyMap<String, String>())
                else -> retriever.setDataSource(context, uri)
            }
            // Externally opened files skip the scanner, so its own reading of the tags applies here as well.
            val title = resolveTitle(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                displayName.substringBeforeLast('.'),
            )
            val albumArtist = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                default = null,
            )
            val artist = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                default = albumArtist ?: NO_ARTIST,
            ) ?: NO_ARTIST
            val album = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                default = null,
            )
            val genre = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                default = null,
            )
            val year = parseTagYear(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR))
            val trackNumber = parseTagNumber(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
            )
            val discNumber = parseTagNumber(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER))
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)

            Track(
                id = syntheticId,
                title = title,
                artist = artist,
                albumArtist = albumArtist,
                album = album,
                genre = genre,
                year = year,
                trackNumber = trackNumber,
                discNumber = discNumber,
                duration = durationMs,
                filePath = uri.toString(),
                fileName = displayName,
                fileSize = 0L,
                mimeType = mime,
                artworkUri = cacheArtwork(retriever, uri),
            )
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Could not read tags of $uri", e, category = ErrorCategory.PLAYBACK)
            Track(
                id = syntheticId,
                title = displayName.substringBeforeLast('.'),
                artist = "",
                duration = 0L,
                filePath = uri.toString(),
                fileName = displayName,
                fileSize = 0L,
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Whether [track]'s file can be read: a plain path, or a `content://`/`file://` URI from "open with". Blocking. */
    @Suppress("TooGenericExceptionCaught")
    fun isAccessible(track: Track): Boolean {
        val path = track.filePath
        if (path.isBlank()) return false
        return try {
            when {
                path.startsWith("content://") || path.startsWith("file://") -> {
                    context.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")
                        ?.use { true } ?: false
                }

                else -> {
                    val file = File(path)
                    file.exists() && file.canRead() && file.length() > 0
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Takes a persistable read grant where the provider allows one, so the URI survives a restart. */
    fun takeReadPermission(uri: Uri) {
        if (uri.scheme != "content") return
        // Non-persistable URIs fail here; the immediate read grant still covers this session.
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    /**
     * Saves the embedded artwork of [retriever] to the cache directory as a `file://` URI, once per
     * source URI.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun cacheArtwork(retriever: MediaMetadataRetriever, source: Uri): String? {
        val bytes = try {
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val dir = File(context.cacheDir, EXTERNAL_ARTWORK_DIR).apply { mkdirs() }
            val name = source.toString().hashCode().toString().replace('-', '_') + ".jpg"
            val file = File(dir, name)
            if (!file.exists()) {
                file.writeBytes(bytes)
                evictOverBudget(dir)
            }
            "file://${file.absolutePath}"
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Could not cache the artwork of $source", e, category = ErrorCategory.PLAYBACK)
            null
        }
    }

    /** Artwork of files opened from outside the library. Counted and cleared with the other caches. */
    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        File(context.cacheDir, EXTERNAL_ARTWORK_DIR).listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearCache() {
        File(context.cacheDir, EXTERNAL_ARTWORK_DIR).listFiles()?.forEach { it.delete() }
    }

    /** A budget of its own: one-off external files must not compete with the library's artwork. */
    @Synchronized
    private fun evictOverBudget(dir: File) {
        val files = dir.listFiles() ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_EXTERNAL_ARTWORK_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalBytes <= MAX_EXTERNAL_ARTWORK_BYTES * CACHE_SWEEP_TARGET) break
            totalBytes -= file.length()
            file.delete()
        }
    }
}

private const val EXTERNAL_ARTWORK_DIR = "external_artwork"
private const val MAX_EXTERNAL_ARTWORK_BYTES = 16L * 1024L * 1024L

/** Evict down to this share of the limit so the next writes do not trigger a sweep again. */
private const val CACHE_SWEEP_TARGET = 0.8

private const val TAG = "ExternalMediaResolver"
