package dev.loklifay.kitsu.service.playback.dsp

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.DspMeter
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.SpectrumFrames

/**
 * Required with this sink: its AudioTrack (sized for 8× speed, 4 s) starts only once full, while Media3 resumes
 * a paused load below 1 s ahead, so a seek could stall. [MIN_LOCAL_BUFFER_MS] exceeds what it holds at 2×.
 */
@UnstableApi
fun kitsuLoadControl(): LoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMsForLocalPlayback(
        MIN_LOCAL_BUFFER_MS,
        DefaultLoadControl.DEFAULT_MAX_BUFFER_FOR_LOCAL_PLAYBACK_MS,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_FOR_LOCAL_PLAYBACK_MS,
        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_FOR_LOCAL_PLAYBACK_MS,
    )
    .build()

internal const val MIN_LOCAL_BUFFER_MS = 10_000

/**
 * [SampleExactAudioSink] over [ProcessingAudioSink] over a float `DefaultAudioSink`. Speed is the AudioTrack's
 * because Media3 1.11 skips Sonic for float; each sink gets its own processor: the crossfade sink has its own thread.
 */
@UnstableApi
class KitsuRenderersFactory(
    context: Context,
    private val dspSettings: AudioDspSettings,
    private val replayGain: ReplayGainState,
    private val spectrumFrames: SpectrumFrames,
    private val outputMode: OutputModeSettings,
    private val meter: DspMeter? = null,
    private val probe: AudioSinkProbe? = null,
    private val queueEntry: Any? = null,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = SampleExactAudioSink(
        ProcessingAudioSink(
            sink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(true)
                .setEnableAudioOutputPlaybackParameters(true)
                .build(),
            dsp = AudioDspProcessor(dspSettings, replayGain, meter, queueEntry),
            spectrum = SpectrumProcessor(spectrumFrames),
            wantedOutput = { if (outputMode.mode == OutputMode.PURE) null else dspSettings.output },
            probe = probe,
        ),
    )

    /** What the stock factory builds with extensions off: no decoder extension is bundled. */
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        require(audioSink is SampleExactAudioSink) { "buildAudioSink builds the sink this renderer needs" }
        out += SampleExactAudioRenderer(
            context,
            codecAdapterFactory,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            audioSink,
        )
    }
}
