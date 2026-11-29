package dev.loklifay.kitsu.data.scanner

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CancellationException

/** The low-importance channel a library-maintenance worker announces itself on. */
internal fun Context.createWorkerProgressChannel(channelId: String, @StringRes nameRes: Int) {
    val channel = NotificationChannel(channelId, getString(nameRes), NotificationManager.IMPORTANCE_LOW)
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

/** The "x of y" foreground notification those workers keep up while they run. */
internal fun Context.workerProgressForegroundInfo(
    channelId: String,
    notificationId: Int,
    @StringRes titleRes: Int,
    @StringRes progressRes: Int,
    done: Int,
    total: Int,
): ForegroundInfo {
    // No "x of y" until the worker has counted its work.
    val counted = total > 0
    val notification = NotificationCompat.Builder(this, channelId)
        .setContentTitle(getString(titleRes))
        .setContentText(if (counted) getString(progressRes, done, total) else null)
        .setSmallIcon(R.drawable.ic_widget_music_note)
        .setOngoing(true)
        .setProgress(total, done, !counted)
        .setSilent(true)
        .build()
    return ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
}

/**
 * A refused foreground start (Android 12+ from the background, the dataSync quota) leaves the work running
 * without its notification. Only the first refusal of a run is warned about; [quiet] updates are logged at debug.
 */
// The refusals are platform subclasses of IllegalStateException that differ by API level.
@Suppress("TooGenericExceptionCaught")
internal suspend fun CoroutineWorker.trySetForeground(info: ForegroundInfo, tag: String, quiet: Boolean = false) {
    try {
        setForeground(info)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (quiet) {
            KitsuLog.d(tag, "Foreground update refused: ${e.message}")
        } else {
            KitsuLog.w(tag, "Foreground start refused; running without the notification", e, ErrorCategory.SCANNER)
        }
    }
}
