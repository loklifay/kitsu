package dev.loklifay.kitsu.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * True when the app may write anywhere on shared storage without MediaStore. Every caller has a
 * MediaStore path for when it is not granted.
 */
fun Context.hasAllFilesAccess(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    Environment.isExternalStorageManager()
} else {
    ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
}

/** The app's own folder under Music: where Wi-Fi uploads land, and the whole library in the "app folder" scan mode. */
const val APP_MUSIC_FOLDER_NAME = "Kitsu"

fun appMusicFolder(): File =
    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), APP_MUSIC_FOLDER_NAME)

/** The MediaStore entry of an audio file, the handle every write consent is asked for; null when not indexed. */
fun Context.audioContentUriOf(filePath: String): Uri? {
    contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.Media._ID),
        "${MediaStore.Audio.Media.DATA} = ?",
        arrayOf(filePath),
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
            return Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
        }
    }
    return null
}

/**
 * True when Android 11+ requires consent to rewrite [file] through [mediaUri].
 * The probe opens the file without truncating it.
 */
fun Context.needsWriteConsent(file: File, mediaUri: Uri): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || file.canWrite()) return false
    return try {
        contentResolver.openFileDescriptor(mediaUri, "rw")?.close()
        false
    } catch (_: SecurityException) {
        true
    } catch (_: IOException) {
        false
    }
}

/** What decides how a file is deleted, held so the decision can be tested off the device. */
@Singleton
class SharedStorage @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** Below Android 11, or with all-files access, a delete needs no system dialog: Kitsu asks itself. */
    fun deletesDirectly(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || context.hasAllFilesAccess()

    fun audioContentUriOf(filePath: String): Uri? = context.audioContentUriOf(filePath)
}

/**
 * Whether [path] is [folder] or lies under it. Matches whole segments, so `/…/Music` does not hold
 * `/…/MusicVideos`; a trailing separator on [folder] is ignored.
 */
fun isInsideFolder(path: String, folder: String): Boolean {
    val root = folder.trimEnd(File.separatorChar)
    return path == root || path.startsWith(root + File.separatorChar)
}

/** [paths] with every one at or under [from] re-rooted at [to]. */
fun movedUnder(paths: List<String>, from: String, to: String): List<String> {
    val root = from.trimEnd(File.separatorChar)
    val target = to.trimEnd(File.separatorChar)
    return paths.map { path -> if (isInsideFolder(path, root)) target + path.removePrefix(root) else path }
}
