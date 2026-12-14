package dev.loklifay.kitsu.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.Gesture
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.movedUnder
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class ThemePreferences(
    val themeMode: String = "system",
    val amoledMode: Boolean = false,
    val accentColor: String = "neutral",
    val customAccentHue: Int = 260,
    val customAccentContrast: Int = 70,
    val dynamicColor: Boolean = false,
    val dynamicColorFromArtwork: Boolean = true,
)

data class AppearancePreferences(
    val appIcon: String = "light",
    val coverStyle: String = "card",
    val coverCornerRadius: Int = 16,
    val progressBarStyle: String = "line",
    val progressBarColor: String = "track_accent",
    val soundBarDensity: Int = 50,
    val waveformShape: String = "bars",
    val dotsDensity: Int = 50,
    val miniPlayerStyle: String = "standard",
    val visualizerStyle: String = "off",
    val visualizerColor: String = "track_accent",
    val visualizerSensitivity: Int = 70,
    val visualizerSmoothness: Int = 70,
    val playerBlurAmount: Int = 50,
    val playerBrightness: Int = 50,
    /** "artwork" blurs the cover behind the player, "ambient" draws the flowing colour haze. */
    val playerBackgroundStyle: String = "artwork",
    /** Lets the bass speed up and brighten the ambient background; needs the visualizer capture. */
    val playerBackgroundReactive: Boolean = false,
    /** How fast the ambient haze flows, in percent of its designed pace. */
    val playerBackgroundSpeed: Int = 100,
    /** How far the widget background is faded out, in percent; 0 leaves it as designed. */
    val widgetTransparency: Int = 0,
    /** `WidgetTheme` and `WidgetColorSource` keys. */
    val widgetTheme: String = "dark",
    val widgetColorSource: String = "app",
    /** "Full" shows the sung line's translation as its second line instead of the next line. */
    val widgetLyricsTranslation: Boolean = false,
    val listViewMode: String = "list",
    val gridColumns: Int = 0,
    /** Albums tab only: the grid of covers, or a compact row per album. */
    val albumsGridView: Boolean = true,
    val coverSizeInList: Int = 56,
    val showTrackNumbers: Boolean = false,
    val showDuration: Boolean = true,
    /** How the library's A–Z rail copes with more letters than fit: "scroll" or "grouped". */
    val alphabetBarMode: String = "scroll",
    /** Tints the playing track's row in the library and on detail screens with the track's accent. */
    val highlightPlayingTrack: Boolean = true,
    /** A track tagged with a work and a movement is named "II. Andante" under its work. */
    val classicalTitles: Boolean = true,
    val navigationType: String = "bottom_bar",
    val showNavLabels: Boolean = false,
    /** "brightness" or "pill"; see NavTabHighlight. */
    val navTabHighlight: String = "brightness",
    val navTabOrder: List<String> = listOf("home", "library", "albums", "playlists", "settings"),
    val miniPlayerPosition: String = "above_nav",
    val fontFamily: String = "system",
    val uiScale: Int = 100,
    val animationsLevel: String = "full",
    val alwaysOnDisplay: Boolean = false,
    val aodShowClock: Boolean = true,
    val aodShowTrack: Boolean = true,
    val aodShowCover: Boolean = false,
    val aodShowProgress: Boolean = false,
    val aodShowControls: Boolean = false,
    val aodShowVisualizer: Boolean = false,
    /** A dim ambient haze behind the AOD parts while music plays; black on pause. */
    val aodAmbientBackground: Boolean = false,
    /** The AOD haze's brightness, in percent of the player's. */
    val aodAmbientBrightness: Int = 15,
    /** Window brightness while the AOD mode is up, in percent. */
    val aodBrightness: Int = DEFAULT_AOD_BRIGHTNESS,
    /** Order the always-on parts are stacked in, as a JSON array of their ids. */
    val aodElementOrder: String = "",
    /** Seconds of no touch on the player before the AOD mode opens itself; 0 disables that. */
    val aodAutoDelay: Int = 0,
    /** The player's bottom bar, as a JSON array of the shown action ids; blank means the default. */
    val playerBarActions: String = "",
    /** The track menu's tiles, as a JSON array of their ids; blank means the default. */
    val trackMenuTiles: String = "",
    /** Pins a miniature of the player above its settings while they are scrolled through. */
    val playerPreview: Boolean = false,
    /** "plain" draws the play button as a bare glyph, "filled" on a white disc. */
    val playerPlayButton: String = "plain",
    /** The mini-player's buttons as a JSON array of ids; blank means what its style shows. */
    val miniPlayerButtons: String = "",
    /** What leaves the AOD mode: "tap", "double_tap" or "swipe_up". */
    val aodExitGesture: String = "tap",
    val aodShowDate: Boolean = false,
    val aodShowNext: Boolean = false,
)

data class PlaybackPreferences(
    val crossfadeDuration: Int = 0,
    val crossfadeCurve: String = "equal_power",
    val crossfadeMode: String = "smart",
    val crossfadeSeamlessJoints: Boolean = false,
    val pauseAfterEachTrack: Boolean = false,
    val skipSilence: String = "off",
    val silenceThreshold: Int = -50,
    val rewindInterval: Int = 10,
    val forwardInterval: Int = 10,
    /** The player's ⏮/⏭ seek by those intervals on a tap and change the track on a hold. */
    val skipButtonsSeek: Boolean = false,
    val rememberPosition: Int = 10,
    val autoPlaySimilar: Boolean = false,
    val shuffleEndless: Boolean = false,
    val multipleQueues: Boolean = true,
    val replayGain: ReplayGainSettings = ReplayGainSettings(),
    val loudnessSource: LoudnessSource = LoudnessSource.TAGS,
    val externalEqualizer: Boolean = false,
    val processingOutput: ProcessingOutput = ProcessingOutput.FLOAT,
    val outputMode: OutputMode = OutputMode.PROCESSING,
)

/** Maps the flat `volume_normalization` setting: both of its strengths mean track gain. */
internal fun legacyReplayGainMode(volumeNormalization: String?): String? = when (volumeNormalization) {
    "track", "album" -> ReplayGainMode.TRACK.key
    else -> null
}

