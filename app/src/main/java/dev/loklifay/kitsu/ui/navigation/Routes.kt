package dev.loklifay.kitsu.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object HomeGraphRoute

@Serializable data object LibraryGraphRoute

@Serializable data object AlbumsGraphRoute

@Serializable data object PlaylistsGraphRoute

@Serializable data object SettingsGraphRoute

@Serializable data object HomeRoute

@Serializable data object LibraryRoute

@Serializable data object AlbumsRoute

@Serializable data object PlaylistsRoute

@Serializable data object SettingsRoute

@Serializable data object LyricsRoute

@Serializable data object SearchRoute

@Serializable data class AlbumDetailRoute(val albumId: Long)

@Serializable data class ArtistDetailRoute(val artistId: Long)

@Serializable data class FolderDetailRoute(val folderId: Long)

@Serializable data class PlaylistDetailRoute(val playlistId: Long)

@Serializable data class SystemPlaylistRoute(val systemType: String)

@Serializable data class SmartPlaylistRoute(val playlistId: Long)

/** [playlistId] is 0 when creating a new smart playlist. */
@Serializable data class SmartPlaylistEditorRoute(val playlistId: Long)

@Serializable data class AddTracksRoute(val playlistId: Long)

/** [sourceUri] is the picked playlist file; nothing is imported until the review screen says so. */
@Serializable data class PlaylistImportRoute(val sourceUri: String)

@Serializable data class GenreDetailRoute(val genre: String)

@Serializable data class ComposerDetailRoute(val composer: String)

@Serializable data class TagEditorRoute(val trackId: Long)

@Serializable data object StatisticsRoute

@Serializable data object RadioRoute

@Serializable data object HiddenTracksRoute

@Serializable data object DuplicatesRoute

@Serializable data object AppearanceSettingsRoute

@Serializable data object PlaybackSettingsRoute

@Serializable data object LibrarySettingsRoute

/** [address] is a Bluetooth MAC, "speaker", "wired" or "usb"; null is whichever output is playing. */
@Serializable data class EqualizerRoute(val address: String? = null)

@Serializable data object BluetoothSettingsRoute

@Serializable data object InputMonitorRoute

@Serializable data object NotificationsSettingsRoute

@Serializable data object IntegrationsSettingsRoute

@Serializable data object PerformanceSettingsRoute

@Serializable data object PrivacySettingsRoute

@Serializable data object AccessibilitySettingsRoute

@Serializable data object BehaviorSettingsRoute

@Serializable data object HomeScreenSettingsRoute

@Serializable data object AdvancedSettingsRoute

@Serializable data object AboutRoute

@Serializable data object LicensesRoute

@Serializable data object PrivacyPolicyRoute

@Serializable data object ErrorLogsRoute
