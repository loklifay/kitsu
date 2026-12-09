package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.service.MediaItemMapper.albumId
import dev.loklifay.kitsu.service.MediaItemMapper.folderId

/**
 * The crossfade as playback applies it; a [durationMs] of 0 is off. [keepsSeamlessJoints] extends the
 * album-aware modes to tracks of one folder that run into each other with no pause, tagged or not.
 */
data class CrossfadeSettings(
    val durationMs: Long,
    val curve: FadeCurve,
    val mode: CrossfadeMode,
    val keepsSeamlessJoints: Boolean = false,
) {

    val enabled: Boolean
        get() = durationMs > 0

    /** A faded track ends where its sound does, and the next one starts where its sound does. */
    val followsSilence: Boolean
        get() = enabled && mode == CrossfadeMode.SMART

    val measuresJoints: Boolean
        get() = enabled && keepsSeamlessJoints && mode.keepsAlbums

    /** [gapMs] is the silence between the two tracks' sound, null while it is not known. */
    fun fades(outgoing: MediaItem, incoming: MediaItem, shuffled: Boolean, gapMs: Long? = null): Boolean = enabled &&
        when (mode) {
            CrossfadeMode.ALWAYS -> true

            CrossfadeMode.SHUFFLE_ONLY -> shuffled

            CrossfadeMode.EXCEPT_ALBUM, CrossfadeMode.SMART ->
                !continuesAlbum(outgoing, incoming) && !(measuresJoints && joinsSeamlessly(outgoing, incoming, gapMs))
        }

    companion object {
        val OFF = CrossfadeSettings(durationMs = 0L, curve = FadeCurve.EQUAL_POWER, mode = CrossfadeMode.SMART)

        /**
         * With a pause after each track nothing is faded: the track stops rather than moving on. An
         * output that rules crossfading out ([allowed] false) turns it off the same way.
         */
        fun of(preferences: PlaybackPreferences, allowed: Boolean = true) = CrossfadeSettings(
            durationMs = if (preferences.pauseAfterEachTrack || !allowed) {
                0L
            } else {
                preferences.crossfadeDuration * MILLIS_PER_SECOND
            },
            curve = FadeCurve.fromKey(preferences.crossfadeCurve),
            mode = CrossfadeMode.fromKey(preferences.crossfadeMode),
            keepsSeamlessJoints = preferences.crossfadeSeamlessJoints,
        )

        private const val MILLIS_PER_SECOND = 1000L
    }
}

private val CrossfadeMode.keepsAlbums: Boolean
    get() = this == CrossfadeMode.EXCEPT_ALBUM || this == CrossfadeMode.SMART

/** The longest pause, both edges together, that still reads as one continuous recording. */
const val SEAMLESS_GAP_MS = 500L

/**
 * A mix or a live set split into files: two tracks of one folder with next to no silence between them.
 * The folder keeps two unrelated songs, one ending hard and the next starting hard, from counting.
 */
fun joinsSeamlessly(outgoing: MediaItem, incoming: MediaItem, gapMs: Long?): Boolean {
    val folderId = outgoing.folderId() ?: return false
    return gapMs != null && gapMs < SEAMLESS_GAP_MS && incoming.folderId() == folderId
}

/**
 * Whether [incoming] is the track after [outgoing] on the same album and disc. A missing disc is
 * disc 1; a missing track number leaves the order unknown, and the album alone decides.
 */
fun continuesAlbum(outgoing: MediaItem, incoming: MediaItem): Boolean {
    val albumId = outgoing.albumId() ?: return false
    val before = outgoing.mediaMetadata
    val after = incoming.mediaMetadata
    val number = before.trackNumber
    val nextNumber = after.trackNumber
    return incoming.albumId() == albumId &&
        (before.discNumber ?: 1) == (after.discNumber ?: 1) &&
        (number == null || nextNumber == null || nextNumber == number + 1)
}