/** Dim enough to leave running all night, bright enough to still read the clock. */
const val DEFAULT_AOD_BRIGHTNESS = 5

data class ScannerPreferences(
    val scanMode: String = "all",
    val scanFolders: List<String> = emptyList(),
    val excludedFolders: List<String> = emptyList(),
    val autoScan: String = "on_start",
    val autoScanModes: List<String> = emptyList(),
    val minTrackDuration: Int = 10,
    val maxTrackDuration: Int = 0,
    val scanHiddenFolders: Boolean = false,
    val hiddenFolderPatterns: List<String> = emptyList(),
    val foldersAsAlbums: Boolean = false,
    /** Off: a disc image stays one track whatever cue sheet it has. */
    val readCueSheets: Boolean = true,
    val autoFetchAlbumArt: Boolean = false,
    /** Cover sources in the order they are tried; the cheap keyless ones first. */
    val albumArtSources: List<String> = listOf("itunes", "deezer", "musicbrainz"),
) {
    /** An empty mode set falls back to the single-choice [autoScan] key. */
    val effectiveAutoScanModes: Set<String>
        get() = autoScanModes.toSet().ifEmpty { if (autoScan != "manual") setOf(autoScan) else emptySet() }
}

data class BluetoothPreferences(
    val pauseOnDisconnect: Boolean = true,
    val resumeOnConnect: String = "resume",
    val resumeDelay: Int = 0,
    val bluetoothAudioDelay: Int = 0,
    val doubleTapAction: String = "next",
    val tripleTapAction: String = "previous",
    val longPressAction: String = "assistant",
    val experimentalButtonMode: Boolean = false,
    val experimentalClickWindow: Int = 400,
    /** Key codes compatibility mode counts presses of; empty means the two single-button defaults. */
    val headsetButtonKeys: Set<Int> = emptySet(),
    val headsetLongPressMs: Int = DEFAULT_HEADSET_LONG_PRESS_MS,
    /** Per-headset overrides, keyed by Bluetooth address. */
    val headsetProfiles: Map<String, HeadsetButtonProfile> = emptyMap(),
)

const val DEFAULT_HEADSET_LONG_PRESS_MS = 600

data class NotificationPreferences(
    val notificationStyle: String = "expanded",
    val bgColor: String = "album_art",
    val priority: String = "standard",
    val notificationButtons: String = "previous,play_pause,next,favorite,stop",
)

data class PrivacyPreferences(
    val privateMode: Boolean = false,
    val saveHistory: Boolean = true,
    val saveStatistics: Boolean = true,
    val secureMode: Boolean = false,
    val hideFromRecents: Boolean = false,
    val autoClearHistory: String = "never",
)

data class BehaviorPreferences(
    val startupScreen: String = "home",
    val autoPlayOnStartup: Boolean = false,
    val startupDelay: Int = 0,
    val onPhoneCall: String = "pause",
    val onNotification: String = "duck",
    val resumeAfterInterruption: Boolean = true,
    val hapticFeedback: Boolean = true,
    /** Comma-joined silenced toast categories, decoded by `ToastCategory.decode`. */
    val mutedToasts: String = "",
    val shakeAction: GestureAction = Gesture.SHAKE.default,
    val flipAction: GestureAction = Gesture.FLIP.default,
    val swipeLeftAction: GestureAction = Gesture.SWIPE_LEFT.default,
    val swipeRightAction: GestureAction = Gesture.SWIPE_RIGHT.default,
    val doubleTapLeftAction: GestureAction = Gesture.DOUBLE_TAP_LEFT.default,
    val doubleTapRightAction: GestureAction = Gesture.DOUBLE_TAP_RIGHT.default,
    val keepScreenOn: String = "off",
    val pipModeEnabled: Boolean = false,
)

data class IntegrationPreferences(
    val listenbrainzEnabled: Boolean = false,
    val listenbrainzToken: String = "",
    val androidAutoEnabled: Boolean = true,
    val androidAutoShowCovers: Boolean = true,
    val musicbrainzEnabled: Boolean = false,
)

/** [prefetch] is one of [LyricsPrefetch]'s values. */
data class LyricsPreferences(val prefetch: String = LyricsPrefetch.WIFI, val saveLrcFiles: Boolean = false)

/** When lyrics are fetched ahead of the lyrics screen: for the playing and the next track, and by the library pass. */
object LyricsPrefetch {
    const val OFF = "off"
    const val WIFI = "wifi"
    const val ALWAYS = "always"
}

data class PerformancePreferences(
    val energySavingMode: String = "off",
    val energySavingThreshold: Int = 15,
    val coverCacheMode: String = "disk",
    val waveformCacheSizeMb: Int = 50,
    val preloadTracks: Int = 1,
    val blurQuality: String = "medium",
)

data class AccessibilityPreferences(
    val largeControls: Boolean = false,
    val highContrast: Boolean = false,
    val textScale: Int = 100,
    val boldText: Boolean = false,
    val reduceMotion: Boolean = false,
)

data class PlaylistPreferences(
    val recentlyPlayedLimit: Int = 50,
    val mostPlayedLimit: Int = 50,
    val recentlyAddedPeriod: String = "month",
    val sortMode: String = "custom",
    val gridView: Boolean = false,
    val topPeriod: String = "MONTH",
) {
    /** Start of the "recently added" window; null when the list is switched off, 0 for all time. */
    fun recentlyAddedSince(nowMs: Long = System.currentTimeMillis()): Long? = when (recentlyAddedPeriod) {
        "off" -> null
        "week" -> nowMs - TimeUnit.DAYS.toMillis(DAYS_IN_WEEK)
        "month" -> nowMs - TimeUnit.DAYS.toMillis(DAYS_IN_MONTH)
        else -> 0L
    }
}

private const val DAYS_IN_WEEK = 7L
private const val DAYS_IN_MONTH = 30L

private val DEFAULT_SECTIONS_ORDER = listOf(
    "continue_playback", "recently_played", "most_played", "recently_added",
    "favorites", "daily_mix", "stats", "random_track", "queue_preview",
    "wifi_transfer", "shuffle_all", "activity_calendar", "on_this_day", "radio",
)

