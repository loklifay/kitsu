package dev.loklifay.kitsu.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.ApiWriteKind
import dev.loklifay.kitsu.domain.service.ApiWriteProgress
import dev.loklifay.kitsu.domain.service.ServerState
import dev.loklifay.kitsu.domain.service.WifiApiActivity
import dev.loklifay.kitsu.domain.service.WifiTransferService
import dev.loklifay.kitsu.util.AppLanguage
import dev.loklifay.kitsu.util.FileFacts
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while the [WifiTransferService] server runs, with a notification showing
 * transfer statistics and a Stop action, so the library is never served with no visible indicator. While an API
 * client writes lyrics or tags in a batch, it also shows who and how far.
 */
@AndroidEntryPoint
class WifiTransferForegroundService : Service() {

    @Inject lateinit var wifiTransferService: WifiTransferService

    @Inject lateinit var apiActivity: WifiApiActivity

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observeJob: Job? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                wifiTransferService.stopServer()
                stopSelfAndCleanup()
            }
            return START_NOT_STICKY
        }

        createChannel()
        startForegroundCompat(buildNotification(wifiTransferService.serverState.value, apiActivity.writes.value))

        if (observeJob == null) {
            observeJob = scope.launch {
                // A batch moves on with every item; Android drops notification updates that come too fast.
                val updates = combine(wifiTransferService.serverState, apiActivity.writes, ::Pair).conflate()
                updates.collect { (state, writes) ->
                    if (!state.isRunning) {
                        stopSelfAndCleanup()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            ?.notify(NOTIFICATION_ID, buildNotification(state, writes))
                        delay(UPDATE_INTERVAL_MS)
                    }
                }
            }
        }
        return START_STICKY
    }

    /**
     * Android 15 gives `dataSync` services six hours a day and kills the process if one does not stop
     * itself; dropping foreground status must happen within the few seconds allowed.
     */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int, fgsType: Int) {
        KitsuLog.w(
            TAG,
            "Wi-Fi transfer stopped: the daily foreground service allowance ran out",
            category = ErrorCategory.NETWORK,
        )
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        scope.launch {
            wifiTransferService.stopServer()
            stopSelfAndCleanup()
        }
    }

    private fun stopSelfAndCleanup() {
        observeJob?.cancel()
        observeJob = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun buildNotification(state: ServerState, writes: List<ApiWriteProgress>): android.app.Notification {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, WifiTransferForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val url = state.primaryUrl ?: "—"
        val lock = if (state.pinProtected) " 🔒" else ""
        val statsLine = getString(
            R.string.wifi_notif_stats,
            state.downloads,
            state.uploads,
            FileFacts.of(resources).fileSize(state.bytesServed),
        )

        val writeLines = writes.map { write ->
            val text = when (write.kind) {
                ApiWriteKind.LYRICS -> R.string.wifi_notif_api_lyrics
                ApiWriteKind.TAGS -> R.string.wifi_notif_api_tags
            }
            getString(text, write.tokenName, write.done, write.total)
        }
        val progress = writes.firstOrNull()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(getString(R.string.wifi_notif_title) + lock)
            .setContentText(writeLines.firstOrNull() ?: url)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText((listOf(url, statsLine) + writeLines).joinToString("\n")),
            )
            .setProgress(progress?.total ?: 0, progress?.done ?: 0, false)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.wifi_notif_stop), stopIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wifi_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.wifi_notif_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_STOP = "dev.loklifay.kitsu.wifi.STOP"
        private const val TAG = "WifiTransferService"
        private const val CHANNEL_ID = "wifi_transfer_channel"
        private const val NOTIFICATION_ID = 4201
        private const val UPDATE_INTERVAL_MS = 500L
    }
}
