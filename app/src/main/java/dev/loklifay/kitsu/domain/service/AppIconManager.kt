package dev.loklifay.kitsu.domain.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Switches the launcher icon by enabling one activity-alias and disabling the other. */
@Singleton
class AppIconManager @Inject constructor(@param:ApplicationContext private val context: Context) {

    enum class AppIcon(val aliasName: String) {
        LIGHT(".MainActivityLightAlias"),
        DARK(".MainActivityDarkAlias"),
        ;

        companion object {
            /** The stored key is the lower-cased name; anything else is the default icon. */
            fun fromKey(key: String): AppIcon = entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: LIGHT
        }
    }

    private val packageName = context.packageName

    fun getCurrentIcon(): AppIcon = AppIcon.entries.firstOrNull { icon ->
        val component = ComponentName(packageName, "$packageName${icon.aliasName}")
        val state = context.packageManager.getComponentEnabledSetting(component)
        state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == AppIcon.LIGHT)
    } ?: AppIcon.LIGHT

    fun setIcon(icon: AppIcon) {
        val current = getCurrentIcon()
        if (current == icon) return

        AppIcon.entries.forEach { entry ->
            val component = ComponentName(packageName, "$packageName${entry.aliasName}")
            val newState = if (entry == icon) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
