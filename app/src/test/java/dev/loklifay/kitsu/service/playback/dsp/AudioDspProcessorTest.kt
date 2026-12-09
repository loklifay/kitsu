package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * What the app's own filters do to the buffer Media3 hands them. The processor sits in the audio
 * sink, so a mistake here is silence or a click, not an exception.
 */
class AudioDspProcessorTest {

    private val settings = AudioDspSettings()
    private val replayGain = ReplayGainState(mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))
    private val stereo = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)

    /** Both effects are stored on the platform's 0…1000 scale, the way the profile keeps them. */
    private val full = AudioDspConfig.MAX_STRENGTH

    private fun processor(
        config: AudioDspConfig = AudioDspConfig.NEUTRAL,
        output: ProcessingOutput = ProcessingOutput.FLOAT,
    ): AudioDspProcessor {
        settings.config = config
        return AudioDspProcessor(settings, replayGain).apply {
            processingOutput = output
            configure(stereo)
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }
    }

    /** Samples are written in 16-bit steps and sent as float, the way the sink hands them over. */
    private fun buffer(steps: DoubleArray): ByteBuffer =
        ByteBuffer.allocateDirect(steps.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
            steps.forEach { putFloat((it / STEP).toFloat()) }
            flip()
        }

    /** The output in 16-bit steps, whichever encoding the processor hands on, the limiter's look-ahead drained. */
    private fun processSteps(processor: AudioDspProcessor, steps: DoubleArray, drain: Boolean = true): DoubleArray {
        processor.queueInput(buffer(steps))
        val live = readSteps(processor)
        if (!drain) return live
        processor.queueEndOfStream()
        return live + readSteps(processor)
    }

    private fun readSteps(processor: AudioDspProcessor): DoubleArray {
        val output = processor.output
        return if (processor.processingOutput == ProcessingOutput.FLOAT) {
            DoubleArray(output.remaining() / Float.SIZE_BYTES) { output.float * STEP }
        } else {
            DoubleArray(output.remaining() / Short.SIZE_BYTES) { output.short.toDouble() }
        }
    }

    private fun process(processor: AudioDspProcessor, samples: ShortArray): ShortArray =
        processSteps(processor, DoubleArray(samples.size) { samples[it].toDouble() })
            .map { it.roundToInt().toShort() }
            .toShortArray()

    @Test
    fun `an encoding other than float leaves the processor inactive`() {
        val processor = AudioDspProcessor(settings, replayGain)

        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))

        assertFalse(processor.isActive)
    }

    @Test
    fun `float audio keeps the processor in the chain`() {
        assertTrue(processor().isActive)
    }

    @Test
    fun `the output encoding is the one chosen`() {
        val float = AudioDspProcessor(settings, replayGain).apply { processingOutput = ProcessingOutput.FLOAT }
        val dithered = AudioDspProcessor(settings, replayGain).apply { processingOutput = ProcessingOutput.SHAPED_16 }

        assertEquals(C.ENCODING_PCM_FLOAT, float.configure(stereo).encoding)
        assertEquals(C.ENCODING_PCM_16BIT, dithered.configure(stereo).encoding)
    }

    @Test
    fun `a neutral chain hands float back bit for bit`() {
        val steps = doubleArrayOf(0.0, 0.123_456_7, -1_000.25, 32_767.5, -32_768.0, 7.000_001)

        assertArrayEquals(
            steps.map { (it / STEP).toFloat() }.toFloatArray(),
            processSteps(processor(), steps).map { (it / STEP).toFloat() }.toFloatArray(),
        )
    }

    @Test
    fun `float output keeps what the processing makes below one step`() {
        val output = processSteps(processor(AudioDspConfig(gainPercent = 50)), DoubleArray(8) { 1.0 })

        output.forEach { assertEquals(0.5, it, 1e-6) }
    }

    @Test
    fun `at 16 bits a neutral chain keeps a 16-bit source exact`() {
        val samples = shortArrayOf(0, 1000, -1000, 32000, -32000, 7)

        assertArrayEquals(samples, process(processor(output = ProcessingOutput.DITHERED_16), samples))
    }

    @Test
    fun `at 16 bits a neutral chain dithers a hi-res source instead of rounding it`() {
        val output = processSteps(processor(output = ProcessingOutput.DITHERED_16), DoubleArray(20_000) { 0.25 })

        assertEquals(0.25, output.average(), 0.02)
    }

    /**
     * Media3 hands down the shared `EMPTY_BUFFER`, which is also the zero-length output buffer, so a
     * copy would throw `The source buffer is this buffer` and end playback before the first note.
     */
    @Test
    fun `an empty input produces no output and no exception`() {
        val processor = processor()

        processor.queueInput(AudioProcessor.EMPTY_BUFFER)

        assertFalse(processor.output.hasRemaining())
    }

    @Test
    fun `a neutral configuration hands 16-bit samples back untouched`() {
        val samples = shortArrayOf(0, 1000, -1000, 32000, -32000, 7)

        assertArrayEquals(samples, process(processor(), samples))
    }

    @Test
    fun `mono folds the two channels together`() {
        val output = process(
            processor(AudioDspConfig(mono = true)),
            shortArrayOf(1000, 2000, -400, 400),
        )

        assertClose(shortArrayOf(1500, 1500, 0, 0), output)
    }

    @Test
    fun `a hard left balance silences the right channel`() {
        val output = process(
            processor(AudioDspConfig(balance = AudioDspConfig.MIN_BALANCE)),
            shortArrayOf(1000, 1000, 2000, 2000),
        )

        assertClose(shortArrayOf(1000, 0, 2000, 0), output)
    }

    /**
     * A low shelf's gain at zero hertz is its full gain, so a constant signal settles at exactly that
     * ratio. At Q 0.707 the shelf has no bump above 0 dB, so no headroom is taken.
     */
    @Test
    fun `a low shelf cut attenuates a constant signal by its own gain`() {
        val processor = processor(
            AudioDspConfig(
                bands = listOf(
                    ParametricBand(frequencyHz = 1_000, gainMb = -1_200, q = FLAT_SHELF_Q, shape = BandShape.LOW_SHELF),
                ),
            ),
        )
        val settled = process(processor, ShortArray(2_000) { 10_000 })

        assertEquals(2512.0, settled.last().toDouble(), 30.0)
    }

    /**
     * A boost is taken back off the whole signal by the top of the response, so full scale at the
     * boosted frequency comes out below the rail, never wrapped, never flattened against it.
     */
    @Test
    fun `a boosted band is turned down by its own peak instead of clipping`() {
        val processor = processor(
            AudioDspConfig(
                bands = listOf(
                    ParametricBand(frequencyHz = 1_000, gainMb = 1_200, shape = BandShape.LOW_SHELF),
                ),
            ),
        )
        val settled = process(processor, ShortArray(2_000) { Short.MAX_VALUE })

        assertTrue(settled.all { it > 0 })
        assertTrue(settled.last() < Short.MAX_VALUE)
    }

    /**
     * Several boosts stack where they overlap; the peak search has to find that sum, not each band's.
     * A sine at their shared centre comes out at its own level instead of pinned to the rail.
     */
    @Test
    fun `stacked boosts leave a loud sine at its own level`() {
        val processor = processor(
            AudioDspConfig(
                bands = listOf(
                    ParametricBand(frequencyHz = 900, gainMb = 600),
                    ParametricBand(frequencyHz = 1_000, gainMb = 600),
                    ParametricBand(frequencyHz = 1_100, gainMb = 600),
                ),
            ),
        )
        val sine = ShortArray(2 * SINE_FRAMES) { index ->
            (SINE_PEAK * sin(2 * PI * 1_000 * (index / 2) / 48_000.0)).toInt().toShort()
        }

        val settledPeak = process(processor, sine).takeLast(SINE_FRAMES).maxOf { abs(it.toInt()) }

        assertEquals(SINE_PEAK, settledPeak.toDouble(), SINE_PEAK * 0.02)
    }

    @Test
    fun `a cut-only curve costs no level where it does not cut`() {
        val processor = processor(
            AudioDspConfig(bands = listOf(ParametricBand(frequencyHz = 8_000, gainMb = -600, q = FLAT_SHELF_Q))),
        )

        val settled = process(processor, ShortArray(2_000) { 10_000 })

        assertEquals(10_000.0, settled.last().toDouble(), 5.0)
    }

    @Test
    fun `the output gain turns both channels down together`() {
        val output = process(
            processor(AudioDspConfig(gainPercent = 50)),
            shortArrayOf(1000, 2000, -400, 800),
        )

        assertClose(shortArrayOf(500, 1000, -200, 400), output)
    }

    @Test
    fun `the output gain and the balance combine`() {
        val output = process(
            processor(AudioDspConfig(gainPercent = 50, balance = 50)),
            shortArrayOf(1000, 1000),
        )

        assertClose(shortArrayOf(250, 500), output)
    }

    @Test
    fun `a mono stream still obeys the output gain`() {
        settings.config = AudioDspConfig(gainPercent = 50)
        val processor = AudioDspProcessor(settings, replayGain).apply {
            configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT))
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }

        assertClose(shortArrayOf(500, -1000), process(processor, shortArrayOf(1000, -2000)))
    }

    @Test
    fun `a multichannel stream obeys the output gain on every channel and the balance on the front pair`() {
        settings.config = AudioDspConfig(gainPercent = 50, balance = 50)
        val processor = AudioDspProcessor(settings, replayGain).apply {
            configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_FLOAT))
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }

        assertClose(
            shortArrayOf(250, 500, 500, 500, 500, 500),
            process(processor, shortArrayOf(1000, 1000, 1000, 1000, 1000, 1000)),
        )
    }

    @Test
    fun `a zero output gain silences every channel of a multichannel stream`() {
        settings.config = AudioDspConfig(gainPercent = 0)
        val processor = AudioDspProcessor(settings, replayGain).apply {
            configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_FLOAT))
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }

        assertClose(ShortArray(6), process(processor, shortArrayOf(1000, 1000, 1000, 1000, 1000, 1000)))
    }

    @Test
    fun `a full output gain is still a pass-through`() {
        val samples = shortArrayOf(0, 1000, -1000, 32000)

        assertArrayEquals(
            samples,
            process(processor(AudioDspConfig(gainPercent = AudioDspConfig.MAX_GAIN_PERCENT)), samples),
        )
    }

    /**
     * The shelf lifts everything below its corner by its full gain and the headroom takes exactly
     * that much back off, so the one frequency where the two cancel is DC.
     */
    @Test
    fun `the bass boost leaves a constant signal where it was`() {
        val settled = process(processor(AudioDspConfig(bassBoost = full)), ShortArray(2_000) { 10_000 })

        assertEquals(10_000.0, settled.last().toDouble(), 60.0)
    }

    @Test
    fun `the bass boost turns the top down instead of pushing the peaks into clipping`() {
        val alternating = ShortArray(4_000) { if ((it / 2) % 2 == 0) 10_000 else -10_000 }

        val settled = process(processor(AudioDspConfig(bassBoost = full)), alternating)

        assertEquals(3_162.0, abs(settled.last().toInt()).toDouble(), 60.0)
    }

    @Test
    fun `the virtualizer pushes the channels apart`() {
        val output = process(processor(AudioDspConfig(virtualizer = full)), shortArrayOf(10_000, 0))

        assertClose(shortArrayOf(10_000, -2_857), output)
    }

    @Test
    fun `the virtualizer leaves a mono recording where it was, minus its headroom`() {
        val output = process(processor(AudioDspConfig(virtualizer = full)), shortArrayOf(10_000, 10_000))

        assertClose(shortArrayOf(7_143, 7_143), output)
    }

    @Test
    fun `an effect at zero costs the signal nothing`() {
        val samples = shortArrayOf(1000, -2000, 3000, -4000)

        assertArrayEquals(samples, process(processor(AudioDspConfig(bassBoost = 0, virtualizer = 0)), samples))
    }

    /**
     * bs2b's feed is set so that at DC the far ear hears the near one exactly the preset's feed level
     * quieter, and a centred signal keeps its level.
     */
    @Test
    fun `crossfeed feeds a hard-left bass into the right ear at the preset's level`() {
        val preset = CrossfeedPreset.DEFAULT
        val hardLeft = ShortArray(4_000) { if (it % 2 == 0) 10_000 else 0 }

        val settled = process(processor(AudioDspConfig(crossfeed = preset)), hardLeft).takeLast(2)
        val feedDb = 20 * log10(settled[0].toDouble() / settled[1].toDouble())

        assertEquals(preset.feedDb, feedDb, 0.1)
    }

    @Test
    fun `crossfeed leaves a centred bass at its own level`() {
        val settled = process(
            processor(AudioDspConfig(crossfeed = CrossfeedPreset.JAN_MEIER)),
            ShortArray(4_000) { 10_000 },
        )

        assertEquals(10_000.0, settled.last().toDouble(), 5.0)
    }

    @Test
    fun `a flat band changes nothing`() {
        val samples = shortArrayOf(500, -500, 1500, -1500)
        val output = process(
            processor(AudioDspConfig(bands = listOf(ParametricBand(frequencyHz = 1_000)))),
            samples,
        )

        assertTrue(output.indices.all { abs(output[it] - samples[it]) == 0 })
    }

    /**
     * Truncation would drop half a step to nothing on every sample; under the dither it
     * survives as the average, the way a fade's last bits must.
     */
    @Test
    fun `a level below one step survives as the average instead of rounding away`() {
        val output = process(
            processor(AudioDspConfig(gainPercent = 50), ProcessingOutput.DITHERED_16),
            ShortArray(20_000) { 1 },
        )

        assertEquals(0.5, output.average(), 0.02)
    }

    /** The shaped noise reaches tens of steps; the limiter stops short of full scale so it never clips. */
    @Test
    fun `with noise shaping a full-scale sine stays off the rails`() {
        val processor = processor(AudioDspConfig(mono = true), ProcessingOutput.SHAPED_16)
        val sine = ShortArray(2 * SINE_FRAMES) { index ->
            (Short.MAX_VALUE * sin(2 * PI * 997 * (index / 2) / 48_000.0) * 1.02)
                .toInt().coerceIn(-Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val output = process(processor, sine)

        assertTrue(output.none { it == Short.MAX_VALUE || it == Short.MIN_VALUE })
    }

    @Test
    fun `a second of digital silence comes out as zeros`() {
        val processor = processor(AudioDspConfig(gainPercent = 50), ProcessingOutput.DITHERED_16)

        val output = process(processor, ShortArray(2 * 49_000))

        assertTrue(output.take(2 * 1_000).any { it != 0.toShort() })
        assertTrue(output.takeLast(2 * 1_000).all { it == 0.toShort() })
    }

    @Test
    fun `processed audio comes out a look-ahead late and whole`() {
        val processor = processor(AudioDspConfig(gainPercent = 50))
        val steps = DoubleArray(2 * 2_000) { (it / 2).toDouble() }

        val live = processSteps(processor, steps, drain = false)
        processor.queueEndOfStream()
        val drained = readSteps(processor)

        assertEquals(steps.size - 2 * LIMITER_DELAY_FRAMES, live.size)
        assertArrayEquals(steps.map { it / 2 }.toDoubleArray(), live + drained, 1e-3)
    }

    @Test
    fun `a chain turning neutral mid-stream hands on what it held before the untouched audio`() {
        val processor = processor(AudioDspConfig(gainPercent = 50))
        val first = processSteps(processor, DoubleArray(2 * 1_000) { 1_000.0 }, drain = false)

        settings.config = AudioDspConfig.NEUTRAL
        val second = processSteps(processor, DoubleArray(2 * (RAMP_FRAMES + 1_000)) { 3_000.0 }, drain = false)
        val third = processSteps(processor, DoubleArray(2 * 1_000) { 3_000.0 }, drain = false)

        assertEquals(2 * (RAMP_FRAMES + 3_000), first.size + second.size + third.size)
        assertTrue(second.take(2 * LIMITER_DELAY_FRAMES).all { abs(it - 500.0) < 1e-3 })
        assertTrue(third.all { it == 3_000.0 })
    }

    @Test
    fun `a stream that continues the drained one keeps the filters running`() {
        val processor = processor(lowShelfCut)
        processSteps(processor, DoubleArray(2 * 2_000) { 10_000.0 })

        processor.configure(stereo)
        processor.continuesStream = true
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val next = processSteps(processor, DoubleArray(2 * 2_000) { 10_000.0 })

        assertEquals(2512.0, next.first(), 30.0)
    }

    @Test
    fun `a stream after a seek starts the filters over`() {
        val processor = processor(lowShelfCut)
        processSteps(processor, DoubleArray(2 * 2_000) { 10_000.0 })

        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val next = processSteps(processor, DoubleArray(2 * 2_000) { 10_000.0 })

        assertTrue(next.first() > 5_000.0)
    }

    @Test
    fun `a moved slider mid-stream sounds, once it has glided, as if the chain had started with it`() {
        val boost = AudioDspConfig(bands = listOf(ParametricBand(frequencyHz = 440, gainMb = 600, q = 1f)))
        val moved = boost.copy(balance = 40, gainPercent = 80)
        val first = DoubleArray(2 * 2_000) { 8_000.0 * sin(2 * PI * 440 * (it / 2) / 48_000) }
        val second = DoubleArray(2 * 4_000) { 8_000.0 * sin(2 * PI * 440 * (it / 2 + 2_000) / 48_000) }

        val changing = processor(boost)
        val heard = processSteps(changing, first, drain = false) + run {
            settings.config = moved
            processSteps(changing, second)
        }
        val fresh = processor(moved)
        val expected = processSteps(fresh, first, drain = false) + processSteps(fresh, second)

        val glided = first.size + 2 * RAMP_FRAMES
        assertArrayEquals(expected.drop(glided).toDoubleArray(), heard.drop(glided).toDoubleArray())
    }

    /** Each move of a slider is a new config; stepping to it would click on every one. */
    @Test
    fun `a balance moved mid-stream glides to its new level`() {
        val right = levelsAcrossMove(AudioDspConfig(balance = AudioDspConfig.MIN_BALANCE), 10_000.0, 10_000.0)
            .map { it[1] }

        assertGlides(right, from = 10_000.0, to = 0.0, maxStep = 10_000.0 / RAMP_FRAMES)
    }

    @Test
    fun `an output gain moved mid-stream glides to its new level`() {
        val left = levelsAcrossMove(AudioDspConfig(gainPercent = 50), 10_000.0, 10_000.0).map { it[0] }

        assertGlides(left, from = 10_000.0, to = 5_000.0, maxStep = 5_000.0 / RAMP_FRAMES)
    }

    /** The width and its headroom glide together, so the level curves; it still never jumps. */
    @Test
    fun `a virtualizer moved mid-stream glides to its new width`() {
        val left = levelsAcrossMove(AudioDspConfig(virtualizer = full), 10_000.0, -10_000.0).map { it[0] }

        val widened = 10_000.0 * 1.8 / ((1 + 1.8) / 2)
        assertGlides(left, from = 10_000.0, to = widened, maxStep = 2 * (widened - 10_000.0) / RAMP_FRAMES)
    }

    @Test
    fun `a balance moved before a seek lands at once`() {
        val processor = processor()
        processSteps(processor, DoubleArray(2 * 1_000) { 10_000.0 })

        settings.config = AudioDspConfig(balance = AudioDspConfig.MIN_BALANCE)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val output = processSteps(processor, DoubleArray(2 * 1_000) { 10_000.0 })

        assertTrue(output.filterIndexed { index, _ -> index % 2 == 1 }.all { it == 0.0 })
    }

    /**
     * Every frame of a constant stereo stream, the processing moved from neutral to [moved] after
     * [STEADY_FRAMES] and run for a ramp and as long again.
     */
    private fun levelsAcrossMove(moved: AudioDspConfig, left: Double, right: Double): List<DoubleArray> {
        val processor = processor()
        val steady = processSteps(processor, stereoFrames(STEADY_FRAMES, left, right), drain = false)
        settings.config = moved
        val output = steady + processSteps(processor, stereoFrames(2 * RAMP_FRAMES, left, right))
        return output.toList().chunked(2) { it.toDoubleArray() }
    }

    private fun stereoFrames(count: Int, left: Double, right: Double) =
        DoubleArray(2 * count) { if (it % 2 == 0) left else right }

    private fun assertGlides(levels: List<Double>, from: Double, to: Double, maxStep: Double) {
        assertEquals(from, levels[STEADY_FRAMES - 1], 0.01)
        assertEquals(to, levels[STEADY_FRAMES + RAMP_FRAMES], 0.01)
        assertEquals(to, levels.last(), 0.01)
        val largestStep = levels.zipWithNext { previous, next -> abs(next - previous) }.max()
        assertTrue(largestStep <= maxStep * 1.001) { "Stepped by $largestStep, more than $maxStep" }
    }

    @Test
    fun `a stream at another rate gets filters built for that rate`() {
        val boost = AudioDspConfig(bands = listOf(ParametricBand(frequencyHz = 1_000, gainMb = 600, q = 1f)))
        val steps = DoubleArray(2 * 2_000) { 8_000.0 * sin(2 * PI * 1_000 * (it / 2) / 44_100) }
        val other = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)

        val processor = processor(boost)
        processSteps(processor, steps)
        processor.configure(other)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val resumed = processSteps(processor, steps)
        val fresh = AudioDspProcessor(settings, replayGain).apply {
            configure(other)
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }

        assertArrayEquals(processSteps(fresh, steps), resumed)
    }

    private val lowShelfCut = AudioDspConfig(
        bands = listOf(
            ParametricBand(frequencyHz = 1_000, gainMb = -1_200, q = FLAT_SHELF_Q, shape = BandShape.LOW_SHELF),
        ),
    )

    /** At 16 bits the dither moves exact values by up to a step; in float they are only rounded here. */
    private fun assertClose(expected: ShortArray, actual: ShortArray) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals(expected[it].toDouble(), actual[it].toDouble(), 1.0) }
    }

    private companion object {
        /** The shelf slope with no overshoot above its own gain. */
        const val FLAT_SHELF_Q = 0.707f
        const val SINE_FRAMES = 9_600
        const val SINE_PEAK = 26_000.0
        const val STEP = 32_768.0

        /** 50 ms at 48 kHz. */
        const val RAMP_FRAMES = 2_400
        const val STEADY_FRAMES = 100

        /** 5 ms of look-ahead at 48 kHz plus the true-peak detector's frames. */
        const val LIMITER_DELAY_FRAMES = 240 + TruePeakDetector.LATENCY
    }
}
