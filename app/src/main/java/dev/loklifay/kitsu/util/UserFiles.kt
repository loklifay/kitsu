package dev.loklifay.kitsu.util

import android.content.ContentResolver
import android.net.Uri
import dev.loklifay.kitsu.domain.model.ErrorCategory
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Null, logged, on failure. */
// The boundary to another app's provider: whatever it throws is a failed file, not a crash.
@Suppress("TooGenericExceptionCaught")
suspend fun <T : Any> userFile(
    tag: String,
    what: String,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: suspend () -> T?,
): T? = withContext(dispatcher) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.w(tag, "$what failed", e, category = ErrorCategory.FILE_SYSTEM)
        null
    }
}

/** The stream a write goes to: a provider that hands back none has refused the write, not taken an empty one. */
fun ContentResolver.requireOutputStream(uri: Uri): OutputStream =
    openOutputStream(uri) ?: throw IOException("No stream for $uri")
