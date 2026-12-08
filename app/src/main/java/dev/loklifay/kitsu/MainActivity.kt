package dev.loklifay.kitsu

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.data.datastore.AccessibilityPreferences
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.PrivacyPreferences
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.PlaylistShortcutService
import dev.loklifay.kitsu.service.HeadsetKeyMonitor
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.DarkBackdrops
import dev.loklifay.kitsu.ui.KitsuApp
import dev.loklifay.kitsu.ui.LocalDarkBackdrops
import dev.loklifay.kitsu.ui.LocalThemeReveal
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.MediaStoreConsent
import dev.loklifay.kitsu.ui.MediaStoreConsentHost
import dev.loklifay.kitsu.ui.PreferredKitsuTheme
import dev.loklifay.kitsu.ui.SystemBarsAppearance
import dev.loklifay.kitsu.ui.ThemeReveal
import dev.loklifay.kitsu.ui.ThemeRevealOverlay
import dev.loklifay.kitsu.ui.TrackDeleterHost
import dev.loklifay.kitsu.ui.components.common.InterruptedWriteConsent
import dev.loklifay.kitsu.ui.components.miniplayer.PipPlayerContent
import dev.loklifay.kitsu.ui.followSecureMode
import dev.loklifay.kitsu.ui.isWideWindow
import dev.loklifay.kitsu.ui.mode
import dev.loklifay.kitsu.ui.navigation.PlayerRequest
import dev.loklifay.kitsu.ui.navigation.PlayerRequests
import dev.loklifay.kitsu.ui.navigation.PlaylistTarget
import dev.loklifay.kitsu.ui.navigation.ShortcutNavigation
import dev.loklifay.kitsu.ui.screens.loudness.LoudnessTagWritingHost
import dev.loklifay.kitsu.ui.screens.onboarding.OnboardingHost
import dev.loklifay.kitsu.ui.screens.settings.animationsLevelAfterReduceMotion
import dev.loklifay.kitsu.ui.screens.trim.TrackTrimmerHost
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.theme.isDark
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.MediaAccess
import dev.loklifay.kitsu.widget.WidgetActionReceiver
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Compose state so the PiP parameters refresh when the player opens or closes; per instance,
    // since a static would outlive this activity's composition.
    private var isPlayerExpanded by mutableStateOf(false)
    private var isPipEnabled by mutableStateOf(false)

    companion object {
        private const val LOCALE_PREFS = "kitsu_locale"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val LANG_SYSTEM = "system"

        private const val TAG = "MainActivity"

        private const val SEEK_STEP_MS = 10_000L

        private const val PIP_ASPECT_WIDTH = 16
        private const val PIP_ASPECT_HEIGHT = 9
        private const val PIP_REQUEST_PREVIOUS = 3001
        private const val PIP_REQUEST_PLAY_PAUSE = 3002
        private const val PIP_REQUEST_NEXT = 3003
    }

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var playbackManager: PlaybackManager

    @Inject
    lateinit var headsetKeyMonitor: HeadsetKeyMonitor

    @Inject
    lateinit var inputEventLog: InputEventLog

    @Inject
    lateinit var mediaStoreConsent: MediaStoreConsent

    @Inject
    lateinit var mediaAccess: MediaAccess

    private var currentLanguage: String = "system"
    private var systemLocale: Locale = Locale.getDefault()
    private var inPipMode by mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        systemLocale = newBase.resources.configuration.locales[0]
        val cachedLang = newBase.getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANGUAGE, LANG_SYSTEM) ?: LANG_SYSTEM
        currentLanguage = cachedLang
        val locale = if (cachedLang == LANG_SYSTEM) systemLocale else Locale.forLanguageTag(cachedLang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        followSecureMode(userPreferencesRepository)
        enableEdgeToEdge()
        (application as KitsuApplication).onAppOpened()

        handlePlaylistShortcut(intent)
        handleWidgetRequest(intent)

        setContent { KitsuContent() }
    }

    @Composable
    private fun KitsuContent() {
        val themePrefs by userPreferencesRepository.themePreferences
            .collectAsStateWithLifecycle(initialValue = ThemePreferences())
        val privacyPrefs by userPreferencesRepository.privacyPreferences
            .collectAsStateWithLifecycle(initialValue = PrivacyPreferences())
        val appearancePrefs by userPreferencesRepository.appearancePreferences
            .collectAsStateWithLifecycle(initialValue = AppearancePreferences())
        val accessibilityPrefs by userPreferencesRepository.accessibilityPreferences
            .collectAsStateWithLifecycle(initialValue = AccessibilityPreferences())
        // Null until DataStore answers: a placeholder "system" taken for a choice recreated the activity in a loop.
        val langPrefs by userPreferencesRepository.languagePreferences
            .collectAsStateWithLifecycle(initialValue = null)
        val behaviorPrefs by userPreferencesRepository.behaviorPreferences
            .collectAsStateWithLifecycle(initialValue = BehaviorPreferences())

        LaunchedEffect(behaviorPrefs.pipModeEnabled) {
            isPipEnabled = behaviorPrefs.pipModeEnabled
        }

        // The position-stable state: the raw one ticks four times a second, and this composable is
        // the root of the whole tree.
        val playbackState by playbackManager.uiState.collectAsStateWithLifecycle()

        // Keep the PiP parameters current: auto-enter has to be armed *before* the user leaves
        // the app (onUserLeaveHint is not delivered reliably with gesture navigation), and the
        // action row needs the right play/pause icon.
        LaunchedEffect(
            behaviorPrefs.pipModeEnabled,
            isPlayerExpanded,
            playbackState.isPlaying,
            playbackState.currentTrack?.id,
        ) {
            val armed = behaviorPrefs.pipModeEnabled &&
                isPlayerExpanded &&
                playbackState.currentTrack != null
            updatePipParams(autoEnter = armed, isPlaying = playbackState.isPlaying)
        }

        LaunchedEffect(accessibilityPrefs.reduceMotion) {
            val level = animationsLevelAfterReduceMotion(
                accessibilityPrefs.reduceMotion,
                appearancePrefs.animationsLevel,
            ) ?: return@LaunchedEffect
            launch { userPreferencesRepository.updatePreference(PreferenceKeys.ANIMATIONS_LEVEL, level) }
        }

        LaunchedEffect(appearancePrefs.animationsLevel) {
            val shouldReduce = MotionLevel.fromKey(appearancePrefs.animationsLevel) == MotionLevel.OFF

            if (accessibilityPrefs.reduceMotion != shouldReduce) {
                launch {
                    userPreferencesRepository.updatePreference(
                        PreferenceKeys.REDUCE_MOTION,
                        shouldReduce,
                    )
                }
            }
        }

        val appLanguage = langPrefs?.appLanguage
        LaunchedEffect(appLanguage) {
            languageToApply(stored = appLanguage, applied = currentLanguage)?.let { language ->
                currentLanguage = language
                getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_APP_LANGUAGE, language).apply()
                recreate()
            }
        }

        LaunchedEffect(privacyPrefs.hideFromRecents) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.appTasks.firstOrNull()
                    ?.setExcludeFromRecents(privacyPrefs.hideFromRecents)
            }
        }

        PreferredKitsuTheme(themePrefs, appearancePrefs, accessibilityPrefs) {
            MediaStoreConsentHost(mediaStoreConsent)
            InterruptedWriteConsent()
            // In the theme's own density: the UI scale setting makes a window narrower in dp.
            val windowSize = with(LocalDensity.current) {
                LocalWindowInfo.current.containerSize.toSize().toDpSize()
            }
            val darkBackdrops = remember { DarkBackdrops() }
            val themeReveal = remember { ThemeReveal(window) }
            SystemBarsAppearance(this@MainActivity, themePrefs.mode.isDark(), darkBackdrops)
            CompositionLocalProvider(
                LocalWideLayout provides isWideWindow(windowSize),
                LocalDarkBackdrops provides darkBackdrops,
                LocalThemeReveal provides themeReveal,
            ) {
                TrackDeleterHost {
                    TrackTrimmerHost {
                        LoudnessTagWritingHost {
                            KitsuApp(
                                onPlayerExpandedChange = { isPlayerExpanded = it },
                                inPictureInPicture = inPipMode,
                            )
                        }
                    }
                }
                // Over the app rather than instead of it: the shell's startup work runs underneath.
                OnboardingHost()
            }
            // Drawn over the app rather than replacing it, so the navigation state survives
            // the trip into the PiP window and back.
            if (inPipMode) {
                PipPlayerContent(track = playbackState.currentTrack)
            }
            ThemeRevealOverlay(themeReveal, animate = currentMotion() != MotionLevel.OFF)
        }
    }

    override fun onStart() {
        super.onStart()
        // A no-op while the session is alive. It matters after the service died in the background:
        // the browser is gone by then and only a fresh connection can play anything again.
        playbackManager.connect()
        // Back from the system settings, where access may have been granted.
        mediaAccess.recheck()
    }

    /** Fallback for Android 11 and older, which have no auto-enter. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val needsManualPip = Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S
        if (needsManualPip && isPipEnabled && isPlayerExpanded) {
            try {
                enterPictureInPictureMode(buildPipParams(autoEnter = false, isPlaying = true))
            } catch (e: IllegalStateException) {
                KitsuLog.w(TAG, "Picture-in-picture refused", e)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(autoEnter: Boolean, isPlaying: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(PIP_ASPECT_WIDTH, PIP_ASPECT_HEIGHT))
            .setActions(pipActions(isPlaying))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    private fun updatePipParams(autoEnter: Boolean, isPlaying: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            setPictureInPictureParams(buildPipParams(autoEnter, isPlaying))
        } catch (e: IllegalStateException) {
            KitsuLog.w(TAG, "Picture-in-picture parameters refused", e)
        }
    }

    /** Prev / play-pause / next in the PiP window, routed through the widget action receiver. */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipActions(isPlaying: Boolean): List<RemoteAction> {
        fun remoteAction(iconRes: Int, titleRes: Int, action: String, requestCode: Int): RemoteAction {
            val intent = Intent(this, WidgetActionReceiver::class.java).setAction(action)
            val pendingIntent = PendingIntent.getBroadcast(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val title = getString(titleRes)
            return RemoteAction(Icon.createWithResource(this, iconRes), title, title, pendingIntent)
        }

        return listOf(
            remoteAction(
                R.drawable.ic_widget_previous,
                R.string.player_previous,
                Constants.WIDGET_ACTION_PREVIOUS,
                PIP_REQUEST_PREVIOUS,
            ),
            remoteAction(
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                if (isPlaying) R.string.player_pause else R.string.player_play,
                Constants.WIDGET_ACTION_PLAY_PAUSE,
                PIP_REQUEST_PLAY_PAUSE,
            ),
            remoteAction(
                R.drawable.ic_widget_next,
                R.string.player_next,
                Constants.WIDGET_ACTION_NEXT,
                PIP_REQUEST_NEXT,
            ),
        )
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePlaylistShortcut(intent)
        handleWidgetRequest(intent)
    }

    /** A wired or USB headset key reaches the focused window before the session; a recording takes it here. */
    // Lint reads ComponentActivity's restricted override; calling the platform method through super is public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        inputEventLog.recordKey(event, InputSource.ACTIVITY)
        if (headsetKeyMonitor.wantsActivityKeys() && headsetKeyMonitor.offer(event)) return true
        return super.dispatchKeyEvent(event)
    }

    /** Keys no focused view consumed; media keys fall through to the session, where compatibility mode counts them. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> playbackManager.playPause()
            KeyEvent.KEYCODE_DPAD_RIGHT ->
                if (event.isShiftPressed) seekBy(SEEK_STEP_MS) else playbackManager.seekToNext()
            KeyEvent.KEYCODE_DPAD_LEFT ->
                if (event.isShiftPressed) seekBy(-SEEK_STEP_MS) else playbackManager.seekToPrevious()
            KeyEvent.KEYCODE_S -> playbackManager.toggleShuffle()
            KeyEvent.KEYCODE_R -> playbackManager.cycleRepeatMode()
            KeyEvent.KEYCODE_F -> playbackManager.toggleFavorite()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun seekBy(deltaMs: Long) {
        val state = playbackManager.playbackState.value
        val target = (state.positionMs + deltaMs).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
        playbackManager.seekTo(target)
    }

    /** A launcher shortcut carries the playlist to open; the nav graph picks it up. */
    private fun handlePlaylistShortcut(intent: Intent?) {
        val playlistId = intent?.getLongExtra(PlaylistShortcutService.EXTRA_PLAYLIST_ID, 0L) ?: 0L
        if (playlistId <= 0L) return
        ShortcutNavigation.request(
            PlaylistTarget(
                playlistId = playlistId,
                isSmart = intent?.getBooleanExtra(PlaylistShortcutService.EXTRA_PLAYLIST_IS_SMART, false) == true,
            ),
        )
        // Cleared so a configuration change does not reopen the playlist over where the user went since.
        intent?.removeExtra(PlaylistShortcutService.EXTRA_PLAYLIST_ID)
    }

    /** A widget's "open player" / "open queue" button; the shell expands the player when it can. */
    private fun handleWidgetRequest(intent: Intent?) {
        val request = when (intent?.action) {
            Constants.WIDGET_ACTION_OPEN_PLAYER -> PlayerRequest.PLAYER
            Constants.WIDGET_ACTION_OPEN_QUEUE -> PlayerRequest.QUEUE
            else -> return
        }
        PlayerRequests.request(request)
        // Cleared so a configuration change does not open the player again.
        intent.action = null
    }
}

/** The language to switch to, or null: nothing stored yet, or already the one this activity was built with. */
internal fun languageToApply(stored: String?, applied: String): String? = stored?.takeIf { it != applied }
