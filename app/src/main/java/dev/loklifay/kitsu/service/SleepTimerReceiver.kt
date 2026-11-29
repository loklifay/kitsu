package dev.loklifay.kitsu.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.domain.service.SleepTimerService
import javax.inject.Inject

@AndroidEntryPoint
class SleepTimerReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sleepTimerService: SleepTimerService

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        sleepTimerService.handleBroadcastAction(action)
    }
}
