package dev.loklifay.kitsu.util

object Constants {
    const val DATABASE_NAME = "kitsu_database"
    const val DATASTORE_NAME = "kitsu_preferences"

    const val MIN_TRACK_DURATION_MS = 10_000L

    /** Only containers Media3 can extract; AIFF, WMA, APE and bare ALAC rows would fail on tap. */
    val SUPPORTED_EXTENSIONS = setOf(
        "mp3",
        "flac",
        "m4a",
        "aac",
        "ogg",
        "opus",
        "wav",
    )
    const val SCAN_NOTIFICATION_CHANNEL_ID = "kitsu_scan"
    const val SCAN_NOTIFICATION_ID = 1002
    const val SCAN_WORKER_TAG = "media_scan_worker"
    const val PERIODIC_SCAN_WORKER_TAG = "periodic_scan_worker"
    const val DUPLICATE_DURATION_TOLERANCE_MS = 2_000L

    const val SEEK_BACK_INCREMENT_MS = 10_000L
    const val SEEK_FORWARD_INCREMENT_MS = 10_000L

    const val ARTWORK_STORE_DIR = "track_covers"
    const val WAVEFORM_CACHE_DIR = "waveform_cache"
    const val WAVEFORM_BAR_COUNT = 200

    const val MEDIA_SESSION_TAG = "KitsuMediaSession"
    const val NOTIFICATION_CHANNEL_ID = "kitsu_playback"
    const val NOTIFICATION_ID = 1001

    const val CUSTOM_ACTION_TOGGLE_FAVORITE = "dev.loklifay.kitsu.TOGGLE_FAVORITE"
    const val CUSTOM_ACTION_STOP = "dev.loklifay.kitsu.STOP"
    const val CUSTOM_ACTION_DISMISS = "dev.loklifay.kitsu.DISMISS"
    const val CUSTOM_ACTION_SET_SHUFFLE_ORDER = "dev.loklifay.kitsu.SET_SHUFFLE_ORDER"
    const val CUSTOM_ACTION_CAST_FORMAT_WARNING = "dev.loklifay.kitsu.CAST_FORMAT_WARNING"
    const val CUSTOM_ACTION_SWITCH_QUEUE = "dev.loklifay.kitsu.SWITCH_QUEUE"
    const val CUSTOM_ACTION_PLAY_NEXT = "dev.loklifay.kitsu.PLAY_NEXT"
    const val CUSTOM_ACTION_PREVIEW_CROSSFADE = "dev.loklifay.kitsu.PREVIEW_CROSSFADE"
    const val CUSTOM_ACTION_QUEUE_SOURCE = "dev.loklifay.kitsu.QUEUE_SOURCE"
    const val CUSTOM_ACTION_ADD_QUEUE_SOURCE = "dev.loklifay.kitsu.ADD_QUEUE_SOURCE"
    const val CUSTOM_ACTION_RESTORE_ENTRIES = "dev.loklifay.kitsu.RESTORE_ENTRIES"
    const val CUSTOM_ACTION_RESTORE_QUEUE = "dev.loklifay.kitsu.RESTORE_QUEUE"

    const val WIDGET_PREFS_NAME = "kitsu_widget_prefs"
    const val WIDGET_KEY_TRACK_TITLE = "widget_track_title"
    const val WIDGET_KEY_TRACK_ARTIST = "widget_track_artist"
    const val WIDGET_KEY_TRACK_ALBUM = "widget_track_album"
    const val WIDGET_KEY_ARTWORK_URI = "widget_artwork_uri"
    const val WIDGET_KEY_IS_PLAYING = "widget_is_playing"
    const val WIDGET_KEY_POSITION_MS = "widget_position_ms"
    const val WIDGET_KEY_DURATION_MS = "widget_duration_ms"
    const val WIDGET_KEY_SHUFFLE_ENABLED = "widget_shuffle_enabled"
    const val WIDGET_KEY_REPEAT_MODE = "widget_repeat_mode"
    const val WIDGET_KEY_IS_FAVORITE = "widget_is_favorite"
    const val WIDGET_KEY_TRACK_ID = "widget_track_id"
    const val WIDGET_KEY_LYRIC_LINE = "widget_lyric_line"
    const val WIDGET_KEY_LYRIC_NEXT_LINE = "widget_lyric_next_line"
    const val WIDGET_KEY_BACKGROUND_TRANSPARENCY = "widget_background_transparency"

    const val WIDGET_ACTION_PLAY_PAUSE = "dev.loklifay.kitsu.widget.PLAY_PAUSE"
    const val WIDGET_ACTION_NEXT = "dev.loklifay.kitsu.widget.NEXT"
    const val WIDGET_ACTION_PREVIOUS = "dev.loklifay.kitsu.widget.PREVIOUS"
    const val WIDGET_ACTION_TOGGLE_SHUFFLE = "dev.loklifay.kitsu.widget.TOGGLE_SHUFFLE"
    const val WIDGET_ACTION_CYCLE_REPEAT = "dev.loklifay.kitsu.widget.CYCLE_REPEAT"
    const val WIDGET_ACTION_TOGGLE_FAVORITE = "dev.loklifay.kitsu.widget.TOGGLE_FAVORITE"
    const val WIDGET_ACTION_OPEN_PLAYER = "dev.loklifay.kitsu.widget.OPEN_PLAYER"
    const val WIDGET_ACTION_OPEN_QUEUE = "dev.loklifay.kitsu.widget.OPEN_QUEUE"

    const val EXTRA_TRACK_ID = "track_id"
    const val EXTRA_FILE_PATH = "file_path"
    const val EXTRA_MIME_TYPE = "mime_type"
    const val EXTRA_IS_FAVORITE = "is_favorite"
    const val EXTRA_FOLDER_ID = "folder_id"
    const val EXTRA_ALBUM_ID = "album_id"
    const val EXTRA_ARTIST_UNKNOWN = "artist_unknown"
    const val EXTRA_CUE_TRACK = "cue_track"
    const val EXTRA_CUE_START_US = "cue_start_us"
    const val EXTRA_CUE_END_US = "cue_end_us"
    const val EXTRA_CUE_SHEET = "cue_sheet"
    const val EXTRA_WORK = "work"
    const val EXTRA_MOVEMENT = "movement"
    const val EXTRA_MOVEMENT_NUMBER = "movement_number"
    const val EXTRA_MOVEMENT_COUNT = "movement_count"
    const val EXTRA_SHUFFLE_ORDER = "shuffle_order"
    const val EXTRA_SOURCE_POSITION = "source_position"
    const val EXTRA_SOURCE_GENERATION = "source_generation"
    const val EXTRA_QUEUE_ID = "queue_id"
    const val EXTRA_MEDIA_ITEMS = "media_items"
    const val EXTRA_PLAY_NEXT = "play_next"
    const val EXTRA_TIMELINE_INDICES = "timeline_indices"
    const val EXTRA_CURRENT_INDEX = "current_index"
    const val EXTRA_POSITION_MS = "position_ms"
    const val EXTRA_UNSUPPORTED_COUNT = "unsupported_count"

    const val REPOSITORY_URL = "https://github.com/loklifay/kitsu"
    const val ISSUES_URL = "$REPOSITORY_URL/issues"
    const val DONATE_URL = "https://app.lava.top/loklifay"
    const val BLOG_URL = "https://t.me/faysment"
}
