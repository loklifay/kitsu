package dev.loklifay.kitsu.domain.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn

@Singleton
class BatteryService @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val batteryManager =
        context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * One receiver for the whole process: ACTION_BATTERY_CHANGED is the busiest system broadcast.
     */
    private val batteryState: Flow<BatteryState> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(parseIntent(intent))
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        context.registerReceiver(receiver, filter)
        trySend(getCurrentState())
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged().shareIn(
        scope,
        SharingStarted.WhileSubscribed(SHARE_STOP_TIMEOUT_MS),
        replay = 1,
    )

    fun observeBattery(): Flow<BatteryState> = batteryState

    private fun getCurrentState(): BatteryState {
        val level = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val isCharging = batteryManager.isCharging
        return BatteryState(
            level = level,
            isCharging = isCharging,
        )
    }

    private fun parseIntent(intent: Intent?): BatteryState {
        if (intent == null) return getCurrentState()
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryState(
            level = if (scale > 0) (level * 100) / scale else level,
            isCharging = isCharging,
        )
    }

    private companion object {
        /** Keeps the receiver registered across a configuration change. */
        const val SHARE_STOP_TIMEOUT_MS = 5_000L
    }
}

data class BatteryState(val level: Int, val isCharging: Boolean)
