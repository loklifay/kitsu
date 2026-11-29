package dev.loklifay.kitsu.widget

import android.content.Context
import android.content.Intent
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.util.Constants

object WidgetActions {

    fun playPauseAction(context: Context) = command(context, Constants.WIDGET_ACTION_PLAY_PAUSE)

    fun nextAction(context: Context) = command(context, Constants.WIDGET_ACTION_NEXT)

    fun previousAction(context: Context) = command(context, Constants.WIDGET_ACTION_PREVIOUS)

    fun toggleShuffleAction(context: Context) = command(context, Constants.WIDGET_ACTION_TOGGLE_SHUFFLE)

    fun cycleRepeatAction(context: Context) = command(context, Constants.WIDGET_ACTION_CYCLE_REPEAT)

    fun toggleFavoriteAction(context: Context) = command(context, Constants.WIDGET_ACTION_TOGGLE_FAVORITE)

    /** Straight to the activity: a receiver starting it is a trampoline Android 12+ may refuse. */
    fun openPlayerAction(context: Context) = open(context, Constants.WIDGET_ACTION_OPEN_PLAYER)

    fun openQueueAction(context: Context) = open(context, Constants.WIDGET_ACTION_OPEN_QUEUE)

    private fun command(context: Context, action: String): Action =
        actionSendBroadcast(Intent(context, WidgetActionReceiver::class.java).setAction(action))

    private fun open(context: Context, action: String): Action =
        actionStartActivity(Intent(context, MainActivity::class.java).setAction(action))
}