data class HomePreferences(
    val sectionsOrder: List<String> = DEFAULT_SECTIONS_ORDER,
    val continuePlayback: Boolean = true,
    val recentlyPlayed: Boolean = true,
    val mostPlayed: Boolean = true,
    val recentlyAdded: Boolean = true,
    val favorites: Boolean = true,
    val dailyMix: Boolean = true,
    val stats: Boolean = true,
    val randomTrack: Boolean = true,
    val queuePreview: Boolean = true,
    val wifiTransfer: Boolean = true,
    val shuffleAll: Boolean = true,
    val activityCalendar: Boolean = false,
    val onThisDay: Boolean = false,
    val radio: Boolean = false,
)

data class AdvancedPreferences(val developerMode: Boolean = false)

data class LanguagePreferences(val appLanguage: String = "system")

private val themeDefaults = ThemePreferences()
private val appearanceDefaults = AppearancePreferences()
private val playbackDefaults = PlaybackPreferences()
private val scannerDefaults = ScannerPreferences()
private val bluetoothDefaults = BluetoothPreferences()
private val notificationDefaults = NotificationPreferences()
private val privacyDefaults = PrivacyPreferences()
private val behaviorDefaults = BehaviorPreferences()
private val integrationDefaults = IntegrationPreferences()
private val lyricsDefaults = LyricsPreferences()
private val performanceDefaults = PerformancePreferences()
private val accessibilityDefaults = AccessibilityPreferences()
private val playlistDefaults = PlaylistPreferences()
private val homeDefaults = HomePreferences()
private val advancedDefaults = AdvancedPreferences()
private val languageDefaults = LanguagePreferences()

