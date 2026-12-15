package dev.loklifay.kitsu.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Emits the local day, then each new one: at midnight or when the clock or the time zone changes. */
fun interface CalendarDays {
    fun observe(): Flow<ZonedDateTime>
}

/** Uses system broadcasts, as a coroutine's `delay` stands still in deep sleep. */
@Singleton
class SystemCalendarDays @Inject constructor(@param:ApplicationContext private val context: Context) : CalendarDays {

    override fun observe(): Flow<ZonedDateTime> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(ZonedDateTime.now())
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(ZonedDateTime.now())
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged { old, new -> old.toLocalDate() == new.toLocalDate() && old.zone == new.zone }
}
