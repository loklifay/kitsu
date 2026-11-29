package dev.loklifay.kitsu.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlin.coroutines.cancellation.CancellationException

/**
 * The name a picked document shows in the system picker (its last path segment is often an opaque
 * document id), or a file URI's file name; null when the provider has none. Off the main thread.
 */
// A provider is another app's code: a revoked or vanished document may throw anything from it.
@Suppress("TooGenericExceptionCaught")
fun Context.displayNameOf(uri: Uri): String? {
    if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment
    return try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.i("DisplayNames", "No display name for $uri: ${e.message}")
        null
    }
}
