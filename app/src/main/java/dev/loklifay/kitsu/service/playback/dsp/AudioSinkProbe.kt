package dev.loklifay.kitsu.service.playback.dsp

import dagger.hilt.android.scopes.ServiceScoped
import javax.inject.Inject

/**
 * The main player's [ProcessingAudioSink] state as one line, for the service's log; the crossfade
 * player's sink is not attached. Read off the audio thread, so a field may be a buffer stale.
 */
@ServiceScoped
class AudioSinkProbe @Inject constructor() {

    @Volatile
    private var source: (() -> String)? = null

    internal fun attach(source: () -> String) {
        this.source = source
    }

    fun describe(): String = source?.invoke() ?: "no sink attached"
}
