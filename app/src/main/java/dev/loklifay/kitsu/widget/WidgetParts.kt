package dev.loklifay.kitsu.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import dev.loklifay.kitsu.R

@Composable
internal fun WidgetCover(artwork: Bitmap?, size: Dp, corner: Dp, noteSize: Dp, onClick: Action? = null) {
    val shape = GlanceModifier.size(size).cornerRadius(corner)
    if (artwork != null) {
        Image(
            provider = ImageProvider(artwork),
            contentDescription = null,
            modifier = shape.clickableIfSet(onClick),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = shape.background(WidgetColors.buttonBackground).clickableIfSet(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_music_note),
                contentDescription = null,
                colorFilter = ColorFilter.tint(WidgetColors.icon),
                modifier = GlanceModifier.size(noteSize),
            )
        }
    }
}

/** A round button; only the play button has a [background]. Glyphs take the palette's tint unless given one. */
@Composable
internal fun WidgetButton(
    @DrawableRes icon: Int,
    description: String,
    action: Action,
    size: Dp,
    iconSize: Dp,
    background: ColorProvider? = null,
    tint: ColorProvider? = null,
) {
    val shape = GlanceModifier.size(size).cornerRadius(size / 2)
    Box(
        modifier = (background?.let { shape.background(it) } ?: shape).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(tint ?: WidgetColors.icon),
            modifier = GlanceModifier.size(iconSize),
        )
    }
}

@Composable
internal fun PlayPauseButton(context: Context, isPlaying: Boolean, size: Dp, iconSize: Dp) = WidgetButton(
    icon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
    description = context.getString(if (isPlaying) R.string.player_pause else R.string.player_play),
    action = WidgetActions.playPauseAction(context),
    size = size,
    iconSize = iconSize,
    background = WidgetColors.accent,
    tint = WidgetColors.onAccent,
)

/** The widget's own corners: the launcher's radius from Android 12, a fixed one before it. */
internal fun GlanceModifier.widgetCorners(): GlanceModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    cornerRadius(android.R.dimen.system_app_widget_background_radius)
} else {
    cornerRadius(FALLBACK_CORNER)
}

private val FALLBACK_CORNER = 16.dp

@Composable
internal fun ShuffleButton(context: Context, enabled: Boolean, size: Dp, iconSize: Dp) = WidgetButton(
    icon = R.drawable.ic_widget_shuffle,
    description = context.getString(if (enabled) R.string.widget_shuffle_on else R.string.widget_shuffle_off),
    action = WidgetActions.toggleShuffleAction(context),
    size = size,
    iconSize = iconSize,
    tint = WidgetColors.modeIcon(enabled),
)

/** Named by its state: the glyph alone cannot say "off" and the ring alone cannot say "one". */
@Composable
internal fun RepeatButton(context: Context, state: WidgetPlaybackState, size: Dp, iconSize: Dp) = WidgetButton(
    icon = if (state.repeatIsOne) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat,
    description = context.getString(
        when {
            state.repeatIsOff -> R.string.widget_repeat_off
            state.repeatIsOne -> R.string.widget_repeat_one
            else -> R.string.widget_repeat_all
        },
    ),
    action = WidgetActions.cycleRepeatAction(context),
    size = size,
    iconSize = iconSize,
    tint = WidgetColors.modeIcon(!state.repeatIsOff),
)

private fun GlanceModifier.clickableIfSet(action: Action?): GlanceModifier = action?.let { clickable(it) } ?: this
