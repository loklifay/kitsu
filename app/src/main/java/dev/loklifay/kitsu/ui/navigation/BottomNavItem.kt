package dev.loklifay.kitsu.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import dev.loklifay.kitsu.ui.components.common.lucide

/** A tab: [route] is its graph, [rootRoute] the screen the graph starts on, where a second tap leads back to. */
data class BottomNavItem<T : Any>(
    val id: String,
    @param:StringRes val labelResId: Int,
    val route: T,
    val rootRoute: Any,
    @param:DrawableRes val iconRes: Int,
) {
    /** One outline in both states; a filled gear turns into a blot. */
    val icon: ImageVector
        @Composable get() = lucide(iconRes)
}
