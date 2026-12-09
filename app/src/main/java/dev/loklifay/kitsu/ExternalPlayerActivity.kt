package dev.loklifay.kitsu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.data.datastore.AccessibilityPreferences
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.domain.service.DynamicColorService
import dev.loklifay.kitsu.service.PlaybackEvent
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.PreferredKitsuTheme
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.KitsuToastHost
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.miniplayer.MiniPlayer
import dev.loklifay.kitsu.ui.followSecureMode
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.util.AppLanguage
import dev.loklifay.kitsu.util.Constants
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Open with Kitsu": plays the file under a floating mini-player drawn in the app's own theme; a tap
 * or swipe up opens [MainActivity], a swipe down stops playback, a long press offers the rest.
 */
@AndroidEntryPoint
class ExternalPlayerActivity : ComponentActivity() {

    @Inject
    lateinit var playbackManager: PlaybackManager

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var dynamicColorService: DynamicColorService

    private var playable = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        followSecureMode(userPreferencesRepository)

        // Recreated, it leaves the queue to the service: replaying would restart the first file and unpause it.
        playable = if (savedInstanceState == null) {
            playExternalIntent(intent)
        } else {
            savedInstanceState.getBoolean(KEY_PLAYABLE).also { if (it) playbackManager.connect() }
        }

