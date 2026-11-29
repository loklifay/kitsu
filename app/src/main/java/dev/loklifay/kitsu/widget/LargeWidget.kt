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
import androidx.glance.appwidget.LinearProgressIndicator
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.util.formatDuration

/** The slack is split between two weighted spacers; a single one would read as a hole. */
class LargeWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override val stateDefinition = WidgetStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val state = prefsToState(prefs).withLiveProgress()
            val artworkBitmap = remember(state.artworkFileUri) { loadWidgetArtwork(context) }
            ProvideWidgetPalette(state) { LargeWidgetContent(context, state, artworkBitmap) }
        }
    }

    @Composable
    private fun LargeWidgetContent(context: Context, state: WidgetPlaybackState, artworkBitmap: Bitmap?) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .widgetCorners()
                .background(WidgetColors.background(state.backgroundTransparency))
                .appWidgetBackground()
                .clickable(WidgetActions.openPlayerAction(context)),
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(14.dp),
            ) {
                Header(context, state, artworkBitmap)

                Spacer(modifier = GlanceModifier.defaultWeight())

                ProgressBlock(state)

                Spacer(modifier = GlanceModifier.defaultWeight())

                Controls(context, state)
            }
        }
    }

    @Composable
    private fun Header(context: Context, state: WidgetPlaybackState, artworkBitmap: Bitmap?) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetCover(artworkBitmap, size = ART_SIZE, corner = 14.dp, noteSize = 36.dp)

            Spacer(modifier = GlanceModifier.width(14.dp))

            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.trackTitle.ifEmpty { context.getString(R.string.widget_no_track) },
                    style = TextStyle(
                        color = WidgetColors.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = state.trackArtist.ifEmpty { context.getString(R.string.widget_tap_to_open) },
                    style = TextStyle(
                        color = WidgetColors.onBackgroundSecondary,
                        fontSize = 13.sp,
                    ),
                    maxLines = 1,
                )
                if (state.trackAlbum.isNotEmpty()) {
                    Text(
                        text = state.trackAlbum,
                        style = TextStyle(
                            color = WidgetColors.onBackgroundSecondary,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    /** Times sit under the bar; beside it their changing width would shift the bar every second. */
    @Composable
    private fun ProgressBlock(state: WidgetPlaybackState) {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = state.progress,
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = WidgetColors.progressIndicator,
                backgroundColor = WidgetColors.progressTrack,
            )

            Spacer(modifier = GlanceModifier.height(5.dp))

            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Text(text = state.positionMs.formatDuration(), style = timeStyle)
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(text = state.durationMs.formatDuration(), style = timeStyle)
            }
        }
    }

    @Composable
    private fun Controls(context: Context, state: WidgetPlaybackState) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShuffleButton(context, state.shuffleEnabled, size = 36.dp, iconSize = 20.dp)

            Spacer(modifier = GlanceModifier.width(12.dp))

            WidgetButton(
                icon = R.drawable.ic_widget_previous,
                description = context.getString(R.string.player_previous),
                action = WidgetActions.previousAction(context),
                size = 40.dp,
                iconSize = 24.dp,
            )

            Spacer(modifier = GlanceModifier.width(8.dp))

            PlayPauseButton(context, state.isPlaying, size = 52.dp, iconSize = 26.dp)

            Spacer(modifier = GlanceModifier.width(8.dp))

            WidgetButton(
                icon = R.drawable.ic_widget_next,
                description = context.getString(R.string.player_next),
                action = WidgetActions.nextAction(context),
                size = 40.dp,
                iconSize = 24.dp,
            )

            Spacer(modifier = GlanceModifier.width(12.dp))

            RepeatButton(context, state, size = 36.dp, iconSize = 20.dp)
        }
    }
}

private val ART_SIZE = 80.dp

private val timeStyle: TextStyle
    @Composable get() = TextStyle(color = WidgetColors.onBackgroundSecondary, fontSize = 11.sp)
