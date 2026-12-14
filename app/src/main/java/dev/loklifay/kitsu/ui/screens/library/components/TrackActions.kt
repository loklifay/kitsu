package dev.loklifay.kitsu.ui.screens.library.components

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.isShareable
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.audioContentUriOf
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reports a missing file; does nothing for a track without its own file. */
fun shareTrack(context: Context, track: Track) {
    if (!track.isShareable) return
    val file = File(track.filePath)
    if (!file.exists()) {
        ToastManager.show(context.getString(R.string.playback_error_open_failed), ToastType.ERROR)
        return
    }
    shareAudioFile(context, file, track.mimeType)
}

/** Hands an audio file to another app through the chooser; the file must lie under a FileProvider root. */
fun shareAudioFile(context: Context, file: File, mimeType: String? = null) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType ?: "audio/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(shareIntent, context.getString(R.string.share_track)),
    )
}

/**
 * Makes the track's own MediaStore entry the default ringtone; a file MediaStore has not indexed has
 * none. The lookup and the write go to MediaStore and the settings provider, off the main thread.
 */
suspend fun setTrackAsRingtone(context: Context, track: Track) {
    if (!Settings.System.canWrite(context)) {
        ToastManager.show(context.getString(R.string.ringtone_permission_needed), ToastType.WARNING)
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = "package:${context.packageName}".toUri()
            },
        )
        return
    }
    val uri = withContext(Dispatchers.IO) { context.audioContentUriOf(track.filePath) }
    if (uri == null) {
        ToastManager.show(context.getString(R.string.ringtone_not_indexed), ToastType.ERROR)
        return
    }
    try {
        withContext(Dispatchers.IO) {
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
        }
        ToastManager.show(context.getString(R.string.ringtone_set_success), ToastType.SUCCESS)
    } catch (e: SecurityException) {
        KitsuLog.w(TAG, "Setting the ringtone was refused", e)
        ToastManager.show(context.getString(R.string.ringtone_set_error), ToastType.ERROR)
    }
}

private const val TAG = "TrackActions"
