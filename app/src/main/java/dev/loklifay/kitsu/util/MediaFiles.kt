package dev.loklifay.kitsu.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

fun audioMimeTypeOf(extension: String): String = when (extension.lowercase()) {
    "mp3" -> "audio/mpeg"
    "flac" -> "audio/flac"
    "m4a", "mp4", "alac" -> "audio/mp4"
    "aac" -> "audio/aac"
    "ogg", "opus" -> "audio/ogg"
    "wav" -> "audio/x-wav"
    "aiff" -> "audio/aiff"
    else -> "audio/*"
}

/** The file behind a MediaStore row; null when MediaStore hides the path. */
@Suppress("DEPRECATION") // DATA is still how the rest of the app addresses a file
fun Context.pathOfContentUri(uri: Uri): String? = try {
    contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
} catch (e: SecurityException) {
    KitsuLog.w("MediaFiles", "Cannot read the path of $uri", e, category = ErrorCategory.FILE_SYSTEM)
    null
}

/**
 * Inserts a pending MediaStore row, lets [write] fill it and publishes it.
 * Null when a step fails; the row is deleted then, as when [write] returns false or throws an [IOException].
 */
@RequiresApi(Build.VERSION_CODES.Q)
inline fun Context.insertPending(collection: Uri, values: ContentValues, write: (OutputStream) -> Boolean): Uri? {
    values.put(MediaStore.MediaColumns.IS_PENDING, 1)
    val resolver = contentResolver
    val uri = try {
        resolver.insert(collection, values)
    } catch (e: IllegalArgumentException) {
        // MediaStore keeps each media type to its standard folders; anywhere else is refused here.
        val folder = values.getAsString(MediaStore.MediaColumns.RELATIVE_PATH)
        KitsuLog.i("MediaFiles", "MediaStore refused $folder: ${e.message}")
        null
    } ?: return null
    val written = try {
        resolver.openOutputStream(uri)?.use(write) == true
    } catch (e: IOException) {
        KitsuLog.w("MediaFiles", "Writing $uri failed", e, category = ErrorCategory.FILE_SYSTEM)
        false
    }
    if (written && resolver.publishPending(uri)) return uri
    resolver.delete(uri, null, null)
    return null
}

/** False when MediaStore leaves the row pending, hidden from other apps until it expires. */
@PublishedApi
@RequiresApi(Build.VERSION_CODES.Q)
internal fun ContentResolver.publishPending(uri: Uri): Boolean {
    val published = try {
        update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1
    } catch (e: IllegalStateException) {
        KitsuLog.w("MediaFiles", "Publishing $uri failed", e, category = ErrorCategory.FILE_SYSTEM)
        return false
    } catch (e: IllegalArgumentException) {
        KitsuLog.w("MediaFiles", "Publishing $uri failed", e, category = ErrorCategory.FILE_SYSTEM)
        return false
    }
    if (!published) KitsuLog.w("MediaFiles", "$uri was not published", category = ErrorCategory.FILE_SYSTEM)
    return published
}

/** "[base].[extension]", or "[base] 2.[extension]" and on, whichever [isTaken] does not claim first. */
fun uniqueFileName(base: String, extension: String, isTaken: (String) -> Boolean): String {
    val suffix = if (extension.isBlank()) "" else ".$extension"
    var name = "$base$suffix"
    var counter = 2
    while (isTaken(name)) name = "$base ${counter++}$suffix"
    return name
}

fun uniqueFileName(folder: File, base: String, extension: String): String =
    uniqueFileName(base, extension) { File(folder, it).exists() }

/**
 * Writes [target] through a `.part` sibling renamed into place; a failed write leaves nothing behind.
 * False when [write] returned false or the rename failed.
 */
inline fun writeAtomically(target: File, write: (OutputStream) -> Boolean): Boolean =
    writeThroughPartial(target, write) { partial -> partial.renameTo(target) }

/** Like [writeAtomically], but false and [target] untouched when a file already holds its name. */
inline fun writeIfAbsent(target: File, write: (OutputStream) -> Boolean): Boolean =
    writeThroughPartial(target, write) { partial ->
        try {
            Files.move(partial.toPath(), target.toPath())
            true
        } catch (_: FileAlreadyExistsException) {
            false
        }
    }

/**
 * Moves [src] to a free [dest], across volumes as a copy. False leaves [src] in place, no copy behind, and a file
 * that took [dest] meanwhile untouched.
 */
fun moveFile(src: File, dest: File): Boolean {
    if (src.renameTo(dest)) return true
    return try {
        src.copyTo(dest)
        src.delete().also { if (!it) dest.delete() }
    } catch (_: kotlin.io.FileAlreadyExistsException) {
        false
    } catch (e: IOException) {
        KitsuLog.w("MediaFiles", "Moving ${src.name} failed", e, category = ErrorCategory.FILE_SYSTEM)
        dest.delete()
        false
    }
}

@PublishedApi
internal inline fun writeThroughPartial(
    target: File,
    write: (OutputStream) -> Boolean,
    publish: (partial: File) -> Boolean,
): Boolean {
    val partial = File(target.parentFile, "${target.name}$PARTIAL_SUFFIX")
    var done = false
    try {
        done = partial.outputStream().use(write) && publish(partial)
    } finally {
        if (!done) partial.delete()
    }
    return done
}

/** The cover embedded in [path], including one in raw AAC's ID3 tag, which the platform skips. */
fun embeddedPictureOf(path: String): ByteArray? =
    withMetadataRetriever(path) { it.embeddedPicture } ?: AudioTags.readHiddenFromPlatform(File(path))?.picture

inline fun <T> withMetadataRetriever(path: String, block: (MediaMetadataRetriever) -> T): T {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(path)
        return block(retriever)
    } finally {
        retriever.release()
    }
}

inline fun <T> withMediaExtractor(path: String, block: (MediaExtractor) -> T): T =
    withMediaExtractor({ it.setDataSource(path) }, block)

inline fun <T> withMediaExtractor(descriptor: AssetFileDescriptor, block: (MediaExtractor) -> T): T =
    withMediaExtractor({ it.setDataSource(descriptor) }, block)

inline fun <T> withMediaExtractor(setSource: (MediaExtractor) -> Unit, block: (MediaExtractor) -> T): T {
    val extractor = MediaExtractor()
    try {
        setSource(extractor)
        return block(extractor)
    } finally {
        extractor.release()
    }
}

const val PARTIAL_SUFFIX = ".part"
