package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.BiquadCoefficients
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.model.coefficients
import dev.loklifay.kitsu.domain.model.peakGainDb
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.DspMeter
import dev.loklifay.kitsu.domain.service.ReplayGainState
import java.nio.ByteBuffer
import java.util.concurrent.Future
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * ReplayGain, equalizer, downmix, crossfeed, balance, bass boost and widening in one float pass; neutral frames stay
 * bit-exact. The limiter's [heldFrames] drain at stream end; a flush with [continuesStream] keeps state across a seam.
 * [queueEntry] is the queue window's uid that a crossfade's own player plays.
 */
@UnstableApi
class AudioDspProcessor(
    private val settings: AudioDspSettings,
    private val replayGain: ReplayGainState,
    private val meter: DspMeter? = null,
    private val queueEntry: Any? = null,
) : BaseAudioProcessor() {

    /** Taken at the next configuration; [ProcessingAudioSink] sets it before configuring. */
    var processingOutput: ProcessingOutput = ProcessingOutput.FLOAT

    /** Set by [ProcessingAudioSink] before a flush that starts a stream right where the drained one ended. */
    var continuesStream = false

    /** Frames the limiter still holds back; [queueEndOfStream] hands them on. */
    val heldFrames: Int get() = limiter.held

    private var pendingOutput = ProcessingOutput.FLOAT
    private var activeOutput = ProcessingOutput.FLOAT
    private var streamFormat = AudioProcessor.AudioFormat.NOT_SET

    private var appliedConfig: AudioDspConfig? = null

    /** Survives a flush: building the filters and finding their peak is the costly part of a new config. */
    private var preparedEq: PreparedEq? = null
    private var coefficients: List<BiquadCoefficients> = emptyList()
    private val outputScale = GainRamp()
    private val leftBalance = GainRamp()
    private val rightBalance = GainRamp()
    private var mono = false

    /** How much louder the sides are made; 1.0 leaves the stereo image alone. */
    private val sideGain = GainRamp()

    /** A new stream has no level to glide from: its first config lands at once. */
    private var configLands = true

    /** [PREVIOUS_INPUT]…[OLDER_OUTPUT] per band per channel, flat to keep the inner loop allocation-free. */
    private var state = DoubleArray(0)

    /** Reused: the audio thread must not allocate per buffer. */
    private var frame = DoubleArray(0)
    private val limiter = PeakLimiter()
    private val crossfeed = Crossfeed()
    private val dither = TpdfDither()

    private val period = Timeline.Period()
    private val window = Timeline.Window()
    private var streamMediaId: String? = null
    private var streamEntry: Any? = null
    private var streamPath: String? = null
    private var streamTags: ReplayGainValues? = null
    private var pendingTags: Future<ReplayGainValues>? = null
    private var streamRevision = 0
    private var gainSettings: ReplayGainSettings? = null
    private var gainBesideAlbum = false
    private var gainTags: ReplayGainValues? = null
    private val replayGainLevel = GainRamp()
    private val ramps = arrayOf(replayGainLevel, outputScale, leftBalance, rightBalance, sideGain)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
        pendingOutput = processingOutput
        val encoding = if (processingOutput == ProcessingOutput.FLOAT) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, encoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 passes the shared `EMPTY_BUFFER` here, and a zero-length output buffer is that same
        // instance: `EMPTY_BUFFER.put(EMPTY_BUFFER)` would throw.
        if (!inputBuffer.hasRemaining()) return
        val limit = inputBuffer.limit()
        val frameCount = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        val output = replaceOutputBuffer((frameCount + limiter.held) * outputAudioFormat.bytesPerFrame)

        syncConfig()
        syncGain()
        val filtering = appliedConfig?.isNeutral == false || replayGainLevel.value != 1.0 || ramps.any { it.isMoving }
        val floatOutput = activeOutput == ProcessingOutput.FLOAT
        if (!filtering) drainLimiter(output)
        val dithering = when {
            filtering -> {
                filter(inputBuffer, output, frameCount)
                !floatOutput
            }

            floatOutput -> {
                output.put(inputBuffer.duplicate())
                false
            }

            else -> roundUntouched(inputBuffer, output, frameCount)
        }

        inputBuffer.position(limit)
        output.flip()
        meter?.update(filtering, dithering, dithering && dither.isShaping, decibels(replayGainLevel.value))
        meter?.updateLimiter(
            limiter.engagements,
            limiter.betweenSamples,
            decibels(limiter.deepestGain),
            limiter.latencyFrames * MILLIS_PER_SECOND / inputAudioFormat.sampleRate,
        )
    }

    override fun onQueueEndOfStream() {
        if (limiter.held == 0) return
        val output = replaceOutputBuffer(limiter.held * outputAudioFormat.bytesPerFrame)
        drainLimiter(output)
        output.flip()
    }

    /** A flush also follows a format change, and coefficients depend on the sample rate. */
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        appliedConfig = null
        configLands = true
        val continues = continuesStream && inputAudioFormat == streamFormat && pendingOutput == activeOutput
        continuesStream = false
        streamFormat = inputAudioFormat
        if (!continues) startOver()
        followStream(streamMetadata)
        syncGain()
        replayGainLevel.moveTo(replayGainLevel.target, frames = 0)
    }

    private fun startOver() {
        clearState()
        crossfeed.reset()
        limiter.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        activeOutput = pendingOutput
        // The shaped noise needs room under full scale, so the limiter's ceiling moves with it.
        dither.configure(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            shaping = activeOutput == ProcessingOutput.SHAPED_16,
        )
        limiter.ceiling = PeakLimiter.FULL_SCALE - dither.headroom
    }

    override fun onReset() {
        appliedConfig = null
        clearState()
        crossfeed.reset()
        limiter.clear()
        continuesStream = false
        streamFormat = AudioProcessor.AudioFormat.NOT_SET
        streamMediaId = null
        streamEntry = null
        streamPath = null
        streamTags = null
        pendingTags = null
        gainSettings = null
        replayGainLevel.moveTo(1.0, frames = 0)
    }

    /** A seek flushes too, within the same stream, and must not wait for tags already known. */
    private fun followStream(metadata: AudioProcessor.StreamMetadata) {
        val item = metadata.mediaItem(period, window) ?: return
        streamEntry = queueEntry ?: metadata.windowUid(period, window)
        if (item.mediaId == streamMediaId && (streamTags != null || pendingTags != null)) return
        if (item.mediaId != streamMediaId) {
            limiter.resetCounts()
            meter?.startStream(item.mediaId)
        }
        streamMediaId = item.mediaId
        streamPath = localPathOf(item)
        streamTags = null
        pendingTags = null
        if (replayGain.settings.mode == ReplayGainMode.OFF) return
        streamRevision = replayGain.revision.value
        val load = replayGain.request(item.mediaId, streamPath)
        streamTags = replayGain.await(load, TAG_WAIT_MS)
        if (streamTags == null) pendingTags = load
    }

    /** Ramps to a new gain mid-stream (tags read late, a setting moved). */
    private fun syncGain() {
        val mediaId = streamMediaId
        val gain = replayGain.settings
        val unread = streamTags == null && pendingTags == null
        // A measurement stored mid-stream is asked for again; the old gain holds until it arrives.
        val outdated = pendingTags == null && replayGain.revision.value != streamRevision
        val wanted = unread || outdated
        if (mediaId != null && wanted && gain.mode != ReplayGainMode.OFF) {
            streamRevision = replayGain.revision.value
            pendingTags = replayGain.request(mediaId, streamPath)
        }
        pendingTags?.takeIf { it.isDone }?.let {
            streamTags = replayGain.await(it, 0) ?: ReplayGainValues.NONE
            pendingTags = null
        }
        val entry = streamEntry
        val besideAlbum = entry != null && entry in replayGain.albumContext
        if (gain === gainSettings && besideAlbum == gainBesideAlbum && streamTags === gainTags) return
        gainSettings = gain
        gainBesideAlbum = besideAlbum
        gainTags = streamTags
        val target = if (mediaId == null) 1.0 else gain.factorFor(streamTags, besideAlbum).toDouble()
        replayGainLevel.moveTo(target, rampFrames())
    }

    private fun rampFrames() = (inputAudioFormat.sampleRate * GAIN_RAMP_SECONDS).toInt().coerceAtLeast(1)

    private fun syncConfig() {
        val config = settings.config
        if (config === appliedConfig) return
        appliedConfig = config

        val sampleRate = inputAudioFormat.sampleRate
        val bands = config.bands.filter { it.gainMb != 0 } + bassBands(bassGainMb(config.bassBoost))
        val eq = preparedEq?.takeIf { it.bands == bands && it.sampleRate == sampleRate }
            ?: PreparedEq(bands, sampleRate).also { preparedEq = it }
        coefficients = eq.coefficients
        mono = config.mono
        crossfeed.configure(config.crossfeed, sampleRate)
        val frames = if (configLands) 0 else rampFrames()
        configLands = false
        val width = 1.0 + strength(config.virtualizer) * (MAX_WIDTH - 1.0)
        val output = config.gainPercent.coerceIn(0, AudioDspConfig.MAX_GAIN_PERCENT) /
            AudioDspConfig.MAX_GAIN_PERCENT.toDouble()
        sideGain.moveTo(width, frames)
        outputScale.moveTo(output * headroom(eq.peakDb, width), frames)
        leftBalance.moveTo(channelGain(-config.balance), frames)
        rightBalance.moveTo(channelGain(config.balance), frames)
        // Zeroing the filters' memory under a moving slider is a click; it survives while the band count does.
        if (state.size != stateSize()) clearState()
    }

    private fun stateSize() = coefficients.size * inputAudioFormat.channelCount * COEFFICIENT_STATE_SIZE

    private fun clearState() {
        state = DoubleArray(stateSize())
    }

    @Suppress("NestedBlockDepth")
    private fun filter(input: ByteBuffer, output: ByteBuffer, frameCount: Int) {
        val channelCount = inputAudioFormat.channelCount
        if (frame.size != channelCount) frame = DoubleArray(channelCount)

        repeat(frameCount) {
            var silent = true
            for (channel in 0 until channelCount) {
                val sample = input.float
                if (sample != 0f) silent = false
                frame[channel] = sample * STEPS_PER_FULL_SCALE
            }
            dither.startFrame(silent)

            if (mono && channelCount > 1) {
                val mixed = frame.sum() / channelCount
                frame.fill(mixed)
            }
            for (channel in 0 until channelCount) {
                frame[channel] = filterSample(frame[channel], channel, channelCount)
            }
            if (channelCount >= STEREO_CHANNELS && crossfeed.isActive) crossfeed.apply(frame)
            if (channelCount >= STEREO_CHANNELS && sideGain.value != 1.0) {
                // Widening boosts the side signal, so a mono recording passes untouched.
                val mid = (frame[0] + frame[1]) / 2
                val side = (frame[0] - frame[1]) / 2 * sideGain.value
                frame[0] = mid + side
                frame[1] = mid - side
            }
            applyOutputGain(frame, channelCount)
            for (ramp in ramps) ramp.advance()
            if (limiter.process(frame)) write(frame, output, channelCount)
        }
    }

    private fun drainLimiter(output: ByteBuffer) {
        val channelCount = inputAudioFormat.channelCount
        if (frame.size != channelCount) frame = DoubleArray(channelCount)
        while (limiter.drain(frame)) write(frame, output, channelCount)
    }

    private fun write(frame: DoubleArray, output: ByteBuffer, channelCount: Int) {
        if (activeOutput == ProcessingOutput.FLOAT) {
            for (channel in 0 until channelCount) output.putFloat((frame[channel] / STEPS_PER_FULL_SCALE).toFloat())
        } else {
            for (channel in 0 until channelCount) output.putShort(dither.quantize(frame[channel], channel))
        }
    }

    /** Untouched audio rounded to 16 bits; returns whether any frame was off the grid and took the dither. */
    private fun roundUntouched(input: ByteBuffer, output: ByteBuffer, frameCount: Int): Boolean {
        val channelCount = inputAudioFormat.channelCount
        if (frame.size != channelCount) frame = DoubleArray(channelCount)
        var dithered = false
        repeat(frameCount) {
            var silent = true
            var onGrid = true
            for (channel in 0 until channelCount) {
                val sample = input.float * STEPS_PER_FULL_SCALE
                if (sample != 0.0) silent = false
                if (sample != floor(sample)) onGrid = false
                frame[channel] = sample
            }
            dither.startFrame(silent)
            if (!onGrid) dithered = true
            for (channel in 0 until channelCount) {
                output.putShort(if (onGrid) dither.round(frame[channel]) else dither.quantize(frame[channel], channel))
            }
        }
        return dithered
    }

    private fun applyOutputGain(frame: DoubleArray, channelCount: Int) {
        val gain = outputScale.value * replayGainLevel.value
        for (channel in 0 until channelCount) frame[channel] *= gain
        if (channelCount >= STEREO_CHANNELS) {
            frame[0] *= leftBalance.value
            frame[1] *= rightBalance.value
        } else if (channelCount == 1) {
            // Balance means nothing on one channel, but the quieter side's level still applies.
            frame[0] *= minOf(leftBalance.value, rightBalance.value)
        }
    }

    private fun filterSample(sample: Double, channel: Int, channelCount: Int): Double {
        var value = sample
        for (band in coefficients.indices) {
            val base = (band * channelCount + channel) * COEFFICIENT_STATE_SIZE
            val filterCoefficients = coefficients[band]
            val output = filterCoefficients.b0 * value +
                filterCoefficients.b1 * state[base + PREVIOUS_INPUT] +
                filterCoefficients.b2 * state[base + OLDER_INPUT] -
                filterCoefficients.a1 * state[base + PREVIOUS_OUTPUT] -
                filterCoefficients.a2 * state[base + OLDER_OUTPUT]
            state[base + OLDER_INPUT] = state[base + PREVIOUS_INPUT]
            state[base + PREVIOUS_INPUT] = value
            state[base + OLDER_OUTPUT] = state[base + PREVIOUS_OUTPUT]
            state[base + PREVIOUS_OUTPUT] = output
            value = output
        }
        return value
    }

    /** The filters for [bands] (gains and bass shelf) at [sampleRate], and the peak they can add. */
    private class PreparedEq(val bands: List<ParametricBand>, val sampleRate: Int) {
        val coefficients = bands.map { it.coefficients(sampleRate) }
        val peakDb = bands.peakGainDb(coefficients, sampleRate)
    }

    /** A level that glides to a new target in a straight line: a step mid-stream is a click. */
    private class GainRamp {
        var value = 1.0
            private set
        var target = 1.0
            private set
        val isMoving get() = framesLeft != 0
        private var step = 0.0
        private var framesLeft = 0

        /** Zero [frames] lands on [target] at once. */
        fun moveTo(target: Double, frames: Int) {
            if (frames == 0) {
                value = target
                framesLeft = 0
            } else if (target != this.target) {
                framesLeft = frames
                step = (target - value) / frames
            }
            this.target = target
        }

        fun advance() {
            if (framesLeft == 0) return
            value += step
            if (--framesLeft == 0) value = target
        }
    }

    private companion object {
        /** How long the audio thread waits for a track's tags before starting it on the untagged gain. */
        const val TAG_WAIT_MS = 250L
        const val GAIN_RAMP_SECONDS = 0.05

        /** A file outside the library is read by path; a content URI carries none. */
        fun localPathOf(item: MediaItem): String? {
            val uri = item.localConfiguration?.uri ?: return null
            return if (uri.scheme == null || uri.scheme == "file") uri.path else null
        }

        /** Where the bass shelf sits and how far it lifts at full strength. */
        const val BASS_FREQUENCY_HZ = 100
        const val MAX_BASS_GAIN_MB = 1_000
        const val BASS_Q = 0.7f

        /** The widest the sides get, as a multiple of their own level. */
        const val MAX_WIDTH = 1.8

        const val DB_PER_AMPLITUDE_DECADE = 20.0
        const val MILLIS_PER_SECOND = 1_000f

        fun decibels(amplitude: Double): Float = (DB_PER_AMPLITUDE_DECADE * log10(amplitude)).toFloat()

        /** What a biquad remembers per channel: the two inputs and the two outputs before this one. */
        const val PREVIOUS_INPUT = 0
        const val OLDER_INPUT = 1
        const val PREVIOUS_OUTPUT = 2
        const val OLDER_OUTPUT = 3
        const val COEFFICIENT_STATE_SIZE = 4

        const val STEREO_CHANNELS = 2

        /** Float full scale in 16-bit steps: the unit every stage of the chain counts in. */
        const val STEPS_PER_FULL_SCALE = 32_768.0

        /** Balance only attenuates the far channel: raising the near one would clip a loud mix. */
        fun channelGain(balance: Int): Double =
            if (balance >= 0) 1.0 else 1.0 + balance / AudioDspConfig.MAX_BALANCE.toDouble()

        fun strength(value: Int): Double =
            value.coerceIn(0, AudioDspConfig.MAX_STRENGTH) / AudioDspConfig.MAX_STRENGTH.toDouble()

        fun bassGainMb(bassBoost: Int): Int = (strength(bassBoost) * MAX_BASS_GAIN_MB).toInt()

        fun bassBands(gainMb: Int): List<ParametricBand> = if (gainMb == 0) {
            emptyList()
        } else {
            listOf(ParametricBand(BASS_FREQUENCY_HZ, gainMb, BASS_Q, BandShape.LOW_SHELF))
        }

        /**
         * Undoes what the filters ([peakGainDb], bass shelf included) and widening (`(1 + sideGain) / 2`,
         * the whole signal in one channel) can add to a peak. A cut-only curve costs no level.
         */
        fun headroom(peakGainDb: Double, sideGain: Double): Double {
            val peakAmplitude = 10.0.pow(peakGainDb / DB_PER_AMPLITUDE_DECADE)
            return 1.0 / (peakAmplitude * (1.0 + sideGain) / 2.0)
        }
    }
}
