package dev.loklifay.kitsu.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.loklifay.kitsu.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Prepares the stored track's cover and look for instances the launcher adds or restores. Glance's own
 * `onUpdate` takes the broadcast's one `goAsync`, so the preparation runs in the application scope.
 */
abstract class KitsuWidgetReceiver : GlanceAppWidgetReceiver() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val entryPoint = context.widgetEntryPoint()
        entryPoint.scope().launch { entryPoint.widgetPublisher().prepareForNewWidgets() }
    }

    protected fun Context.widgetEntryPoint(): WidgetReceiverEntryPoint =
        EntryPointAccessors.fromApplication(this, WidgetReceiverEntryPoint::class.java)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetReceiverEntryPoint {
    fun widgetPublisher(): WidgetPublisher

    @ApplicationScope
    fun scope(): CoroutineScope
}

class MiniWidgetReceiver : KitsuWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MiniWidget()
}

class StandardWidgetReceiver : KitsuWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StandardWidget()
}

class LargeWidgetReceiver : KitsuWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LargeWidget()
}

/** The ENABLED and DISABLED broadcasts mark the first instance placed and the last removed. */
class FullWidgetReceiver : KitsuWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FullWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().widgetPublisher().setLyricsWidgetPlaced(true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().widgetPublisher().setLyricsWidgetPlaced(false)
    }
}
