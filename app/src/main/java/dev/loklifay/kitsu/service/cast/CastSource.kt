package dev.loklifay.kitsu.service.cast

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.util.Constants
import io.ktor.http.ContentType
import java.io.File

/** The source of a queue item, as [CastMediaServer] publishes it. */
sealed interface CastSource {
    val key: String

    /** Cast receivers pick the decoder by content type, so a wrong type plays silence. */
    val contentType: ContentType

    data class LocalFile(val file: File) : CastSource {
        override val key: String get() = file.absolutePath
        override val contentType: ContentType get() = castContentType(file)
    }

    /** A document opened from another app. Its URI has no extension, so the type comes from its tags. */
    data class Document(val uri: Uri, val mimeType: String?) : CastSource {
        override val key: String get() = uri.toString()
        override val contentType: ContentType get() = castContentTypeOf(mimeType) ?: ContentType.Application.OctetStream
    }

    companion object {
        /** Null for an item without a file, such as a radio stream. */
        fun of(item: MediaItem): CastSource? {
            val extras = item.mediaMetadata.extras ?: return null
            val path = extras.getString(Constants.EXTRA_FILE_PATH)?.takeIf(String::isNotEmpty) ?: return null
            return when {
                path.startsWith("content://") -> Document(path.toUri(), extras.getString(Constants.EXTRA_MIME_TYPE))
                path.startsWith("file://") -> path.toUri().path?.let { LocalFile(File(it)) }
                else -> LocalFile(File(path))
            }
        }
    }
}
