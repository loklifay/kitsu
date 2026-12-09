package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull

/** Speed and pitch kept for single tracks, by track id; anything unreadable is dropped. */
fun decodeTrackParameters(json: String): Map<Long, PlaybackParameters> {
    val root = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    } ?: return emptyMap()
    return root.mapNotNull { (key, value) ->
        val id = key.toLongOrNull() ?: return@mapNotNull null
        val pair = (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.floatOrNull } ?: return@mapNotNull null
        val speed = pair.getOrNull(0)?.takeIf { it > 0f } ?: return@mapNotNull null
        val pitch = pair.getOrNull(1)?.takeIf { it > 0f } ?: 1f
        id to PlaybackParameters(speed, pitch)
    }.toMap()
}

fun encodeTrackParameters(parameters: Map<Long, PlaybackParameters>): String = Json.encodeToString(
    JsonObject(
        parameters.mapKeys { it.key.toString() }
            .mapValues { (_, value) -> JsonArray(listOf(JsonPrimitive(value.speed), JsonPrimitive(value.pitch))) },
    ),
)

/**
 * Plays a track at the speed and pitch kept for it, and restores the base ones (the global setting or
 * the output's speed) when playback moves on to a track with none.
 */
@UnstableApi
@ServiceScoped
class TrackPlaybackParameters @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var job: Job? = null
    private var kept: Map<Long, PlaybackParameters> = emptyMap()

    private val baselineState = MutableStateFlow<PlaybackParameters?>(null)

    /**
     * What played before a kept track took over; null while no kept track plays. A change here moves no
     * player, so a running crossfade watches it for the track it fades in.
     */
    val baseline: StateFlow<PlaybackParameters?> = baselineState.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = follow(mediaItem)
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(listener)
        job = scope.launch {
            preferences.preferenceFlow(PreferenceKeys.TRACK_PLAYBACK_PARAMS, "").collect { json ->
                val previous = kept
                kept = decodeTrackParameters(json)
                val playing = this@TrackPlaybackParameters.host?.sessionPlayer?.currentMediaItem
                val id = playing?.mediaId?.toLongOrNull()
                // A track just taken off the list keeps whatever the dialog set with it, as the global speed.
                if (id != null && id in previous && id !in kept) baselineState.value = null
                follow(playing)
            }
        }
    }

    override fun detach() {
        job?.cancel()
        job = null
        host?.sessionPlayer?.removeListener(listener)
        host = null
        baselineState.value = null
    }

    /**
     * What [item] will play at once it is the current track, while [current] plays: its own pair,
     * else the one a kept track took over from, else [current]. A crossfade starts the next track at it.
     */
    fun effectiveFor(item: MediaItem, current: PlaybackParameters): PlaybackParameters =
        item.mediaId.toLongOrNull()?.let(kept::get) ?: baselineState.value ?: current

    /** Sets the base speed, keeping the base pitch; a kept track plays on at its own pair. False with no player. */
    fun setBaseSpeed(speed: Float): Boolean {
        val player = host?.sessionPlayer ?: return false
        val restore = baselineState.value
        if (restore != null) {
            baselineState.value = restore.withSpeed(speed)
        } else {
            player.setPlaybackSpeed(speed)
        }
        return true
    }

    private fun follow(item: MediaItem?) {
        val player = host?.sessionPlayer ?: return
        val stored = item?.mediaId?.toLongOrNull()?.let(kept::get)
        val restore = baselineState.value
        when {
            stored != null -> {
                if (restore == null) baselineState.value = player.playbackParameters
                if (player.playbackParameters != stored) player.playbackParameters = stored
            }

            restore != null -> {
                baselineState.value = null
                player.playbackParameters = restore
            }
        }
    }
}
