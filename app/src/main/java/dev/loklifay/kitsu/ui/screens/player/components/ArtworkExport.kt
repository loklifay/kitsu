package dev.loklifay.kitsu.ui.screens.player.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.insertPending
import dev.loklifay.kitsu.util.newShareFolder
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A cover can be a file, a MediaStore thumbnail or an embedded tag; Coil reads all of them. */
private suspend fun decodeArtwork(context: Context, artworkUri: String): Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(artworkUri)
        .allowHardware(false)
        .build()
    return SingletonImageLoader.get(context).execute(request).image?.toBitmap()
}

/** Saves the cover to Pictures/Kitsu; false when it could not be read or written. */
suspend fun saveArtworkToGallery(context: Context, artworkUri: String, title: String): Boolean {
    val bitmap = decodeArtwork(context, artworkUri) ?: return false
    return withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${fileSafe(title)}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        val write = { out: OutputStream -> bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM_DIRECTORY")
            context.insertPending(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values, write) != null
        } else {
            insertBeforeQ(context, values, write)
        }
    }
}

/** Android 8-9 have no pending rows, so a failed write deletes the row. */
private fun insertBeforeQ(context: Context, values: ContentValues, write: (OutputStream) -> Boolean): Boolean {
    val resolver = context.contentResolver
    val target = try {
        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    } catch (e: SecurityException) {
        // Writing to Pictures there needs a storage permission the app does not hold.
        KitsuLog.w(TAG, "Saving a cover was refused", e)
        null
    } ?: return false
    val written = try {
        resolver.openOutputStream(target)?.use(write) == true
    } catch (e: IOException) {
        KitsuLog.w(TAG, "Writing a cover to $target failed", e)
        false
    }
    if (!written) resolver.delete(target, null, null)
    return written
}

suspend fun shareArtwork(context: Context, artworkUri: String, title: String): Boolean {
    val bitmap = decodeArtwork(context, artworkUri) ?: return false
    val file = withContext(Dispatchers.IO) {
        try {
            val directory = newShareFolder(File(context.cacheDir, SHARE_DIRECTORY), SHARE_KEEP_MS)
            File(directory, "${fileSafe(title)}.jpg").also { out ->
                out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Preparing a cover to share failed", e)
            null
        }
    } ?: return false
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.artwork_share)))
    return true
}

private fun fileSafe(title: String): String =
    title.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifEmpty { "cover" }.take(MAX_NAME_LENGTH)

private const val TAG = "ArtworkExport"
private const val ALBUM_DIRECTORY = "Kitsu"
private const val SHARE_DIRECTORY = "shared_art"
private const val SHARE_KEEP_MS = 60 * 60 * 1000L
private const val JPEG_QUALITY = 95
private const val MAX_NAME_LENGTH = 80
