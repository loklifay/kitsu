package dev.loklifay.kitsu.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.NotificationPreferences
import dev.loklifay.kitsu.service.playback.NowPlayingFavorite
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Applies [NotificationPreferences]: channel importance, buttons, background colour and the compact layout. */
@OptIn(UnstableApi::class)
class KitsuNotificationProvider(
    private val context: Context,
    // The app-wide loader: the notification shares its memory cache instead of running a second one.
    private val imageLoader: ImageLoader,
    private val nowPlayingFavorite: NowPlayingFavorite,
) : MediaNotification.Provider {

    var preferences = NotificationPreferences()
        private set

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The last load's result for [cachedArtworkUri]; a null bitmap is a remembered failure, so rebuilds do not retry.
    // Written by the load on IO, read by the rebuild on the main thread.
    @Volatile
    private var cachedArtworkUri: Uri? = null

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedColor: Int = 0

    private val channelId: String
        get() = "${Constants.NOTIFICATION_CHANNEL_ID}_${preferences.priority}"

    init {
        ensureChannel()
    }

    fun updatePreferences(newPrefs: NotificationPreferences) {
        val oldChannelId = channelId
        preferences = newPrefs
        val newChannelId = channelId
        if (oldChannelId != newChannelId) {
            notificationManager.deleteNotificationChannel(oldChannelId)
        }
        ensureChannel()
    }

    private fun ensureChannel() {
        val importance = when (preferences.priority) {
            "low" -> NotificationManager.IMPORTANCE_LOW
            else -> NotificationManager.IMPORTANCE_DEFAULT
        }
        val channel = NotificationChannel(
            channelId,
            context.getString(R.string.notification_channel_playback),
            importance,
        ).apply {
            description = context.getString(R.string.notif_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    // Media3 pre-creates this channel before startForeground; ours already exists with the user's
    // importance, which makes its ensureNotificationChannel a no-op.
    override fun getNotificationChannelInfo() = MediaNotification.Provider.NotificationChannelInfo(
        channelId,
        context.getString(R.string.notification_channel_playback),
    )

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val player = mediaSession.player
        val metadata = player.mediaMetadata
        val enabledButtons = preferences.notificationButtons
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val actions = mutableListOf<NotificationCompat.Action>()
        var previousIndex: Int? = null
        var nextIndex: Int? = null

        if ("previous" in enabledButtons &&
            player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        ) {
            previousIndex = actions.size
            actions.add(
                actionFactory.createMediaAction(
                    mediaSession,
                    IconCompat.createWithResource(context, R.drawable.ic_widget_previous),
                    context.getString(R.string.notif_btn_previous),
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                ),
            )
        }

        val playPauseIndex = actions.size
        if (player.showsPause()) {
            actions.add(
                actionFactory.createMediaAction(
                    mediaSession,
                    IconCompat.createWithResource(context, R.drawable.ic_widget_pause),
                    context.getString(R.string.notif_btn_play_pause),
                    Player.COMMAND_PLAY_PAUSE,
                ),
            )
        } else {
            actions.add(
                actionFactory.createMediaAction(
                    mediaSession,
                    IconCompat.createWithResource(context, R.drawable.ic_widget_play),
                    context.getString(R.string.notif_btn_play_pause),
                    Player.COMMAND_PLAY_PAUSE,
                ),
            )
        }

        if ("next" in enabledButtons &&
            player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        ) {
            nextIndex = actions.size
            actions.add(
                actionFactory.createMediaAction(
                    mediaSession,
                    IconCompat.createWithResource(context, R.drawable.ic_widget_next),
                    context.getString(R.string.notif_btn_next),
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                ),
            )
        }

        // Favorite is read from the playing track: the CommandButton icon lags until setCustomLayout rebuilds.
        val isFavorite = nowPlayingFavorite.of(player.currentMediaItem)

        for (button in customLayout) {
            val command = button.sessionCommand ?: continue
            when (command.customAction) {
                Constants.CUSTOM_ACTION_TOGGLE_FAVORITE -> {
                    if ("favorite" in enabledButtons) {
                        val heartIcon = if (isFavorite) {
                            CommandButton.ICON_HEART_FILLED
                        } else {
                            CommandButton.ICON_HEART_UNFILLED
                        }
                        val heartResId = if (isFavorite) {
                            R.drawable.ic_widget_favorite
                        } else {
                            R.drawable.ic_widget_favorite_border
                        }
                        val favoriteButton = CommandButton.Builder(heartIcon)
                            .setDisplayName(button.displayName)
                            .setCustomIconResId(heartResId)
                            .setSessionCommand(command)
                            .build()
                        actions.add(
                            actionFactory.createCustomActionFromCustomCommandButton(
                                mediaSession,
                                favoriteButton,
                            ),
                        )
                    }
                }

                Constants.CUSTOM_ACTION_STOP -> {
                    if ("stop" in enabledButtons) {
                        actions.add(
                            actionFactory.createCustomActionFromCustomCommandButton(
                                mediaSession,
                                button,
                            ),
                        )
                    }
                }

                else -> {
                    actions.add(
                        actionFactory.createCustomActionFromCustomCommandButton(
                            mediaSession,
                            button,
                        ),
                    )
                }
            }
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(metadata.title ?: "")
            .setContentText(metadata.artist ?: "")
            .setSubText(metadata.albumTitle)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(player.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)

        mediaSession.sessionActivity?.let { builder.setContentIntent(it) }

        actions.forEach { builder.addAction(it) }

        // The collapsed view keeps the transport buttons only; the heart and stop wait for the expanded one.
        val compactIndices = when (preferences.notificationStyle) {
            "compact" -> intArrayOf(playPauseIndex)
            else -> listOfNotNull(previousIndex, playPauseIndex, nextIndex).toIntArray()
        }

        val mediaStyle = MediaStyleNotificationHelper.MediaStyle(mediaSession)
            .setShowActionsInCompactView(*compactIndices)
        builder.setStyle(mediaStyle)

        val artworkUri = metadata.artworkUri
        if (artworkUri != cachedArtworkUri) {
            // Claimed before the load starts, so a rebuild while it runs does not queue a second.
            cachedArtworkUri = artworkUri
            cachedBitmap = null
            cachedColor = 0
            artworkUri?.let {
                loadArtworkAsync(it, mediaSession, customLayout, actionFactory, onNotificationChangedCallback)
            }
        }
        cachedBitmap?.let { builder.setLargeIcon(it) }

        if (preferences.bgColor == "album_art") {
            builder.setColorized(true)
            if (cachedColor != 0) builder.setColor(cachedColor)
        } else {
            builder.setColorized(false)
        }

        return MediaNotification(Constants.NOTIFICATION_ID, builder.build())
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean = false

    @Suppress("TooGenericExceptionCaught") // a missing or broken cover must not take the notification down
    private fun loadArtworkAsync(
        artworkUri: Uri,
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        callback: MediaNotification.Provider.Callback,
    ) {
        scope.launch {
            val bitmap = try {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri.toString())
                    .size(Size(ARTWORK_SIZE_PX, ARTWORK_SIZE_PX))
                    .allowHardware(false)
                    .build()
                (imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Could not load the notification artwork", e)
                null
            }

            if (artworkUri != cachedArtworkUri) return@launch
            cachedBitmap = bitmap
            if (bitmap == null) {
                cachedColor = 0
                return@launch
            }

            if (preferences.bgColor == "album_art") {
                cachedColor = Palette.from(bitmap).generate().getDominantColor(0)
            }

            // createNotification reads the Player, which Media3 confines to the main thread.
            withContext(Dispatchers.Main) {
                callback.onNotificationChanged(
                    createNotification(mediaSession, customLayout, actionFactory, callback),
                )
            }
        }
    }

    fun release() {
        scope.cancel()
        cachedBitmap = null
    }

    private companion object {
        const val TAG = "KitsuNotification"
        const val ARTWORK_SIZE_PX = 512
    }
}
