package dev.loklifay.kitsu.domain.service

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The stream as the renderer receives it; [pcmEncoding] is a `C.ENCODING_*` for PCM, else NO_VALUE. */
data class StreamFormat(
    val mimeType: String?,
    val sampleRate: Int,
    val channelCount: Int,
    val pcmEncoding: Int,
    val bitrate: Int,
)

/** What the AudioTrack was opened with; [encoding] is a `C.ENCODING_*`, compressed while offloaded. */
data class AudioTrackFormat(val encoding: Int, val sampleRate: Int, val channelCount: Int, val offload: Boolean)

/** The local player's audio path as Media3 reports it; each part is null until it has been reported. */
data class SignalPath(
    val input: StreamFormat? = null,
    val decoder: String? = null,
    val output: AudioTrackFormat? = null,
    val speed: Float = 1f,
)

/** Published by `SignalPathMonitor` while the playback service runs; empty otherwise. */
@Singleton
class SignalPathState @Inject constructor() {

    private val _path = MutableStateFlow(SignalPath())
    val path: StateFlow<SignalPath> = _path.asStateFlow()

    fun update(transform: (SignalPath) -> SignalPath) = _path.update(transform)

    fun clear() {
        _path.value = SignalPath()
    }
}
