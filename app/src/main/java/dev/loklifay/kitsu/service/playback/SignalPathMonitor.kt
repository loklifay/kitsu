package dev.loklifay.kitsu.service.playback

import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.service.AudioTrackFormat
import dev.loklifay.kitsu.domain.service.SignalPathState
import dev.loklifay.kitsu.domain.service.StreamFormat
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject

/**
 * Follows the local audio path (stream, decoder, AudioTrack) for the signal-path sheet. Only the AudioTrack's
 * own configuration proves that offload or float output happened rather than was asked for.
 */
@UnstableApi
@ServiceScoped
class SignalPathMonitor @Inject constructor(private val state: SignalPathState) : PlaybackComponent {

    private var player: ExoPlayer? = null

    private val listener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            val input = StreamFormat(
                mimeType = format.sampleMimeType,
                sampleRate = format.sampleRate,
                channelCount = format.channelCount,
                pcmEncoding = format.pcmEncoding,
                bitrate = format.bitrate,
            )
            state.update { it.copy(input = input) }
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) = state.update { it.copy(decoder = decoderName) }

        override fun onAudioDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) =
            state.update { if (it.decoder == decoderName) it.copy(decoder = null) else it }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) = state.update { it.copy(output = audioTrackConfig.toFormat()) }

        override fun onAudioTrackReleased(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) = state.update { if (it.output == audioTrackConfig.toFormat()) it.copy(output = null) else it }

        override fun onPlaybackParametersChanged(
            eventTime: AnalyticsListener.EventTime,
            playbackParameters: PlaybackParameters,
        ) = state.update { it.copy(speed = playbackParameters.speed) }
    }

    override fun attach(host: PlaybackHost) {
        player = host.exoPlayer
        host.exoPlayer.addAnalyticsListener(listener)
        state.update { it.copy(speed = host.exoPlayer.playbackParameters.speed) }
    }

    override fun detach() {
        player?.removeAnalyticsListener(listener)
        player = null
        state.clear()
    }

    private fun AudioSink.AudioTrackConfig.toFormat() = AudioTrackFormat(
        encoding = encoding,
        sampleRate = sampleRate,
        channelCount = Integer.bitCount(channelConfig),
        offload = offload,
    )
}
