package dev.loklifay.kitsu.domain.service

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spectrum frames from the audio sinks, stamped with track and position: the sinks run up to 0.75 s ahead of
 * the speaker, so readers ask for the playing position. Slots are reused; written from audio threads.
 */
@Singleton
class SpectrumFrames @Inject constructor() {

    /** Set while a visualiser is on screen; the sinks skip the analysis otherwise. */
    @Volatile
    var active: Boolean = false

    private val slots = Array(CAPACITY) { Slot() }
    private var written = 0L

    @Synchronized
    fun write(mediaId: String?, positionUs: Long, bands: FloatArray, waveform: FloatArray, bass: Float) {
        val slot = slots[(written % CAPACITY).toInt()]
        slot.sequence = ++written
        slot.mediaId = mediaId
        slot.positionUs = positionUs
        bands.copyInto(slot.bands)
        waveform.copyInto(slot.waveform)
        slot.bass = bass
    }

    /**
     * Copies the latest frame at or before [positionUs] of [mediaId] into the arrays; returns its bass level or null.
     */
    @Synchronized
    fun read(mediaId: String?, positionUs: Long, bands: FloatArray, waveform: FloatArray): Float? {
        var best: Slot? = null
        for (slot in slots) {
            val age = positionUs - slot.positionUs
            val playable = slot.sequence != 0L && slot.mediaId == mediaId && age in 0..MAX_AGE_US
            if (playable && (best == null || slot.positionUs > best.positionUs)) best = slot
        }
        best ?: return null
        best.bands.copyInto(bands)
        best.waveform.copyInto(waveform)
        return best.bass
    }

    @Synchronized
    fun clear() {
        slots.forEach { it.sequence = 0L }
    }

    private class Slot {
        var sequence = 0L
        var mediaId: String? = null
        var positionUs = 0L
        val bands = FloatArray(BAND_COUNT)
        val waveform = FloatArray(WAVEFORM_SIZE)
        var bass = 0f
    }

    companion object {
        const val BAND_COUNT = 32
        const val WAVEFORM_SIZE = 256

        /** Two sinks at thirty frames a second, a little over three seconds of each. */
        private const val CAPACITY = 200

        /** A frame older than this is audio that has already stopped: a pause, a stall, a cast. */
        private const val MAX_AGE_US = 150_000L
    }
}
