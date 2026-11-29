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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.util.formatDuration

/** Column gaps are padding and sections are grouped: a Glance container silently drops children past its tenth. */
class FullWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override val stateDefinition = WidgetStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val state = prefsToState(prefs).withLiveProgress()
            val artworkBitmap = remember(state.artworkFileUri) { loadWidgetArtwork(context) }
            ProvideWidgetPalette(state) { FullWidgetContent(context, state, artworkBitmap) }
        }
    }

    @Composable
    private fun FullWidgetContent(context: Context, state: WidgetPlaybackState, artworkBitmap: Bitmap?) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .widgetCorners()
                .background(WidgetColors.background(state.backgroundTransparency))
                .appWidgetBackground(),
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Artwork(context, artworkBitmap)

                Metadata(context, state)

                Spacer(modifier = GlanceModifier.defaultWeight())

                if (state.hasLyrics) {
                    LyricLines(state)
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }

                ProgressBlock(state)

                Controls(context, state)

                SecondaryControls(context, state)
            }
        }
    }

    @Composable
    private fun Artwork(context: Context, artworkBitmap: Bitmap?) {
        WidgetCover(
            artwork = artworkBitmap,
            size = ART_SIZE,
            corner = 18.dp,
            noteSize = 60.dp,
            onClick = WidgetActions.openPlayerAction(context),
        )
    }

    @Composable
    private fun Metadata(context: Context, state: WidgetPlaybackState) {
        Column(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.trackTitle.ifEmpty { context.getString(R.string.widget_no_track) },
                style = TextStyle(
                    color = WidgetColors.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            Text(
                text = state.trackArtist.ifEmpty { context.getString(R.string.widget_tap_to_open) },
                style = TextStyle(
                    color = WidgetColors.onBackgroundSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            if (state.trackAlbum.isNotEmpty()) {
                Text(
                    text = state.trackAlbum,
                    style = TextStyle(
                        color = WidgetColors.onBackgroundSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }
        }
    }

    /**
     * The line being sung and the one after it, capped at one line each so the block keeps its height.
     */
    @Composable
    private fun LyricLines(state: WidgetPlaybackState) {
        Column(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.lyricLine,
                style = TextStyle(
                    color = WidgetColors.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            Text(
                text = state.lyricNextLine,
                style = TextStyle(
                    color = WidgetColors.onBackgroundSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
            )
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

            Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp, bottom = 14.dp)) {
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
            ShuffleButton(context, state.shuffleEnabled, size = 38.dp, iconSize = 21.dp)

            Spacer(modifier = GlanceModifier.width(14.dp))

            WidgetButton(
                icon = R.drawable.ic_widget_previous,
                description = context.getString(R.string.player_previous),
                action = WidgetActions.previousAction(context),
                size = 42.dp,
                iconSize = 25.dp,
            )

            Spacer(modifier = GlanceModifier.width(10.dp))

            PlayPauseButton(context, state.isPlaying, size = 56.dp, iconSize = 28.dp)

            Spacer(modifier = GlanceModifier.width(10.dp))

            WidgetButton(
                icon = R.drawable.ic_widget_next,
                description = context.getString(R.string.player_next),
                action = WidgetActions.nextAction(context),
                size = 42.dp,
                iconSize = 25.dp,
            )

            Spacer(modifier = GlanceModifier.width(14.dp))

            RepeatButton(context, state, size = 38.dp, iconSize = 21.dp)
        }
    }

    @Composable
    private fun SecondaryControls(context: Context, state: WidgetPlaybackState) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetButton(
                icon = if (state.isFavorite) R.drawable.ic_widget_favorite else R.drawable.ic_widget_favorite_border,
                description = context.getString(R.string.player_favorite),
                action = WidgetActions.toggleFavoriteAction(context),
                size = 38.dp,
                iconSize = 21.dp,
            )

            Spacer(modifier = GlanceModifier.width(28.dp))

            WidgetButton(
                icon = R.drawable.ic_widget_queue,
                description = context.getString(R.string.player_queue),
                action = WidgetActions.openQueueAction(context),
                size = 38.dp,
                iconSize = 21.dp,
            )
        }
    }
}

private val ART_SIZE = 150.dp

private val timeStyle: TextStyle
    @Composable get() = TextStyle(color = WidgetColors.onBackgroundSecondary, fontSize = 11.sp)