internal fun scannerPreferencesOf(prefs: Preferences) = ScannerPreferences(
    scanMode = prefs[PreferenceKeys.SCAN_MODE] ?: scannerDefaults.scanMode,
    scanFolders = decodeStringList(prefs[PreferenceKeys.SCAN_FOLDERS]) ?: scannerDefaults.scanFolders,
    excludedFolders = decodeStringList(prefs[PreferenceKeys.EXCLUDED_FOLDERS])
        ?: scannerDefaults.excludedFolders,
    autoScan = prefs[PreferenceKeys.AUTO_SCAN] ?: scannerDefaults.autoScan,
    autoScanModes = decodeStringList(prefs[PreferenceKeys.AUTO_SCAN_MODES]) ?: scannerDefaults.autoScanModes,
    minTrackDuration = prefs[PreferenceKeys.MIN_TRACK_DURATION] ?: scannerDefaults.minTrackDuration,
    maxTrackDuration = prefs[PreferenceKeys.MAX_TRACK_DURATION] ?: scannerDefaults.maxTrackDuration,
    scanHiddenFolders = prefs[PreferenceKeys.SCAN_HIDDEN_FOLDERS] ?: scannerDefaults.scanHiddenFolders,
    hiddenFolderPatterns = decodeStringList(prefs[PreferenceKeys.HIDDEN_FOLDER_PATTERNS])
        ?: scannerDefaults.hiddenFolderPatterns,
    foldersAsAlbums = prefs[PreferenceKeys.FOLDERS_AS_ALBUMS] ?: scannerDefaults.foldersAsAlbums,
    readCueSheets = prefs[PreferenceKeys.READ_CUE_SHEETS] ?: scannerDefaults.readCueSheets,
    autoFetchAlbumArt = prefs[PreferenceKeys.AUTO_FETCH_ALBUM_ART] ?: scannerDefaults.autoFetchAlbumArt,
    albumArtSources = decodeStringList(prefs[PreferenceKeys.ALBUM_ART_SOURCES])
        ?: scannerDefaults.albumArtSources,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val credentialCrypto: CredentialCrypto,
) {

    /** A read failure falls back to the defaults. */
    private val stored: Flow<Preferences> = dataStore.data.catch { error ->
        if (error !is IOException) throw error
        KitsuLog.e(TAG, "Preferences could not be read; using defaults", error, category = ErrorCategory.GENERAL)
        emit(emptyPreferences())
    }.map(::withinRanges)

    val themePreferences: Flow<ThemePreferences> = stored.map { prefs ->
        ThemePreferences(
            themeMode = prefs[PreferenceKeys.THEME_MODE] ?: themeDefaults.themeMode,
            amoledMode = prefs[PreferenceKeys.AMOLED_MODE] ?: themeDefaults.amoledMode,
            accentColor = prefs[PreferenceKeys.ACCENT_COLOR] ?: themeDefaults.accentColor,
            customAccentHue = prefs[PreferenceKeys.CUSTOM_ACCENT_HUE] ?: themeDefaults.customAccentHue,
            customAccentContrast = prefs[PreferenceKeys.CUSTOM_ACCENT_CONTRAST] ?: themeDefaults.customAccentContrast,
            dynamicColor = prefs[PreferenceKeys.DYNAMIC_COLOR] ?: themeDefaults.dynamicColor,
            dynamicColorFromArtwork = prefs[PreferenceKeys.DYNAMIC_COLOR_FROM_ARTWORK]
                ?: themeDefaults.dynamicColorFromArtwork,
        )
    }
        .distinctUntilChanged()

    val appearancePreferences: Flow<AppearancePreferences> = stored.map { prefs ->
        val legacyAodStyle = prefs[PreferenceKeys.AOD_STYLE]
        AppearancePreferences(
            appIcon = prefs[PreferenceKeys.APP_ICON] ?: appearanceDefaults.appIcon,
            coverStyle = prefs[PreferenceKeys.COVER_STYLE] ?: appearanceDefaults.coverStyle,
            coverCornerRadius = prefs[PreferenceKeys.COVER_CORNER_RADIUS] ?: appearanceDefaults.coverCornerRadius,
            progressBarStyle = prefs[PreferenceKeys.PROGRESS_BAR_STYLE] ?: appearanceDefaults.progressBarStyle,
            progressBarColor = prefs[PreferenceKeys.PROGRESS_BAR_COLOR] ?: appearanceDefaults.progressBarColor,
            soundBarDensity = prefs[PreferenceKeys.SOUND_BAR_DENSITY] ?: appearanceDefaults.soundBarDensity,
            waveformShape = prefs[PreferenceKeys.WAVEFORM_SHAPE] ?: appearanceDefaults.waveformShape,
            dotsDensity = prefs[PreferenceKeys.DOTS_DENSITY] ?: appearanceDefaults.dotsDensity,
            miniPlayerStyle = prefs[PreferenceKeys.MINI_PLAYER_STYLE] ?: appearanceDefaults.miniPlayerStyle,
            visualizerStyle = prefs[PreferenceKeys.VISUALIZER_STYLE] ?: appearanceDefaults.visualizerStyle,
            visualizerColor = prefs[PreferenceKeys.VISUALIZER_COLOR] ?: appearanceDefaults.visualizerColor,
            visualizerSensitivity = prefs[PreferenceKeys.VISUALIZER_SENSITIVITY]
                ?: appearanceDefaults.visualizerSensitivity,
            visualizerSmoothness = prefs[PreferenceKeys.VISUALIZER_SMOOTHNESS]
                ?: appearanceDefaults.visualizerSmoothness,
            playerBlurAmount = prefs[PreferenceKeys.PLAYER_BLUR_AMOUNT] ?: appearanceDefaults.playerBlurAmount,
            playerBrightness = prefs[PreferenceKeys.PLAYER_BRIGHTNESS] ?: appearanceDefaults.playerBrightness,
            playerBackgroundStyle = prefs[PreferenceKeys.PLAYER_BACKGROUND_STYLE]
                ?: appearanceDefaults.playerBackgroundStyle,
            playerBackgroundReactive = prefs[PreferenceKeys.PLAYER_BACKGROUND_REACTIVE]
                ?: appearanceDefaults.playerBackgroundReactive,
            playerBackgroundSpeed = prefs[PreferenceKeys.PLAYER_BACKGROUND_SPEED]
                ?: appearanceDefaults.playerBackgroundSpeed,
            widgetTransparency = prefs[PreferenceKeys.WIDGET_TRANSPARENCY] ?: appearanceDefaults.widgetTransparency,
            widgetTheme = prefs[PreferenceKeys.WIDGET_THEME] ?: appearanceDefaults.widgetTheme,
            widgetColorSource = prefs[PreferenceKeys.WIDGET_COLOR_SOURCE] ?: appearanceDefaults.widgetColorSource,
            widgetLyricsTranslation = prefs[PreferenceKeys.WIDGET_LYRICS_TRANSLATION]
                ?: appearanceDefaults.widgetLyricsTranslation,
            listViewMode = prefs[PreferenceKeys.LIST_VIEW_MODE] ?: appearanceDefaults.listViewMode,
            gridColumns = prefs[PreferenceKeys.GRID_COLUMNS] ?: appearanceDefaults.gridColumns,
            albumsGridView = prefs[PreferenceKeys.ALBUMS_GRID_VIEW] ?: appearanceDefaults.albumsGridView,
            coverSizeInList = prefs[PreferenceKeys.COVER_SIZE_IN_LIST] ?: appearanceDefaults.coverSizeInList,
            showTrackNumbers = prefs[PreferenceKeys.SHOW_TRACK_NUMBERS] ?: appearanceDefaults.showTrackNumbers,
            alphabetBarMode = prefs[PreferenceKeys.ALPHABET_BAR_MODE] ?: appearanceDefaults.alphabetBarMode,
            showDuration = prefs[PreferenceKeys.SHOW_DURATION] ?: appearanceDefaults.showDuration,
            highlightPlayingTrack = prefs[PreferenceKeys.HIGHLIGHT_PLAYING_TRACK]
                ?: appearanceDefaults.highlightPlayingTrack,
            classicalTitles = prefs[PreferenceKeys.CLASSICAL_TITLES] ?: appearanceDefaults.classicalTitles,
            navigationType = prefs[PreferenceKeys.NAVIGATION_TYPE] ?: appearanceDefaults.navigationType,
            showNavLabels = prefs[PreferenceKeys.SHOW_NAV_LABELS] ?: appearanceDefaults.showNavLabels,
            navTabHighlight = prefs[PreferenceKeys.NAV_TAB_HIGHLIGHT] ?: appearanceDefaults.navTabHighlight,
            navTabOrder = decodeStringList(prefs[PreferenceKeys.NAV_TAB_ORDER]) ?: appearanceDefaults.navTabOrder,
            miniPlayerPosition = prefs[PreferenceKeys.MINI_PLAYER_POSITION] ?: appearanceDefaults.miniPlayerPosition,
            fontFamily = prefs[PreferenceKeys.FONT_FAMILY] ?: appearanceDefaults.fontFamily,
            uiScale = prefs[PreferenceKeys.UI_SCALE] ?: appearanceDefaults.uiScale,
            animationsLevel = prefs[PreferenceKeys.ANIMATIONS_LEVEL] ?: appearanceDefaults.animationsLevel,
            alwaysOnDisplay = prefs[PreferenceKeys.ALWAYS_ON_DISPLAY] ?: appearanceDefaults.alwaysOnDisplay,
            aodShowClock = prefs[PreferenceKeys.AOD_SHOW_CLOCK] ?: appearanceDefaults.aodShowClock,
            aodShowTrack = prefs[PreferenceKeys.AOD_SHOW_TRACK] ?: appearanceDefaults.aodShowTrack,
            // Cover and visualizer fall back to the legacy AOD_STYLE preset until their switch is set.
            aodShowCover = prefs[PreferenceKeys.AOD_SHOW_COVER] ?: (legacyAodStyle == "cover"),
            aodShowProgress = prefs[PreferenceKeys.AOD_SHOW_PROGRESS] ?: appearanceDefaults.aodShowProgress,
            aodShowControls = prefs[PreferenceKeys.AOD_SHOW_CONTROLS] ?: appearanceDefaults.aodShowControls,
            aodShowVisualizer = prefs[PreferenceKeys.AOD_SHOW_VISUALIZER] ?: (legacyAodStyle == "visualizer"),
            aodAmbientBackground = prefs[PreferenceKeys.AOD_AMBIENT_BACKGROUND]
                ?: appearanceDefaults.aodAmbientBackground,
            aodAmbientBrightness = prefs[PreferenceKeys.AOD_AMBIENT_BRIGHTNESS]
                ?: appearanceDefaults.aodAmbientBrightness,
            aodBrightness = prefs[PreferenceKeys.AOD_BRIGHTNESS] ?: appearanceDefaults.aodBrightness,
            aodElementOrder = prefs[PreferenceKeys.AOD_ELEMENT_ORDER] ?: appearanceDefaults.aodElementOrder,
            aodAutoDelay = prefs[PreferenceKeys.AOD_AUTO_DELAY] ?: appearanceDefaults.aodAutoDelay,
            playerBarActions = prefs[PreferenceKeys.PLAYER_BAR_ACTIONS] ?: appearanceDefaults.playerBarActions,
            trackMenuTiles = prefs[PreferenceKeys.TRACK_MENU_TILES] ?: appearanceDefaults.trackMenuTiles,
            playerPreview = prefs[PreferenceKeys.PLAYER_PREVIEW] ?: appearanceDefaults.playerPreview,
            playerPlayButton = prefs[PreferenceKeys.PLAYER_PLAY_BUTTON] ?: appearanceDefaults.playerPlayButton,
            miniPlayerButtons = prefs[PreferenceKeys.MINI_PLAYER_BUTTONS] ?: appearanceDefaults.miniPlayerButtons,
            aodExitGesture = prefs[PreferenceKeys.AOD_EXIT_GESTURE] ?: appearanceDefaults.aodExitGesture,
            aodShowDate = prefs[PreferenceKeys.AOD_SHOW_DATE] ?: appearanceDefaults.aodShowDate,
            aodShowNext = prefs[PreferenceKeys.AOD_SHOW_NEXT] ?: appearanceDefaults.aodShowNext,
        )
    }
        .distinctUntilChanged()

    val playbackPreferences: Flow<PlaybackPreferences> = stored.map { prefs ->
        PlaybackPreferences(
            crossfadeDuration = prefs[PreferenceKeys.CROSSFADE_DURATION] ?: playbackDefaults.crossfadeDuration,
            crossfadeCurve = prefs[PreferenceKeys.CROSSFADE_CURVE] ?: playbackDefaults.crossfadeCurve,
            crossfadeMode = prefs[PreferenceKeys.CROSSFADE_MODE] ?: playbackDefaults.crossfadeMode,
            crossfadeSeamlessJoints =
                prefs[PreferenceKeys.CROSSFADE_SEAMLESS_JOINTS] ?: playbackDefaults.crossfadeSeamlessJoints,
            pauseAfterEachTrack = prefs[PreferenceKeys.GAPLESS_PLAYBACK] == false,
            skipSilence = prefs[PreferenceKeys.SKIP_SILENCE] ?: playbackDefaults.skipSilence,
            silenceThreshold = prefs[PreferenceKeys.SILENCE_THRESHOLD] ?: playbackDefaults.silenceThreshold,
            rewindInterval = prefs[PreferenceKeys.REWIND_INTERVAL] ?: playbackDefaults.rewindInterval,
            forwardInterval = prefs[PreferenceKeys.FORWARD_INTERVAL] ?: playbackDefaults.forwardInterval,
            skipButtonsSeek = prefs[PreferenceKeys.SKIP_BUTTONS_SEEK] ?: playbackDefaults.skipButtonsSeek,
            rememberPosition = prefs[PreferenceKeys.REMEMBER_POSITION] ?: playbackDefaults.rememberPosition,
            autoPlaySimilar = prefs[PreferenceKeys.AUTO_PLAY_SIMILAR] ?: playbackDefaults.autoPlaySimilar,
            shuffleEndless = prefs[PreferenceKeys.SHUFFLE_ENDLESS] ?: playbackDefaults.shuffleEndless,
            multipleQueues = prefs[PreferenceKeys.MULTIPLE_QUEUES] ?: playbackDefaults.multipleQueues,
            replayGain = ReplayGainSettings(
                mode = ReplayGainMode.fromKey(
                    prefs[PreferenceKeys.REPLAY_GAIN_MODE]
                        ?: legacyReplayGainMode(prefs[PreferenceKeys.VOLUME_NORMALIZATION]),
                ),
                preampDb = (prefs[PreferenceKeys.REPLAY_GAIN_PREAMP] ?: playbackDefaults.replayGain.preampDb)
                    .coerceIn(ReplayGainSettings.MIN_PREAMP_DB, ReplayGainSettings.MAX_PREAMP_DB),
                untaggedDb = (prefs[PreferenceKeys.REPLAY_GAIN_UNTAGGED] ?: playbackDefaults.replayGain.untaggedDb)
                    .coerceIn(ReplayGainSettings.MIN_UNTAGGED_DB, 0),
            ),
            loudnessSource = LoudnessSource.fromKey(prefs[PreferenceKeys.LOUDNESS_SOURCE]),
            externalEqualizer = prefs[PreferenceKeys.EXTERNAL_EQUALIZER] ?: playbackDefaults.externalEqualizer,
            processingOutput = ProcessingOutput.fromKey(prefs[PreferenceKeys.PROCESSING_OUTPUT]),
            outputMode = OutputMode.fromKey(prefs[PreferenceKeys.OUTPUT_MODE]),
        )
    }
        .distinctUntilChanged()

    val scannerPreferences: Flow<ScannerPreferences> = stored.map(::scannerPreferencesOf).distinctUntilChanged()

    val bluetoothPreferences: Flow<BluetoothPreferences> = stored.map { prefs ->
        BluetoothPreferences(
            pauseOnDisconnect = prefs[PreferenceKeys.PAUSE_ON_DISCONNECT] ?: bluetoothDefaults.pauseOnDisconnect,
            resumeOnConnect = prefs[PreferenceKeys.RESUME_ON_CONNECT] ?: bluetoothDefaults.resumeOnConnect,
            resumeDelay = prefs[PreferenceKeys.RESUME_DELAY] ?: bluetoothDefaults.resumeDelay,
            bluetoothAudioDelay = prefs[PreferenceKeys.BLUETOOTH_AUDIO_DELAY] ?: bluetoothDefaults.bluetoothAudioDelay,
            doubleTapAction = prefs[PreferenceKeys.DOUBLE_TAP_ACTION] ?: bluetoothDefaults.doubleTapAction,
            tripleTapAction = prefs[PreferenceKeys.TRIPLE_TAP_ACTION] ?: bluetoothDefaults.tripleTapAction,
            longPressAction = prefs[PreferenceKeys.LONG_PRESS_ACTION] ?: bluetoothDefaults.longPressAction,
            experimentalButtonMode = prefs[PreferenceKeys.EXPERIMENTAL_BUTTON_MODE]
                ?: bluetoothDefaults.experimentalButtonMode,
            experimentalClickWindow = prefs[PreferenceKeys.EXPERIMENTAL_CLICK_WINDOW]
                ?: bluetoothDefaults.experimentalClickWindow,
            headsetButtonKeys = prefs[PreferenceKeys.HEADSET_BUTTON_KEYS].orEmpty()
                .split(',').mapNotNullTo(mutableSetOf()) { it.trim().toIntOrNull() },
            headsetLongPressMs = prefs[PreferenceKeys.HEADSET_LONG_PRESS_MS] ?: bluetoothDefaults.headsetLongPressMs,
            headsetProfiles = decodeHeadsetProfiles(prefs[PreferenceKeys.HEADSET_BUTTON_PROFILES]),
        )
    }
        .distinctUntilChanged()

    val notificationPreferences: Flow<NotificationPreferences> = stored.map { prefs ->
        NotificationPreferences(
            notificationStyle = prefs[PreferenceKeys.NOTIFICATION_STYLE] ?: notificationDefaults.notificationStyle,
            bgColor = prefs[PreferenceKeys.NOTIFICATION_BG_COLOR] ?: notificationDefaults.bgColor,
            priority = prefs[PreferenceKeys.NOTIFICATION_PRIORITY] ?: notificationDefaults.priority,
            notificationButtons = prefs[PreferenceKeys.NOTIFICATION_BUTTONS]
                ?: notificationDefaults.notificationButtons,
        )
    }
        .distinctUntilChanged()

    val privacyPreferences: Flow<PrivacyPreferences> = stored.map { prefs ->
        PrivacyPreferences(
            privateMode = prefs[PreferenceKeys.PRIVATE_MODE] ?: privacyDefaults.privateMode,
            saveHistory = prefs[PreferenceKeys.SAVE_HISTORY] ?: privacyDefaults.saveHistory,
            saveStatistics = prefs[PreferenceKeys.SAVE_STATISTICS] ?: privacyDefaults.saveStatistics,
            secureMode = prefs[PreferenceKeys.SECURE_MODE] ?: privacyDefaults.secureMode,
            hideFromRecents = prefs[PreferenceKeys.HIDE_FROM_RECENTS] ?: privacyDefaults.hideFromRecents,
            autoClearHistory = prefs[PreferenceKeys.AUTO_CLEAR_HISTORY] ?: privacyDefaults.autoClearHistory,
        )
    }
        .distinctUntilChanged()

    val behaviorPreferences: Flow<BehaviorPreferences> = stored.map { prefs ->
        BehaviorPreferences(
            startupScreen = prefs[PreferenceKeys.STARTUP_SCREEN] ?: behaviorDefaults.startupScreen,
            autoPlayOnStartup = prefs[PreferenceKeys.AUTO_PLAY_ON_STARTUP] ?: behaviorDefaults.autoPlayOnStartup,
            startupDelay = prefs[PreferenceKeys.STARTUP_DELAY] ?: behaviorDefaults.startupDelay,
            onPhoneCall = prefs[PreferenceKeys.ON_PHONE_CALL] ?: behaviorDefaults.onPhoneCall,
            onNotification = prefs[PreferenceKeys.ON_NOTIFICATION] ?: behaviorDefaults.onNotification,
            resumeAfterInterruption = prefs[PreferenceKeys.RESUME_AFTER_INTERRUPTION]
                ?: behaviorDefaults.resumeAfterInterruption,
            hapticFeedback = prefs[PreferenceKeys.HAPTIC_FEEDBACK] ?: behaviorDefaults.hapticFeedback,
            mutedToasts = prefs[PreferenceKeys.MUTED_TOASTS] ?: behaviorDefaults.mutedToasts,
            shakeAction = Gesture.SHAKE.actionFor(
                prefs[PreferenceKeys.SHAKE_ACTION],
                fallback = if (prefs[PreferenceKeys.SHAKE_TO_SKIP] == true) GestureAction.NEXT else GestureAction.NONE,
            ),
            flipAction = Gesture.FLIP.actionFor(
                prefs[PreferenceKeys.FLIP_ACTION],
                fallback = if (prefs[PreferenceKeys.FLIP_TO_PAUSE] == true) GestureAction.PAUSE else GestureAction.NONE,
            ),
            swipeLeftAction = Gesture.SWIPE_LEFT.actionFor(prefs[PreferenceKeys.SWIPE_LEFT_ACTION]),
            swipeRightAction = Gesture.SWIPE_RIGHT.actionFor(prefs[PreferenceKeys.SWIPE_RIGHT_ACTION]),
            doubleTapLeftAction = Gesture.DOUBLE_TAP_LEFT.actionFor(prefs[PreferenceKeys.DOUBLE_TAP_LEFT_ACTION]),
            doubleTapRightAction = Gesture.DOUBLE_TAP_RIGHT.actionFor(prefs[PreferenceKeys.DOUBLE_TAP_RIGHT_ACTION]),
            keepScreenOn = prefs[PreferenceKeys.KEEP_SCREEN_ON] ?: behaviorDefaults.keepScreenOn,
            pipModeEnabled = prefs[PreferenceKeys.PIP_MODE_ENABLED] ?: behaviorDefaults.pipModeEnabled,
        )
    }
        .distinctUntilChanged()

    /** Decryption sits after the dedup: it is an AndroidKeyStore round trip, not a field read. */
    val integrationPreferences: Flow<IntegrationPreferences> = stored.map { prefs ->
        IntegrationPreferences(
            listenbrainzEnabled = prefs[PreferenceKeys.LISTENBRAINZ_ENABLED] ?: integrationDefaults.listenbrainzEnabled,
            listenbrainzToken = prefs[PreferenceKeys.LISTENBRAINZ_TOKEN] ?: integrationDefaults.listenbrainzToken,
            androidAutoEnabled = prefs[PreferenceKeys.ANDROID_AUTO_ENABLED] ?: integrationDefaults.androidAutoEnabled,
            androidAutoShowCovers = prefs[PreferenceKeys.ANDROID_AUTO_SHOW_COVERS]
                ?: integrationDefaults.androidAutoShowCovers,
            musicbrainzEnabled = prefs[PreferenceKeys.MUSICBRAINZ_ENABLED] ?: integrationDefaults.musicbrainzEnabled,
        )
    }
        .distinctUntilChanged()
        .map { it.copy(listenbrainzToken = credentialCrypto.decrypt(it.listenbrainzToken)) }

    val lyricsPreferences: Flow<LyricsPreferences> = stored.map { prefs ->
        LyricsPreferences(
            prefetch = prefs[PreferenceKeys.LYRICS_PREFETCH] ?: lyricsDefaults.prefetch,
            saveLrcFiles = prefs[PreferenceKeys.LYRICS_SAVE_LRC] ?: lyricsDefaults.saveLrcFiles,
        )
    }
        .distinctUntilChanged()

    val performancePreferences: Flow<PerformancePreferences> = stored.map { prefs ->
        PerformancePreferences(
            energySavingMode = prefs[PreferenceKeys.ENERGY_SAVING_MODE] ?: performanceDefaults.energySavingMode,
            energySavingThreshold = prefs[PreferenceKeys.ENERGY_SAVING_THRESHOLD]
                ?: performanceDefaults.energySavingThreshold,
            coverCacheMode = prefs[PreferenceKeys.COVER_CACHE_MODE] ?: performanceDefaults.coverCacheMode,
            waveformCacheSizeMb = prefs[PreferenceKeys.WAVEFORM_CACHE_SIZE_MB]
                ?: performanceDefaults.waveformCacheSizeMb,
            preloadTracks = prefs[PreferenceKeys.PRELOAD_TRACKS] ?: performanceDefaults.preloadTracks,
            blurQuality = prefs[PreferenceKeys.BLUR_QUALITY] ?: performanceDefaults.blurQuality,
        )
    }
        .distinctUntilChanged()

    val accessibilityPreferences: Flow<AccessibilityPreferences> = stored.map { prefs ->
        AccessibilityPreferences(
            largeControls = prefs[PreferenceKeys.LARGE_CONTROLS] ?: accessibilityDefaults.largeControls,
            highContrast = prefs[PreferenceKeys.HIGH_CONTRAST] ?: accessibilityDefaults.highContrast,
            textScale = prefs[PreferenceKeys.TEXT_SCALE] ?: accessibilityDefaults.textScale,
            boldText = prefs[PreferenceKeys.BOLD_TEXT] ?: accessibilityDefaults.boldText,
            reduceMotion = prefs[PreferenceKeys.REDUCE_MOTION] ?: accessibilityDefaults.reduceMotion,
        )
    }
        .distinctUntilChanged()

    val playlistPreferences: Flow<PlaylistPreferences> = stored.map { prefs ->
        PlaylistPreferences(
            recentlyPlayedLimit = prefs[PreferenceKeys.RECENTLY_PLAYED_LIMIT] ?: playlistDefaults.recentlyPlayedLimit,
            mostPlayedLimit = prefs[PreferenceKeys.MOST_PLAYED_LIMIT] ?: playlistDefaults.mostPlayedLimit,
            recentlyAddedPeriod = prefs[PreferenceKeys.RECENTLY_ADDED_PERIOD] ?: playlistDefaults.recentlyAddedPeriod,
            sortMode = prefs[PreferenceKeys.PLAYLIST_SORT_MODE] ?: playlistDefaults.sortMode,
            gridView = prefs[PreferenceKeys.PLAYLIST_GRID_VIEW] ?: playlistDefaults.gridView,
            topPeriod = prefs[PreferenceKeys.TOP_PLAYLIST_PERIOD] ?: playlistDefaults.topPeriod,
        )
    }
        .distinctUntilChanged()

    val homePreferences: Flow<HomePreferences> = stored.map { prefs ->
        HomePreferences(
            sectionsOrder = decodeStringList(prefs[PreferenceKeys.HOME_SECTIONS_ORDER]) ?: homeDefaults.sectionsOrder,
            continuePlayback = prefs[PreferenceKeys.HOME_SECTION_CONTINUE_PLAYBACK] ?: homeDefaults.continuePlayback,
            recentlyPlayed = prefs[PreferenceKeys.HOME_SECTION_RECENTLY_PLAYED] ?: homeDefaults.recentlyPlayed,
            mostPlayed = prefs[PreferenceKeys.HOME_SECTION_MOST_PLAYED] ?: homeDefaults.mostPlayed,
            recentlyAdded = prefs[PreferenceKeys.HOME_SECTION_RECENTLY_ADDED] ?: homeDefaults.recentlyAdded,
            favorites = prefs[PreferenceKeys.HOME_SECTION_FAVORITES] ?: homeDefaults.favorites,
            dailyMix = prefs[PreferenceKeys.HOME_SECTION_DAILY_MIX] ?: homeDefaults.dailyMix,
            stats = prefs[PreferenceKeys.HOME_SECTION_STATS] ?: homeDefaults.stats,
            randomTrack = prefs[PreferenceKeys.HOME_SECTION_RANDOM_TRACK] ?: homeDefaults.randomTrack,
            queuePreview = prefs[PreferenceKeys.HOME_SECTION_QUEUE_PREVIEW] ?: homeDefaults.queuePreview,
            wifiTransfer = prefs[PreferenceKeys.HOME_SECTION_WIFI_TRANSFER] ?: homeDefaults.wifiTransfer,
            shuffleAll = prefs[PreferenceKeys.HOME_SECTION_SHUFFLE_ALL] ?: homeDefaults.shuffleAll,
            activityCalendar = prefs[PreferenceKeys.HOME_SECTION_ACTIVITY_CALENDAR] ?: homeDefaults.activityCalendar,
            onThisDay = prefs[PreferenceKeys.HOME_SECTION_ON_THIS_DAY] ?: homeDefaults.onThisDay,
            radio = prefs[PreferenceKeys.HOME_SECTION_RADIO] ?: homeDefaults.radio,
        )
    }
        .distinctUntilChanged()

    val advancedPreferences: Flow<AdvancedPreferences> = stored.map { prefs ->
        AdvancedPreferences(
            developerMode = prefs[PreferenceKeys.DEVELOPER_MODE] ?: advancedDefaults.developerMode,
        )
    }
        .distinctUntilChanged()

    val languagePreferences: Flow<LanguagePreferences> = stored.map { prefs ->
        LanguagePreferences(
            appLanguage = prefs[PreferenceKeys.APP_LANGUAGE] ?: languageDefaults.appLanguage,
        )
    }
        .distinctUntilChanged()

    suspend fun <T> updatePreference(key: Preferences.Key<T>, value: T) {
        dataStore.edit { prefs ->
            if (PreferenceKeys.isSecret(key.name) && value is String) {
                @Suppress("UNCHECKED_CAST")
                prefs[key as Preferences.Key<String>] = credentialCrypto.encrypt(value)
            } else {
                prefs[key] = value
            }
        }
    }

    /**
     * The settings that decide which files the library holds, in one edit so no scan reads half of them.
     * [transform] gets the stored state, so a concurrent edit of the same keys is not overwritten.
     */
    suspend fun updateLibraryScope(transform: (ScannerPreferences) -> ScannerPreferences) {
        dataStore.edit { prefs ->
            val scanner = transform(scannerPreferencesOf(prefs))
            prefs[PreferenceKeys.SCAN_MODE] = scanner.scanMode
            prefs[PreferenceKeys.SCAN_FOLDERS] = encodeStringList(scanner.scanFolders)
            prefs[PreferenceKeys.EXCLUDED_FOLDERS] = encodeStringList(scanner.excludedFolders)
            prefs[PreferenceKeys.SCAN_HIDDEN_FOLDERS] = scanner.scanHiddenFolders
            prefs[PreferenceKeys.HIDDEN_FOLDER_PATTERNS] = encodeStringList(scanner.hiddenFolderPatterns)
            prefs[PreferenceKeys.MIN_TRACK_DURATION] = scanner.minTrackDuration
            prefs[PreferenceKeys.MAX_TRACK_DURATION] = scanner.maxTrackDuration
            prefs[PreferenceKeys.READ_CUE_SHEETS] = scanner.readCueSheets
        }
    }

    /** A renamed folder carried through the scanned and excluded folders in one edit, so no scan reads half of it. */
    suspend fun moveLibraryScopePaths(from: String, to: String) {
        dataStore.edit { prefs ->
            for (key in listOf(PreferenceKeys.SCAN_FOLDERS, PreferenceKeys.EXCLUDED_FOLDERS)) {
                val paths = decodeStringList(prefs[key]) ?: continue
                val moved = movedUnder(paths, from, to)
                if (moved != paths) prefs[key] = encodeStringList(moved)
            }
        }
    }

    /** Rewrites the per-headset button profiles in one edit, so two quick changes cannot drop each other. */
    suspend fun updateHeadsetProfiles(
        transform: (Map<String, HeadsetButtonProfile>) -> Map<String, HeadsetButtonProfile>,
    ) {
        dataStore.edit { prefs ->
            val current = readHeadsetProfiles(prefs[PreferenceKeys.HEADSET_BUTTON_PROFILES]) ?: return@edit
            prefs[PreferenceKeys.HEADSET_BUTTON_PROFILES] = encodeHeadsetProfiles(transform(current))
        }
    }

    /** Encrypted keys are decrypted once per stored value. */
    fun <T> preferenceFlow(key: Preferences.Key<T>, defaultValue: T): Flow<T> =
        stored.map { prefs -> prefs[key] }.distinctUntilChanged()
            .map { value -> value?.let { decrypted(key, it) } ?: defaultValue }
            .distinctUntilChanged()

    suspend fun <T> readPreference(key: Preferences.Key<T>, defaultValue: T): T =
        preferenceFlow(key, defaultValue).first()

    private fun <T> decrypted(key: Preferences.Key<T>, stored: T & Any): T =
        if (PreferenceKeys.isSecret(key.name) && stored is String) {
            @Suppress("UNCHECKED_CAST")
            credentialCrypto.decrypt(stored) as T
        } else {
            stored
        }

    /** Returns [keys] to their defaults and hands back what they held, for [restorePreferences]. */
    suspend fun resetPreferences(keys: Set<Preferences.Key<*>>): Preferences {
        var before: Preferences = emptyPreferences()
        dataStore.edit { prefs ->
            before = prefs.toPreferences()
            prefs.clearKeys(keys)
        }
        return before
    }

    /** Puts [keys] back exactly as [snapshot] had them, unset ones included. */
    suspend fun restorePreferences(keys: Set<Preferences.Key<*>>, snapshot: Preferences) {
        dataStore.edit { prefs -> prefs.copyKeys(keys, snapshot) }
    }

    /** [keep] names the values that are not settings. */
    suspend fun clearAllPreferences(keep: Set<Preferences.Key<*>> = emptySet()) {
        dataStore.edit { prefs ->
            val before = prefs.toPreferences()
            prefs.clear()
            prefs.copyKeys(keep, before)
        }
    }

    private companion object {
        const val TAG = "UserPreferences"
    }
}

internal fun MutablePreferences.clearKeys(keys: Set<Preferences.Key<*>>) {
    keys.forEach { remove(it) }
}

internal fun MutablePreferences.copyKeys(keys: Set<Preferences.Key<*>>, source: Preferences) {
    keys.forEach { copyKey(it, source) }
}

private fun <T> MutablePreferences.copyKey(key: Preferences.Key<T>, source: Preferences) {
    val value = source[key]
    if (value == null) remove(key) else this[key] = value
}

/** [prefs] with every number setting pulled into what the app can write (see [PreferenceKeys.INT_RANGES]). */
internal fun withinRanges(prefs: Preferences): Preferences {
    val outside = PreferenceKeys.INT_RANGES.mapNotNull { (key, range) ->
        prefs[key]?.takeIf { it !in range }?.let { Pair(key, it.coerceIn(range)) }
    }
    if (outside.isEmpty()) return prefs
    return prefs.toMutablePreferences().apply { outside.forEach { (key, value) -> this[key] = value } }
}
