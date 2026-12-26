package dev.loklifay.kitsu.data.datastore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object PreferenceKeys {

    val APP_ICON = stringPreferencesKey("app_icon")

    val THEME_MODE = stringPreferencesKey("theme_mode")
    val AMOLED_MODE = booleanPreferencesKey("amoled_mode")
    val ACCENT_COLOR = stringPreferencesKey("accent_color")
    val CUSTOM_ACCENT_HUE = intPreferencesKey("custom_accent_hue")
    val CUSTOM_ACCENT_CONTRAST = intPreferencesKey("custom_accent_contrast")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val DYNAMIC_COLOR_FROM_ARTWORK = booleanPreferencesKey("dynamic_color_from_artwork")

    val COVER_STYLE = stringPreferencesKey("cover_style")
    val COVER_CORNER_RADIUS = intPreferencesKey("cover_corner_radius")
    val PROGRESS_BAR_STYLE = stringPreferencesKey("progress_bar_style")
    val PROGRESS_BAR_COLOR = stringPreferencesKey("progress_bar_color")
    val SOUND_BAR_DENSITY = intPreferencesKey("sound_bar_density")
    val WAVEFORM_SHAPE = stringPreferencesKey("waveform_shape")
    val DOTS_DENSITY = intPreferencesKey("dots_density")
    val MINI_PLAYER_STYLE = stringPreferencesKey("mini_player_style")
    val VISUALIZER_STYLE = stringPreferencesKey("visualizer_style")
    val VISUALIZER_COLOR = stringPreferencesKey("visualizer_color")
    val VISUALIZER_SENSITIVITY = intPreferencesKey("visualizer_sensitivity")
    val VISUALIZER_SMOOTHNESS = intPreferencesKey("visualizer_smoothness")
    val PLAYER_BLUR_AMOUNT = intPreferencesKey("player_blur_amount")
    val WIDGET_TRANSPARENCY = intPreferencesKey("widget_transparency")
    val WIDGET_THEME = stringPreferencesKey("widget_theme")
    val WIDGET_COLOR_SOURCE = stringPreferencesKey("widget_color_source")
    val WIDGET_LYRICS_TRANSLATION = booleanPreferencesKey("widget_lyrics_translation")
    val PLAYER_BRIGHTNESS = intPreferencesKey("player_brightness")
    val PLAYER_BACKGROUND_STYLE = stringPreferencesKey("player_background_style")
    val PLAYER_BACKGROUND_REACTIVE = booleanPreferencesKey("player_background_reactive")
    val PLAYER_BACKGROUND_SPEED = intPreferencesKey("player_background_speed")

    val LIST_VIEW_MODE = stringPreferencesKey("list_view_mode")
    val GRID_COLUMNS = intPreferencesKey("grid_columns")
    val COVER_SIZE_IN_LIST = intPreferencesKey("cover_size_in_list")
    val SHOW_TRACK_NUMBERS = booleanPreferencesKey("show_track_numbers")
    val SHOW_DURATION = booleanPreferencesKey("show_duration")
    val ALPHABET_BAR_MODE = stringPreferencesKey("alphabet_bar_mode")
    val HIGHLIGHT_PLAYING_TRACK = booleanPreferencesKey("highlight_playing_track")

    /** Names a track by its work and movement in the player, the mini-player, the queue and the AOD. */
    val CLASSICAL_TITLES = booleanPreferencesKey("classical_titles")

    val NAVIGATION_TYPE = stringPreferencesKey("navigation_type")
    val SHOW_NAV_LABELS = booleanPreferencesKey("show_nav_labels")
    val NAV_TAB_HIGHLIGHT = stringPreferencesKey("nav_tab_highlight")
    val MINI_PLAYER_POSITION = stringPreferencesKey("mini_player_position")
    val NAV_TAB_ORDER = stringPreferencesKey("nav_tab_order")

    val FONT_FAMILY = stringPreferencesKey("font_family")
    val UI_SCALE = intPreferencesKey("ui_scale")
    val ANIMATIONS_LEVEL = stringPreferencesKey("animations_level")
    val ALBUMS_GRID_VIEW = booleanPreferencesKey("albums_grid_view")

    /** Each library tab's order, as `LibrarySort.encode()` writes it. */
    val LIBRARY_SORT_TRACKS = stringPreferencesKey("library_sort_tracks")
    val LIBRARY_SORT_ALBUMS = stringPreferencesKey("library_sort_albums")
    val LIBRARY_SORT_ARTISTS = stringPreferencesKey("library_sort_artists")
    val LIBRARY_SORT_FOLDERS = stringPreferencesKey("library_sort_folders")
    val LIBRARY_SORT_GENRES = stringPreferencesKey("library_sort_genres")
    val LIBRARY_SORT_COMPOSERS = stringPreferencesKey("library_sort_composers")

    /** The all-tracks tab cut into runs by artist, album, year or genre; blank lists it whole. */
    val LIBRARY_GROUPING = stringPreferencesKey("library_grouping")
    val FOLDERS_AS_TREE = booleanPreferencesKey("folders_as_tree")

    /** The track menu's tiles, as a JSON array of their ids; blank means the default four. */
    val TRACK_MENU_TILES = stringPreferencesKey("track_menu_tiles")
    val ALWAYS_ON_DISPLAY = booleanPreferencesKey("always_on_display")
    val AOD_STYLE = stringPreferencesKey("aod_style")
    val AOD_AUTO_DELAY = intPreferencesKey("aod_auto_delay")
    val AOD_SHOW_CLOCK = booleanPreferencesKey("aod_show_clock")
    val AOD_SHOW_TRACK = booleanPreferencesKey("aod_show_track")
    val AOD_SHOW_COVER = booleanPreferencesKey("aod_show_cover")
    val AOD_SHOW_PROGRESS = booleanPreferencesKey("aod_show_progress")
    val AOD_SHOW_CONTROLS = booleanPreferencesKey("aod_show_controls")
    val AOD_AMBIENT_BACKGROUND = booleanPreferencesKey("aod_ambient_background")
    val AOD_AMBIENT_BRIGHTNESS = intPreferencesKey("aod_ambient_brightness")
    val AOD_SHOW_VISUALIZER = booleanPreferencesKey("aod_show_visualizer")
    val AOD_BRIGHTNESS = intPreferencesKey("aod_brightness")
    val AOD_ELEMENT_ORDER = stringPreferencesKey("aod_element_order")
    val PLAYER_BAR_ACTIONS = stringPreferencesKey("player_bar_actions")
    val PLAYER_PREVIEW = booleanPreferencesKey("appearance_player_preview")
    val PLAYER_PLAY_BUTTON = stringPreferencesKey("player_play_button")
    val MINI_PLAYER_BUTTONS = stringPreferencesKey("mini_player_buttons")
    val AOD_EXIT_GESTURE = stringPreferencesKey("aod_exit_gesture")
    val AOD_SHOW_DATE = booleanPreferencesKey("aod_show_date")
    val AOD_SHOW_NEXT = booleanPreferencesKey("aod_show_next")

    /** Remembered from the player itself, not set on a settings screen. */
    val PLAYER_SHOW_REMAINING = booleanPreferencesKey("player_show_remaining")
    val AOD_HINT_SHOWN = booleanPreferencesKey("aod_hint_shown")
    val QUEUE_HISTORY_COLLAPSED = booleanPreferencesKey("queue_history_collapsed")
    val SLEEP_TIMER_MODE = stringPreferencesKey("sleep_timer_mode")
    val SLEEP_TIMER_MINUTES = intPreferencesKey("sleep_timer_minutes")
    val SLEEP_TIMER_TRACKS = intPreferencesKey("sleep_timer_tracks")
    val SLEEP_TIMER_FADE_SEC = intPreferencesKey("sleep_timer_fade_sec")

    /** Speed and pitch kept for single tracks, as a JSON object keyed by track id. */
    val TRACK_PLAYBACK_PARAMS = stringPreferencesKey("track_playback_params")

    val CROSSFADE_DURATION = intPreferencesKey("crossfade_duration")
    val CROSSFADE_CURVE = stringPreferencesKey("crossfade_curve")
    val CROSSFADE_MODE = stringPreferencesKey("crossfade_mode")
    val CROSSFADE_SEAMLESS_JOINTS = booleanPreferencesKey("crossfade_seamless_joints")

    // "Pause after each track", stored inverted: renaming the key would drop the values already saved.
    val GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
    val SKIP_SILENCE = stringPreferencesKey("skip_silence")
    val SILENCE_THRESHOLD = intPreferencesKey("silence_threshold")
    val REWIND_INTERVAL = intPreferencesKey("rewind_interval")
    val FORWARD_INTERVAL = intPreferencesKey("forward_interval")
    val SKIP_BUTTONS_SEEK = booleanPreferencesKey("skip_buttons_seek")
    val REMEMBER_POSITION = intPreferencesKey("remember_position_minutes")
    val AUTO_PLAY_SIMILAR = booleanPreferencesKey("auto_play_similar")
    val MULTIPLE_QUEUES = booleanPreferencesKey("multiple_queues")
    val SHUFFLE_ENDLESS = booleanPreferencesKey("shuffle_endless")

    /** Read only as the fallback for [REPLAY_GAIN_MODE]. */
    val VOLUME_NORMALIZATION = stringPreferencesKey("volume_normalization")
    val REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
    val REPLAY_GAIN_PREAMP = intPreferencesKey("replay_gain_preamp")
    val REPLAY_GAIN_UNTAGGED = intPreferencesKey("replay_gain_untagged_db")
    val LOUDNESS_SOURCE = stringPreferencesKey("loudness_source")
    val EXTERNAL_EQUALIZER = booleanPreferencesKey("external_equalizer")
    val PROCESSING_OUTPUT = stringPreferencesKey("processing_output")

    /** The output mode of an output that has no switched-on profile of its own. */
    val OUTPUT_MODE = stringPreferencesKey("output_mode")

    val SCAN_MODE = stringPreferencesKey("scan_mode")
    val SCAN_FOLDERS = stringPreferencesKey("scan_folders")
    val EXCLUDED_FOLDERS = stringPreferencesKey("excluded_folders")
    val AUTO_SCAN = stringPreferencesKey("auto_scan")
    val AUTO_SCAN_MODES = stringPreferencesKey("auto_scan_modes")
    val MIN_TRACK_DURATION = intPreferencesKey("min_track_duration")
    val MAX_TRACK_DURATION = intPreferencesKey("max_track_duration")
    val SCAN_HIDDEN_FOLDERS = booleanPreferencesKey("scan_hidden_folders")
    val HIDDEN_FOLDER_PATTERNS = stringPreferencesKey("hidden_folder_patterns")
    val FOLDERS_AS_ALBUMS = booleanPreferencesKey("folders_as_albums")
    val READ_CUE_SHEETS = booleanPreferencesKey("read_cue_sheets")
    val AUTO_FETCH_ALBUM_ART = booleanPreferencesKey("auto_fetch_album_art")
    val ALBUM_ART_SOURCES = stringPreferencesKey("album_art_sources")

    val PAUSE_ON_DISCONNECT = booleanPreferencesKey("pause_on_disconnect")
    val RESUME_ON_CONNECT = stringPreferencesKey("resume_on_connect")
    val RESUME_DELAY = intPreferencesKey("resume_delay")
    val BLUETOOTH_AUDIO_DELAY = intPreferencesKey("bluetooth_audio_delay")
    val DOUBLE_TAP_ACTION = stringPreferencesKey("headset_double_tap")
    val TRIPLE_TAP_ACTION = stringPreferencesKey("headset_triple_tap")
    val LONG_PRESS_ACTION = stringPreferencesKey("headset_long_press")
    val EXPERIMENTAL_BUTTON_MODE = booleanPreferencesKey("experimental_button_mode")
    val EXPERIMENTAL_CLICK_WINDOW = intPreferencesKey("experimental_click_window")
    val HEADSET_BUTTON_KEYS = stringPreferencesKey("headset_button_keys")
    val HEADSET_LONG_PRESS_MS = intPreferencesKey("headset_long_press_ms")
    val HEADSET_BUTTON_PROFILES = stringPreferencesKey("headset_button_profiles")

    val NOTIFICATION_STYLE = stringPreferencesKey("notification_style")
    val NOTIFICATION_BG_COLOR = stringPreferencesKey("notification_bg_color")
    val NOTIFICATION_PRIORITY = stringPreferencesKey("notification_priority")
    val NOTIFICATION_BUTTONS = stringPreferencesKey("notification_buttons")

    val PRIVATE_MODE = booleanPreferencesKey("private_mode")
    val SAVE_HISTORY = booleanPreferencesKey("save_history")
    val SAVE_STATISTICS = booleanPreferencesKey("save_statistics")
    val SECURE_MODE = booleanPreferencesKey("secure_mode")
    val HIDE_FROM_RECENTS = booleanPreferencesKey("hide_from_recents")
    val AUTO_CLEAR_HISTORY = stringPreferencesKey("auto_clear_history")

    val STARTUP_SCREEN = stringPreferencesKey("startup_screen")
    val AUTO_PLAY_ON_STARTUP = booleanPreferencesKey("auto_play_on_startup")
    val STARTUP_DELAY = intPreferencesKey("startup_delay")
    val ON_PHONE_CALL = stringPreferencesKey("on_phone_call")
    val ON_NOTIFICATION = stringPreferencesKey("on_notification")
    val RESUME_AFTER_INTERRUPTION = booleanPreferencesKey("resume_after_interruption")
    val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")

    /** Comma-joined `ToastCategory` keys the user silenced; errors have no key and always show. */
    val MUTED_TOASTS = stringPreferencesKey("muted_toasts")

    /** Legacy key; read as the fallback while [SHAKE_ACTION] is absent. */
    val SHAKE_TO_SKIP = booleanPreferencesKey("shake_to_skip")

    /** Legacy key; read as the fallback while [FLIP_ACTION] is absent. */
    val FLIP_TO_PAUSE = booleanPreferencesKey("flip_to_pause")
    val SHAKE_ACTION = stringPreferencesKey("shake_action")
    val FLIP_ACTION = stringPreferencesKey("flip_action")
    val SWIPE_LEFT_ACTION = stringPreferencesKey("swipe_left_action")
    val SWIPE_RIGHT_ACTION = stringPreferencesKey("swipe_right_action")
    val DOUBLE_TAP_LEFT_ACTION = stringPreferencesKey("double_tap_left_action")
    val DOUBLE_TAP_RIGHT_ACTION = stringPreferencesKey("double_tap_right_action")
    val KEEP_SCREEN_ON = stringPreferencesKey("keep_screen_on")
    val PIP_MODE_ENABLED = booleanPreferencesKey("pip_mode_enabled")
    val LAST_USED_SCREEN = stringPreferencesKey("last_used_screen")

    val LISTENBRAINZ_ENABLED = booleanPreferencesKey("listenbrainz_enabled")
    val LISTENBRAINZ_TOKEN = stringPreferencesKey("listenbrainz_token")
    val ANDROID_AUTO_ENABLED = booleanPreferencesKey("android_auto_enabled")
    val ANDROID_AUTO_SHOW_COVERS = booleanPreferencesKey("android_auto_show_covers")
    val MUSICBRAINZ_ENABLED = booleanPreferencesKey("musicbrainz_enabled")
    val LYRICS_PREFETCH = stringPreferencesKey("lyrics_prefetch")
    val LYRICS_SAVE_LRC = booleanPreferencesKey("lyrics_save_lrc")
    val LYRICS_TEXT_SIZE = intPreferencesKey("lyrics_text_size")
    val LYRICS_ALIGNMENT = stringPreferencesKey("lyrics_alignment")
    val LYRICS_SHOW_TRANSLATION = booleanPreferencesKey("lyrics_show_translation")
    val LYRICS_ROMANIZE = booleanPreferencesKey("lyrics_romanize")

    val ENERGY_SAVING_MODE = stringPreferencesKey("energy_saving_mode")
    val ENERGY_SAVING_THRESHOLD = intPreferencesKey("energy_saving_threshold")
    val COVER_CACHE_MODE = stringPreferencesKey("cover_cache_mode")
    val WAVEFORM_CACHE_SIZE_MB = intPreferencesKey("waveform_cache_size_mb")
    val PRELOAD_TRACKS = intPreferencesKey("preload_tracks")
    val BLUR_QUALITY = stringPreferencesKey("blur_quality")

    val LARGE_CONTROLS = booleanPreferencesKey("large_controls")
    val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
    val TEXT_SCALE = intPreferencesKey("text_scale")
    val BOLD_TEXT = booleanPreferencesKey("bold_text")
    val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")

    val RECENTLY_PLAYED_LIMIT = intPreferencesKey("recently_played_limit")
    val MOST_PLAYED_LIMIT = intPreferencesKey("most_played_limit")
    val RECENTLY_ADDED_PERIOD = stringPreferencesKey("recently_added_period")
    val PLAYLIST_SORT_MODE = stringPreferencesKey("playlist_sort_mode")
    val PLAYLIST_GRID_VIEW = booleanPreferencesKey("playlist_grid_view")

    /** A `StatsPeriod` name: the stretch the "top of the period" system playlist ranks. */
    val TOP_PLAYLIST_PERIOD = stringPreferencesKey("top_playlist_period")

    val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
    val REPEAT_MODE = intPreferencesKey("repeat_mode")

    /** Which of the stored queues is loaded into the player; 0 until the first one exists. */
    val ACTIVE_QUEUE_ID = longPreferencesKey("active_queue_id")

    val HOME_SECTIONS_ORDER = stringPreferencesKey("home_sections_order")
    val HOME_SECTION_CONTINUE_PLAYBACK = booleanPreferencesKey("home_section_continue_playback")
    val HOME_SECTION_RECENTLY_PLAYED = booleanPreferencesKey("home_section_recently_played")
    val HOME_SECTION_MOST_PLAYED = booleanPreferencesKey("home_section_most_played")
    val HOME_SECTION_RECENTLY_ADDED = booleanPreferencesKey("home_section_recently_added")
    val HOME_SECTION_FAVORITES = booleanPreferencesKey("home_section_favorites")
    val HOME_SECTION_DAILY_MIX = booleanPreferencesKey("home_section_daily_mix")
    val HOME_SECTION_STATS = booleanPreferencesKey("home_section_stats")
    val HOME_SECTION_RANDOM_TRACK = booleanPreferencesKey("home_section_random_track")
    val HOME_SECTION_QUEUE_PREVIEW = booleanPreferencesKey("home_section_queue_preview")
    val HOME_SECTION_WIFI_TRANSFER = booleanPreferencesKey("home_section_wifi_transfer")
    val HOME_SECTION_SHUFFLE_ALL = booleanPreferencesKey("home_section_shuffle_all")
    val HOME_SECTION_ACTIVITY_CALENDAR = booleanPreferencesKey("home_section_activity_calendar")
    val HOME_SECTION_ON_THIS_DAY = booleanPreferencesKey("home_section_on_this_day")
    val HOME_SECTION_RADIO = booleanPreferencesKey("home_section_radio")

    val DEVELOPER_MODE = booleanPreferencesKey("developer_mode")

    // Optional PIN for the Wi-Fi transfer server; blank leaves it open.
    val WIFI_TRANSFER_PIN = stringPreferencesKey("wifi_transfer_pin")
    val WIFI_FULL_ACCESS = booleanPreferencesKey("wifi_full_access")
    val WIFI_FOLDER_EDITS = booleanPreferencesKey("wifi_folder_edits")
    val WIFI_API = booleanPreferencesKey("wifi_api")

    val APP_LANGUAGE = stringPreferencesKey("app_language")

    /** Which audio engines this phone promised and then refused to build, as `fingerprint|uuid,uuid`. */
    val REFUSED_AUDIO_EFFECTS = stringPreferencesKey("refused_audio_effects")

    /** Set once the library's folder-named albums have been checked against the files' own tags. */
    val FOLDER_NAMED_ALBUMS_CHECKED = booleanPreferencesKey("folder_named_albums_checked")

    /** Set once the library's whole FLAC files have been checked for a cue sheet inside. */
    val EMBEDDED_CUE_SHEETS_CHECKED = booleanPreferencesKey("embedded_cue_sheets_checked")

    /** The first-run setup on this install: absent until decided, then `OnboardingState`'s key. */
    val ONBOARDING_STATE = stringPreferencesKey("onboarding_state")

    val UPDATE_AUTO_CHECK = booleanPreferencesKey("update_auto_check")

    /** Epoch millis of the last successful check. */
    val UPDATE_LAST_CHECK = longPreferencesKey("update_last_check")

    /** An `AppRelease` as JSON, or empty. */
    val UPDATE_FOUND = stringPreferencesKey("update_found")

    /** Both hold a version code. */
    val UPDATE_DISMISSED = intPreferencesKey("update_dismissed")
    val UPDATE_ANNOUNCED = intPreferencesKey("update_announced")

    /** Per-device findings, not settings: carried over by a backup they would hide a slider the new phone has. */
    private val DEVICE_FACTS: Set<String> =
        setOf(
            REFUSED_AUDIO_EFFECTS.name,
            FOLDER_NAMED_ALBUMS_CHECKED.name,
            EMBEDDED_CUE_SHEETS_CHECKED.name,
            ONBOARDING_STATE.name,
            UPDATE_LAST_CHECK.name,
            UPDATE_FOUND.name,
            UPDATE_DISMISSED.name,
            UPDATE_ANNOUNCED.name,
        )

    fun isDeviceFact(keyName: String): Boolean = keyName in DEVICE_FACTS

    /**
     * What "Reset appearance" returns to defaults.
     * The app icon, the language, the home sections and [ALBUMS_GRID_VIEW] stay.
     */
    val APPEARANCE_RESET: Set<Preferences.Key<*>> = setOf(
        THEME_MODE, AMOLED_MODE, ACCENT_COLOR, CUSTOM_ACCENT_HUE, CUSTOM_ACCENT_CONTRAST,
        DYNAMIC_COLOR, DYNAMIC_COLOR_FROM_ARTWORK,
        COVER_STYLE, COVER_CORNER_RADIUS, PROGRESS_BAR_STYLE, PROGRESS_BAR_COLOR, SOUND_BAR_DENSITY,
        WAVEFORM_SHAPE, DOTS_DENSITY, MINI_PLAYER_STYLE, VISUALIZER_STYLE, VISUALIZER_COLOR,
        VISUALIZER_SENSITIVITY, VISUALIZER_SMOOTHNESS, PLAYER_BLUR_AMOUNT, WIDGET_TRANSPARENCY,
        WIDGET_THEME, WIDGET_COLOR_SOURCE, WIDGET_LYRICS_TRANSLATION,
        PLAYER_BRIGHTNESS, PLAYER_BACKGROUND_STYLE, PLAYER_BACKGROUND_REACTIVE, PLAYER_BACKGROUND_SPEED,
        PLAYER_BAR_ACTIONS, PLAYER_PREVIEW, TRACK_MENU_TILES,
        LIST_VIEW_MODE, GRID_COLUMNS, COVER_SIZE_IN_LIST, SHOW_TRACK_NUMBERS, SHOW_DURATION, ALPHABET_BAR_MODE,
        HIGHLIGHT_PLAYING_TRACK, CLASSICAL_TITLES,
        NAVIGATION_TYPE, SHOW_NAV_LABELS, NAV_TAB_HIGHLIGHT, MINI_PLAYER_POSITION, NAV_TAB_ORDER,
        FONT_FAMILY, UI_SCALE, ANIMATIONS_LEVEL, REDUCE_MOTION,
        ALWAYS_ON_DISPLAY, AOD_STYLE, AOD_AUTO_DELAY, AOD_SHOW_CLOCK, AOD_SHOW_TRACK, AOD_SHOW_COVER,
        AOD_SHOW_PROGRESS, AOD_SHOW_CONTROLS, AOD_SHOW_VISUALIZER, AOD_AMBIENT_BACKGROUND, AOD_AMBIENT_BRIGHTNESS,
        AOD_BRIGHTNESS, AOD_ELEMENT_ORDER, AOD_EXIT_GESTURE, AOD_SHOW_DATE, AOD_SHOW_NEXT, PLAYER_PLAY_BUTTON,
        MINI_PLAYER_BUTTONS,
    )

    /** The values the app can write per number setting; others are refused on import and clamped on read. */
    val INT_RANGES: Map<Preferences.Key<Int>, IntRange> = mapOf(
        CUSTOM_ACCENT_HUE to 0..360,
        CUSTOM_ACCENT_CONTRAST to 10..100,
        COVER_CORNER_RADIUS to 0..64,
        SOUND_BAR_DENSITY to 0..100,
        DOTS_DENSITY to 0..100,
        VISUALIZER_SENSITIVITY to 10..100,
        VISUALIZER_SMOOTHNESS to 0..95,
        PLAYER_BLUR_AMOUNT to 0..100,
        WIDGET_TRANSPARENCY to 0..100,
        PLAYER_BRIGHTNESS to 0..100,
        PLAYER_BACKGROUND_SPEED to 25..200,
        GRID_COLUMNS to 0..4,
        COVER_SIZE_IN_LIST to 32..96,
        UI_SCALE to 85..130,
        AOD_AUTO_DELAY to 0..120,
        AOD_AMBIENT_BRIGHTNESS to 5..50,
        AOD_BRIGHTNESS to 1..30,
        SLEEP_TIMER_MINUTES to 0..779,
        SLEEP_TIMER_TRACKS to 1..99,
        SLEEP_TIMER_FADE_SEC to 0..60,
        CROSSFADE_DURATION to 0..12,
        SILENCE_THRESHOLD to -60..-40,
        REWIND_INTERVAL to 1..60,
        FORWARD_INTERVAL to 1..60,
        REMEMBER_POSITION to -1..60,
        REPLAY_GAIN_PREAMP to -12..12,
        REPLAY_GAIN_UNTAGGED to -15..0,
        MIN_TRACK_DURATION to 0..600,
        MAX_TRACK_DURATION to 0..180,
        RESUME_DELAY to 0..2000,
        BLUETOOTH_AUDIO_DELAY to -500..500,
        EXPERIMENTAL_CLICK_WINDOW to 150..1000,
        HEADSET_LONG_PRESS_MS to 300..1500,
        STARTUP_DELAY to 0..10,
        LYRICS_TEXT_SIZE to 70..160,
        ENERGY_SAVING_THRESHOLD to 5..50,
        WAVEFORM_CACHE_SIZE_MB to 10..250,
        PRELOAD_TRACKS to 0..3,
        TEXT_SCALE to 80..150,
        RECENTLY_PLAYED_LIMIT to 0..1000,
        MOST_PLAYED_LIMIT to 0..1000,
        REPEAT_MODE to 0..2,
    )

    private val INT_RANGES_BY_NAME: Map<String, IntRange> = INT_RANGES.mapKeys { it.key.name }

    fun isInRange(keyName: String, value: Int): Boolean = INT_RANGES_BY_NAME[keyName]?.contains(value) ?: true

    /** Encrypted at rest and never exported: a Keystore ciphertext is useless on another device. */
    private val SECRETS: Set<String> = setOf(LISTENBRAINZ_TOKEN.name, WIFI_TRANSFER_PIN.name)

    fun isSecret(keyName: String): Boolean = keyName in SECRETS

    /**
     * Keyed by row ids, which mean nothing on another device: the library half of a `.ks` carries
     * them by portable identity instead (`LibraryStateBackup`).
     */
    private val ROW_KEYED: Set<String> = setOf(TRACK_PLAYBACK_PARAMS.name, ACTIVE_QUEUE_ID.name)

    fun isRowKeyed(keyName: String): Boolean = keyName in ROW_KEYED

    /** Settings that decide which files the library holds. The next scan deletes the tracks these leave out. */
    private val LIBRARY_SCOPE: Set<String> = setOf(
        SCAN_MODE.name,
        SCAN_FOLDERS.name,
        EXCLUDED_FOLDERS.name,
        SCAN_HIDDEN_FOLDERS.name,
        HIDDEN_FOLDER_PATTERNS.name,
        MIN_TRACK_DURATION.name,
        MAX_TRACK_DURATION.name,
        READ_CUE_SHEETS.name,
    )

    fun isLibraryScope(keyName: String): Boolean = keyName in LIBRARY_SCOPE

    /**
     * Every key by its stored name, listed by hand: R8 may strip the fields a reflective walk of this
     * object would look for.
     */
    val BY_NAME: Map<String, TypedPreferenceKey<*>> = listOf(
        APP_ICON.typed(),
        THEME_MODE.typed(),
        AMOLED_MODE.typed(),
        ACCENT_COLOR.typed(),
        CUSTOM_ACCENT_HUE.typed(),
        CUSTOM_ACCENT_CONTRAST.typed(),
        DYNAMIC_COLOR.typed(),
        DYNAMIC_COLOR_FROM_ARTWORK.typed(),
        COVER_STYLE.typed(),
        COVER_CORNER_RADIUS.typed(),
        PROGRESS_BAR_STYLE.typed(),
        PROGRESS_BAR_COLOR.typed(),
        SOUND_BAR_DENSITY.typed(),
        WAVEFORM_SHAPE.typed(),
        DOTS_DENSITY.typed(),
        MINI_PLAYER_STYLE.typed(),
        VISUALIZER_STYLE.typed(),
        VISUALIZER_COLOR.typed(),
        VISUALIZER_SENSITIVITY.typed(),
        VISUALIZER_SMOOTHNESS.typed(),
        PLAYER_BLUR_AMOUNT.typed(),
        WIDGET_TRANSPARENCY.typed(),
        WIDGET_THEME.typed(),
        WIDGET_COLOR_SOURCE.typed(),
        WIDGET_LYRICS_TRANSLATION.typed(),
        PLAYER_BRIGHTNESS.typed(),
        PLAYER_BACKGROUND_STYLE.typed(),
        PLAYER_BACKGROUND_REACTIVE.typed(),
        PLAYER_BACKGROUND_SPEED.typed(),
        LIST_VIEW_MODE.typed(),
        GRID_COLUMNS.typed(),
        COVER_SIZE_IN_LIST.typed(),
        SHOW_TRACK_NUMBERS.typed(),
        SHOW_DURATION.typed(),
        ALPHABET_BAR_MODE.typed(),
        HIGHLIGHT_PLAYING_TRACK.typed(),
        CLASSICAL_TITLES.typed(),
        NAVIGATION_TYPE.typed(),
        SHOW_NAV_LABELS.typed(),
        NAV_TAB_HIGHLIGHT.typed(),
        MINI_PLAYER_POSITION.typed(),
        NAV_TAB_ORDER.typed(),
        FONT_FAMILY.typed(),
        UI_SCALE.typed(),
        ANIMATIONS_LEVEL.typed(),
        ALBUMS_GRID_VIEW.typed(),
        LIBRARY_SORT_TRACKS.typed(),
        LIBRARY_SORT_ALBUMS.typed(),
        LIBRARY_SORT_ARTISTS.typed(),
        LIBRARY_SORT_FOLDERS.typed(),
        LIBRARY_SORT_GENRES.typed(),
        LIBRARY_SORT_COMPOSERS.typed(),
        LIBRARY_GROUPING.typed(),
        FOLDERS_AS_TREE.typed(),
        TRACK_MENU_TILES.typed(),
        ALWAYS_ON_DISPLAY.typed(),
        AOD_STYLE.typed(),
        AOD_AUTO_DELAY.typed(),
        AOD_SHOW_CLOCK.typed(),
        AOD_SHOW_TRACK.typed(),
        AOD_SHOW_COVER.typed(),
        AOD_SHOW_PROGRESS.typed(),
        AOD_SHOW_CONTROLS.typed(),
        AOD_SHOW_VISUALIZER.typed(),
        AOD_AMBIENT_BACKGROUND.typed(),
        AOD_AMBIENT_BRIGHTNESS.typed(),
        AOD_BRIGHTNESS.typed(),
        AOD_ELEMENT_ORDER.typed(),
        PLAYER_BAR_ACTIONS.typed(),
        PLAYER_PREVIEW.typed(),
        PLAYER_PLAY_BUTTON.typed(),
        MINI_PLAYER_BUTTONS.typed(),
        AOD_EXIT_GESTURE.typed(),
        AOD_SHOW_DATE.typed(),
        AOD_SHOW_NEXT.typed(),
        PLAYER_SHOW_REMAINING.typed(),
        AOD_HINT_SHOWN.typed(),
        QUEUE_HISTORY_COLLAPSED.typed(),
        SLEEP_TIMER_MODE.typed(),
        SLEEP_TIMER_MINUTES.typed(),
        SLEEP_TIMER_TRACKS.typed(),
        SLEEP_TIMER_FADE_SEC.typed(),
        TRACK_PLAYBACK_PARAMS.typed(),
        CROSSFADE_DURATION.typed(),
        CROSSFADE_CURVE.typed(),
        CROSSFADE_MODE.typed(),
        CROSSFADE_SEAMLESS_JOINTS.typed(),
        GAPLESS_PLAYBACK.typed(),
        SKIP_SILENCE.typed(),
        SILENCE_THRESHOLD.typed(),
        REWIND_INTERVAL.typed(),
        FORWARD_INTERVAL.typed(),
        SKIP_BUTTONS_SEEK.typed(),
        REMEMBER_POSITION.typed(),
        AUTO_PLAY_SIMILAR.typed(),
        MULTIPLE_QUEUES.typed(),
        SHUFFLE_ENDLESS.typed(),
        VOLUME_NORMALIZATION.typed(),
        REPLAY_GAIN_MODE.typed(),
        REPLAY_GAIN_PREAMP.typed(),
        REPLAY_GAIN_UNTAGGED.typed(),
        LOUDNESS_SOURCE.typed(),
        EXTERNAL_EQUALIZER.typed(),
        PROCESSING_OUTPUT.typed(),
        OUTPUT_MODE.typed(),
        SCAN_MODE.typed(),
        SCAN_FOLDERS.typed(),
        EXCLUDED_FOLDERS.typed(),
        AUTO_SCAN.typed(),
        AUTO_SCAN_MODES.typed(),
        MIN_TRACK_DURATION.typed(),
        MAX_TRACK_DURATION.typed(),
        SCAN_HIDDEN_FOLDERS.typed(),
        HIDDEN_FOLDER_PATTERNS.typed(),
        FOLDERS_AS_ALBUMS.typed(),
        READ_CUE_SHEETS.typed(),
        AUTO_FETCH_ALBUM_ART.typed(),
        ALBUM_ART_SOURCES.typed(),
        PAUSE_ON_DISCONNECT.typed(),
        RESUME_ON_CONNECT.typed(),
        RESUME_DELAY.typed(),
        BLUETOOTH_AUDIO_DELAY.typed(),
        DOUBLE_TAP_ACTION.typed(),
        TRIPLE_TAP_ACTION.typed(),
        LONG_PRESS_ACTION.typed(),
        EXPERIMENTAL_BUTTON_MODE.typed(),
        EXPERIMENTAL_CLICK_WINDOW.typed(),
        HEADSET_BUTTON_KEYS.typed(),
        HEADSET_LONG_PRESS_MS.typed(),
        HEADSET_BUTTON_PROFILES.typed(),
        NOTIFICATION_STYLE.typed(),
        NOTIFICATION_BG_COLOR.typed(),
        NOTIFICATION_PRIORITY.typed(),
        NOTIFICATION_BUTTONS.typed(),
        PRIVATE_MODE.typed(),
        SAVE_HISTORY.typed(),
        SAVE_STATISTICS.typed(),
        SECURE_MODE.typed(),
        HIDE_FROM_RECENTS.typed(),
        AUTO_CLEAR_HISTORY.typed(),
        STARTUP_SCREEN.typed(),
        AUTO_PLAY_ON_STARTUP.typed(),
        STARTUP_DELAY.typed(),
        ON_PHONE_CALL.typed(),
        ON_NOTIFICATION.typed(),
        RESUME_AFTER_INTERRUPTION.typed(),
        HAPTIC_FEEDBACK.typed(),
        MUTED_TOASTS.typed(),
        SHAKE_TO_SKIP.typed(),
        FLIP_TO_PAUSE.typed(),
        SHAKE_ACTION.typed(),
        FLIP_ACTION.typed(),
        SWIPE_LEFT_ACTION.typed(),
        SWIPE_RIGHT_ACTION.typed(),
        DOUBLE_TAP_LEFT_ACTION.typed(),
        DOUBLE_TAP_RIGHT_ACTION.typed(),
        KEEP_SCREEN_ON.typed(),
        PIP_MODE_ENABLED.typed(),
        LAST_USED_SCREEN.typed(),
        LISTENBRAINZ_ENABLED.typed(),
        LISTENBRAINZ_TOKEN.typed(),
        ANDROID_AUTO_ENABLED.typed(),
        ANDROID_AUTO_SHOW_COVERS.typed(),
        MUSICBRAINZ_ENABLED.typed(),
        LYRICS_PREFETCH.typed(),
        LYRICS_SAVE_LRC.typed(),
        LYRICS_TEXT_SIZE.typed(),
        LYRICS_ALIGNMENT.typed(),
        LYRICS_SHOW_TRANSLATION.typed(),
        LYRICS_ROMANIZE.typed(),
        ENERGY_SAVING_MODE.typed(),
        ENERGY_SAVING_THRESHOLD.typed(),
        COVER_CACHE_MODE.typed(),
        WAVEFORM_CACHE_SIZE_MB.typed(),
        PRELOAD_TRACKS.typed(),
        BLUR_QUALITY.typed(),
        LARGE_CONTROLS.typed(),
        HIGH_CONTRAST.typed(),
        TEXT_SCALE.typed(),
        BOLD_TEXT.typed(),
        REDUCE_MOTION.typed(),
        RECENTLY_PLAYED_LIMIT.typed(),
        MOST_PLAYED_LIMIT.typed(),
        RECENTLY_ADDED_PERIOD.typed(),
        PLAYLIST_SORT_MODE.typed(),
        PLAYLIST_GRID_VIEW.typed(),
        TOP_PLAYLIST_PERIOD.typed(),
        SHUFFLE_ENABLED.typed(),
        REPEAT_MODE.typed(),
        ACTIVE_QUEUE_ID.typed(),
        HOME_SECTIONS_ORDER.typed(),
        HOME_SECTION_CONTINUE_PLAYBACK.typed(),
        HOME_SECTION_RECENTLY_PLAYED.typed(),
        HOME_SECTION_MOST_PLAYED.typed(),
        HOME_SECTION_RECENTLY_ADDED.typed(),
        HOME_SECTION_FAVORITES.typed(),
        HOME_SECTION_DAILY_MIX.typed(),
        HOME_SECTION_STATS.typed(),
        HOME_SECTION_RANDOM_TRACK.typed(),
        HOME_SECTION_QUEUE_PREVIEW.typed(),
        HOME_SECTION_WIFI_TRANSFER.typed(),
        HOME_SECTION_SHUFFLE_ALL.typed(),
        HOME_SECTION_ACTIVITY_CALENDAR.typed(),
        HOME_SECTION_ON_THIS_DAY.typed(),
        HOME_SECTION_RADIO.typed(),
        DEVELOPER_MODE.typed(),
        WIFI_TRANSFER_PIN.typed(),
        WIFI_FULL_ACCESS.typed(),
        WIFI_FOLDER_EDITS.typed(),
        WIFI_API.typed(),
        APP_LANGUAGE.typed(),
        UPDATE_AUTO_CHECK.typed(),
    ).associateBy { it.key.name }
}

/** A key with the type of its value, which [Preferences.Key] erases: a restore checks values against it. */
class TypedPreferenceKey<T : Any>(val key: Preferences.Key<T>, val type: Class<T>) {

    /** [text] as this key's value, or null when it is not one. */
    fun parse(text: String): T? {
        val value: Any? = when (type) {
            Boolean::class.javaObjectType -> text.toBooleanStrictOrNull()
            Int::class.javaObjectType -> text.toIntOrNull()?.takeIf { PreferenceKeys.isInRange(key.name, it) }
            Long::class.javaObjectType -> text.toLongOrNull()
            Float::class.javaObjectType -> text.toFloatOrNull()?.takeIf { it.isFinite() }
            String::class.javaObjectType -> text
            else -> null
        }
        return value?.let(type::cast)
    }

    fun write(prefs: MutablePreferences, value: T) {
        prefs[key] = value
    }
}

private inline fun <reified T : Any> Preferences.Key<T>.typed() = TypedPreferenceKey(this, T::class.javaObjectType)
