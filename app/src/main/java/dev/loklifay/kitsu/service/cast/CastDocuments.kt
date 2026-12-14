package dev.loklifay.kitsu.service.cast

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import java.io.FileInputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

/** Opens other apps' documents for a Cast device, which reads them in ranges. */
@Singleton
class CastDocuments @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** Null for a document that is gone, refused or a pipe without length and seeking. Blocking. */
    @Suppress("TooGenericExceptionCaught") // another app's provider can throw anything
    fun open(uri: Uri): AssetFileDescriptor? = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.let { descriptor ->
            descriptor.takeIf { it.length > 0 && it.isSeekable() } ?: null.also { descriptor.close() }
        }
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Could not open a document for casting", e, category = ErrorCategory.PLAYBACK)
        null
    }

    private fun AssetFileDescriptor.isSeekable(): Boolean = try {
        FileInputStream(fileDescriptor).channel.position(startOffset)
        true
    } catch (_: IOException) {
        false
    }

    private companion object {
        const val TAG = "CastDocuments"
    }
}

/** A document's bytes, whole or in ranges. Every read opens and closes its own descriptor. */
internal class DocumentContent(
    override val contentLength: Long,
    override val contentType: ContentType,
    private val scope: CoroutineScope,
    private val open: () -> AssetFileDescriptor?,
) : OutgoingContent.ReadChannelContent() {

    override fun readFrom(): ByteReadChannel = readFrom(0 until contentLength)

    override fun readFrom(range: LongRange): ByteReadChannel = scope.writer {
        val descriptor = open() ?: throw IOException("The document is no longer readable")
        descriptor.use {
            val input = FileInputStream(it.fileDescriptor)
            input.channel.position(it.startOffset + range.first)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var left = range.last - range.first + 1
            while (left > 0) {
                val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (read < 0) break
                channel.writeFully(buffer, 0, read)
                left -= read
            }
        }
    }.channel
}
