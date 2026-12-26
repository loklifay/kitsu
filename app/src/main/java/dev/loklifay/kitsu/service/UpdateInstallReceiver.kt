package dev.loklifay.kitsu.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.domain.service.update.AppUpdates
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject

@AndroidEntryPoint
class UpdateInstallReceiver : BroadcastReceiver() {

    @Inject
    lateinit var appUpdates: AppUpdates

    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (question != null) context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }

            PackageInstaller.STATUS_SUCCESS -> KitsuLog.i(TAG, "Update installed")

            // Declined by the user, or abandoned by a newer attempt.
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit

            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                KitsuLog.w(TAG, "The system refused the update: status $status, $message")
                appUpdates.onInstallRefused()
            }
        }
    }

    private companion object {
        const val TAG = "UpdateInstallReceiver"
    }
}
