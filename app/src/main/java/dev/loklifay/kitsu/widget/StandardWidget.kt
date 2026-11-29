package dev.loklifay.kitsu.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.loklifay.kitsu.R

class StandardWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override val stateDefinition = WidgetStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val state = prefsToState(prefs)
            val artworkBitmap = remember(state.artworkFileUri) { loadWidgetArtwork(context) }
            ProvideWidgetPalette(state) { StandardWidgetContent(context, state, artworkBitmap) }
        }
    }

    @Composable
    private fun StandardWidgetContent(context: Context, state: WidgetPlaybackState, artworkBitmap: Bitmap?) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .widgetCorners()
                .background(WidgetColors.background(state.backgroundTransparency))
                .appWidgetBackground()
                .clickable(WidgetActions.openPlayerAction(context)),
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetCover(artworkBitmap, size = 52.dp, corner = 10.dp, noteSize = 28.dp)

                Spacer(modifier = GlanceModifier.width(12.dp))

                Column(
                    modifier = GlanceModifier.defaultWeight(),
                ) {
                    Text(
                        text = state.trackTitle.ifEmpty { context.getString(R.string.widget_no_track) },
                        style = TextStyle(
                            color = WidgetColors.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = state.trackArtist.ifEmpty { context.getString(R.string.widget_tap_to_open) },
                        style = TextStyle(
                            color = WidgetColors.onBackgroundSecondary,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetButton(
                        icon = R.drawable.ic_widget_previous,
                        description = context.getString(R.string.player_previous),
                        action = WidgetActions.previousAction(context),
                        size = 36.dp,
                        iconSize = 20.dp,
                    )

                    Spacer(modifier = GlanceModifier.width(4.dp))

                    PlayPauseButton(context, state.isPlaying, size = 40.dp, iconSize = 20.dp)

                    Spacer(modifier = GlanceModifier.width(4.dp))

                    WidgetButton(
                        icon = R.drawable.ic_widget_next,
                        description = context.getString(R.string.player_next),
                        action = WidgetActions.nextAction(context),
                        size = 36.dp,
                        iconSize = 20.dp,
                    )
                }
            }
        }
    }
}
