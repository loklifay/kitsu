package dev.loklifay.kitsu.service.cast

import android.content.res.AssetFileDescriptor
import android.media.MediaExtractor
import android.media.MediaFormat
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.selectFirstAudioTrack
import dev.loklifay.kitsu.util.withMediaExtractor
import java.io.File

/**
 * The extension decides, except `.m4a`/`.mp4`, where [MediaExtractor] reads the codec (AAC plays, ALAC does
 * not). An unreadable file counts as playable: a false warning is worse than none.
 */
fun castCanPlay(file: File): Boolean {
    val extension = file.extension.lowercase()
    if (!castSupportsExtension(extension)) return false
    return extension !in MP4_CONTAINERS || audioCodecOf(file) in CASTABLE_MP4_CODECS
}

/** False for a document that cannot be served. Blocking. */
fun castCanPlay(document: CastSource.Document, documents: CastDocuments): Boolean {
    val contentType = castContentTypeOf(document.mimeType) ?: return false
    return documents.open(document.uri)?.use { descriptor ->
        contentType.toString() != MP4_CONTENT_TYPE || audioCodecOf(descriptor) in CASTABLE_MP4_CODECS
    } ?: false
}

@Suppress("TooGenericExceptionCaught") // as for a file: a failed probe must not fail the check
private fun audioCodecOf(descriptor: AssetFileDescriptor): String? = try {
    withMediaExtractor(descriptor) { it.selectFirstAudioTrack()?.getString(MediaFormat.KEY_MIME) }
} catch (e: Exception) {
    KitsuLog.w(TAG, "Could not read the codec of a document", e, category = ErrorCategory.PLAYBACK)
    null
}

@Suppress("TooGenericExceptionCaught") // an unreadable or malformed file must not fail the check
private fun audioCodecOf(file: File): String? = try {
    withMediaExtractor(file.absolutePath) { it.selectFirstAudioTrack()?.getString(MediaFormat.KEY_MIME) }
} catch (e: Exception) {
    KitsuLog.w(TAG, "Could not read the codec of ${file.name}", e, category = ErrorCategory.PLAYBACK)
    null
}

private const val TAG = "CastFormatSupport"
private const val MP4_CONTENT_TYPE = "audio/mp4"
private val MP4_CONTAINERS = setOf("m4a", "mp4")

/** Null means the probe failed; treat it as playable rather than warn about a whole library. */
private val CASTABLE_MP4_CODECS = setOf(MediaFormat.MIMETYPE_AUDIO_AAC, null)