        setContent {
            val theme by userPreferencesRepository.themePreferences
                .collectAsStateWithLifecycle(initialValue = ThemePreferences())
            val appearance by userPreferencesRepository.appearancePreferences
                .collectAsStateWithLifecycle(initialValue = AppearancePreferences())
            val accessibility by userPreferencesRepository.accessibilityPreferences
                .collectAsStateWithLifecycle(initialValue = AccessibilityPreferences())

            PreferredKitsuTheme(theme, appearance, accessibility) {
                // Transparent full-screen surface: the previous app shows through, only the
                // mini-player and the toasts are drawn.
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    if (playable) ExternalMiniPlayer(appearance, artworkFromTheme = theme.dynamicColorFromArtwork)
                    KitsuToastHost()
                }
            }
        }

        // Closing at once would take the toast saying why along with the window.
        if (!playable) {
            ToastManager.show(getString(R.string.external_nothing_playable), ToastType.ERROR)
            lifecycleScope.launch {
                delay(CLOSE_AFTER_ERROR_MS)
                finish()
            }
        }
    }

    @Composable
    private fun ExternalMiniPlayer(appearance: AppearancePreferences, artworkFromTheme: Boolean) {
        val playbackState by playbackManager.uiState.collectAsStateWithLifecycle()
        // Read only inside the mini-player's leaves: it ticks four times a second.
        val positionState = playbackManager.positionMs.collectAsStateWithLifecycle()
        val artworkUri = playbackState.currentTrack?.artworkUri?.takeIf { artworkFromTheme }
        val artworkColors by produceState(ArtworkColors.DEFAULT, artworkUri) {
            value = dynamicColorService.extractColors(artworkUri)
        }
        var showActions by remember { mutableStateOf(false) }
        val motion = currentMotion()

        LaunchedEffect(Unit) {
            playbackManager.events.collect { event -> showPlaybackProblem(event) }
        }

        AnimatedVisibility(
            visible = playbackState.currentTrack != null,
            enter = motion.enter(slideInVertically(initialOffsetY = { it }) + fadeIn()),
            exit = motion.exit(slideOutVertically(targetOffsetY = { it }) + fadeOut()),
        ) {
            Column(
                modifier = Modifier.navigationBarsPadding(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (playbackState.queueSize > 1) QueueCounter(playbackState)
                MiniPlayer(
                    playbackState = playbackState,
                    positionMs = { positionState.value },
                    artworkColors = artworkColors,
                    onExpandClick = ::openFullApp,
                    onPlayPause = { playbackManager.playPause() },
                    onNext = { playbackManager.seekToNext() },
                    onPrevious = { playbackManager.seekToPrevious() },
                    style = appearance.miniPlayerStyle,
                    visualizerSensitivity = appearance.visualizerSensitivity,
                    onDismiss = ::stopAndClose,
                    onLongPress = { showActions = true },
                    onSeek = { fraction ->
                        val duration = playbackState.durationMs
                        if (duration > 0) playbackManager.seekTo((fraction * duration).toLong())
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (showActions) {
            ExternalActions(
                playbackState = playbackState,
                onOpenApp = ::openFullApp,
                onOpenQueue = { openFullApp(Constants.WIDGET_ACTION_OPEN_QUEUE) },
                onStop = ::stopAndClose,
                onDismiss = { showActions = false },
            )
        }
    }

    /** "2 / 5" over the player's end, once "open with" handed over more than one file. */
    @Composable
    private fun QueueCounter(playbackState: PlaybackState) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.counter_of, playbackState.currentIndex + 1, playbackState.queueSize),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }

    @Composable
    private fun ExternalActions(
        playbackState: PlaybackState,
        onOpenApp: () -> Unit,
        onOpenQueue: () -> Unit,
        onStop: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        val track = playbackState.currentTrack ?: return
        val pick = { action: () -> Unit ->
            onDismiss()
            action()
        }
        ActionSheet(
            onDismiss = onDismiss,
            header = {
                ActionSheetHeader(title = track.title, subtitle = track.artist.ifBlank { null }) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
            },
        ) {
            ActionGroup {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_app_window),
                    label = stringResource(R.string.external_open_app),
                    onClick = { pick(onOpenApp) },
                )
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_list_music),
                    label = stringResource(R.string.external_open_queue),
                    onClick = { pick(onOpenQueue) },
                )
            }
            ActionGroup {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_circle_stop),
                    label = stringResource(R.string.external_stop),
                    destructive = true,
                    onClick = { pick(onStop) },
                )
            }
        }
    }

    private fun showPlaybackProblem(event: PlaybackEvent) {
        val message = when (event) {
            is PlaybackEvent.TrackUnavailable -> getString(R.string.playback_error_track_unavailable, event.track.title)
            is PlaybackEvent.PlayerError -> getString(R.string.playback_error_generic)
            PlaybackEvent.PlayerUnavailable -> getString(R.string.playback_error_player_not_ready)
            PlaybackEvent.ServiceUnavailable -> getString(R.string.playback_error_service_unavailable)
            is PlaybackEvent.CastFormatUnsupported -> return
        }
        ToastManager.show(message, ToastType.ERROR)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PLAYABLE, playable)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!playExternalIntent(intent)) {
            ToastManager.show(getString(R.string.external_nothing_playable), ToastType.ERROR)
        }
    }

    private fun stopAndClose() {
        playbackManager.stopAndClear()
        finish()
    }

    /** Opens the full app (keeping playback going), optionally with a widget-style [action], and closes. */
    private fun openFullApp(action: String? = null) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                action?.let(::setAction)
            },
        )
        finish()
    }

    /** Resolves audio URIs from the intent and starts playback. Returns false if nothing playable. */
    private fun playExternalIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val rawUris: List<Uri> = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { listOf(it) }.orEmpty()

            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.let { listOf(it) }
                .orEmpty()

            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java,
            ).orEmpty()

            else -> emptyList()
        }
        // Local sources only: never fetch a remote URL handed to us by another app (SSRF/tracking).
        val uris = rawUris.filter { it.scheme?.lowercase() !in REMOTE_SCHEMES }
        if (uris.isEmpty()) return false

        playbackManager.connect()
        playbackManager.queue.playUris(uris)
        return true
    }

    companion object {
        private val REMOTE_SCHEMES = setOf("http", "https")
        private const val CLOSE_AFTER_ERROR_MS = 2_500L
        private const val KEY_PLAYABLE = "playable"
    }
}
