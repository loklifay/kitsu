package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.DecodeSpan
import dev.loklifay.kitsu.util.KeyedMutex
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.PcmEncoding
import dev.loklifay.kitsu.util.decodePcm
import dev.loklifay.kitsu.util.md5Hex
import dev.loklifay.kitsu.util.withAudioDecoder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Per-bar RMS waveforms (0..1); the [Constants.WAVEFORM_BAR_COUNT] ones are cached in RAM and on disk.
 * A decode waits for a [DecodeAdmission] slot at the caller's priority; only [playingWaveform] decodes at once.
 */
@Singleton
class WaveformCacheService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    userPreferencesRepository: UserPreferencesRepository,
    private val admission: DecodeAdmission,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Max on-disk cache size in MB, kept in sync with the user setting. */
    @Volatile
    private var maxCacheSizeMb: Int = DEFAULT_WAVEFORM_CACHE_SIZE_MB

    private val cacheDir: File by lazy { File(context.cacheDir, Constants.WAVEFORM_CACHE_DIR) }

    private val ramCache = LruCache<String, FloatArray>(RAM_CACHE_ENTRIES)

    /** Bytes in [cacheDir], [UNKNOWN_CACHE_SIZE] until measured; guarded by [cacheMutex] against concurrent sweeps. */
    private var cacheBytes: Long = UNKNOWN_CACHE_SIZE
    private val cacheMutex = Mutex()

    // The player and the generation worker can ask for the same track at once; the second waits.
    // Taken inside the decode slot: a caller waiting for a slot must not hold a key the playing track needs.
    private val decoding = KeyedMutex<String>()

    init {
        scope.launch {
            userPreferencesRepository.performancePreferences
                .map { it.waveformCacheSizeMb }
                .distinctUntilChanged()
                .collect { maxCacheSizeMb = it }
        }
    }

    /** Normalized peaks (0..1) for a track from the cache, else decoded and cached; null on failure. */
    suspend fun getWaveform(filePath: String, span: DecodeSpan, priority: Priority): FloatArray? =
        waveform(filePath, span, priority)

    /** [getWaveform] for the track that is playing: it decodes beside the player, outside the admission. */
    suspend fun playingWaveform(filePath: String, span: DecodeSpan): FloatArray? = waveform(filePath, span, null)

    private suspend fun waveform(filePath: String, span: DecodeSpan, priority: Priority?): FloatArray? =
        withContext(Dispatchers.IO) {
            // A radio stream carries no path and an external file may be a content URI: neither is a decode failure.
            if (!File(filePath).isFile) return@withContext null
            val hash = cacheKey(File(filePath), span)
            cached(hash)?.let { return@withContext it }
            if (failedFile(hash).exists()) return@withContext null

            admitted(priority) {
                decoding.withLock(hash) {
                    cached(hash)?.let { return@withLock it }
                    val waveform = extractWaveforms(filePath, listOf(Constants.WAVEFORM_BAR_COUNT), span)?.single()
                    if (waveform == null) {
                        markFailed(hash)
                    } else {
                        writeToDisk(hash, waveform)
                        ramCache.put(hash, waveform)
                    }
                    waveform
                }
            }
        }

    private suspend fun <T> admitted(priority: Priority?, block: suspend () -> T): T =
        if (priority == null) block() else admission.withSlot(priority, block)

    /** What the cache already holds for the file as it is now; never decodes. */
    suspend fun cachedWaveform(filePath: String): FloatArray? = withContext(Dispatchers.IO) {
        File(filePath).takeIf { it.isFile }?.let { cached(cacheKey(it)) }
    }

    /**
     * Stores a waveform worked out without a decode (a trim's output, cut from its source's) under
     * the file as it is now. Anything but the standard bar count is ignored: it could not be read back.
     */
    suspend fun store(filePath: String, waveform: FloatArray) = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.isFile || waveform.size != Constants.WAVEFORM_BAR_COUNT) return@withContext
        val hash = cacheKey(file)
        writeToDisk(hash, waveform)
        ramCache.put(hash, waveform)
    }

    /**
     * A waveform [barCount] bars long for the trim editor's zoomed view. Decoded fresh and not cached:
     * the cache holds the single resolution that lists and the player bar draw.
     */
    suspend fun getDetailedWaveform(filePath: String, barCount: Int, priority: Priority): FloatArray? =
        withContext(Dispatchers.IO) {
            if (!File(filePath).isFile || failedFile(cacheKey(File(filePath))).exists()) return@withContext null
            admission.withSlot(priority) { extractWaveforms(filePath, listOf(barCount))?.single() }
        }

    /**
     * The cached waveform and one [barCount] bars long, for the trim editor. When the cache has none,
     * one decode yields both and the cached one is stored.
     */
    suspend fun getWaveformWithDetail(filePath: String, barCount: Int, priority: Priority): WaveformPair =
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.isFile) return@withContext WaveformPair(null, null)
            val hash = cacheKey(file)
            if (failedFile(hash).exists()) return@withContext WaveformPair(null, null)
            admission.withSlot(priority) { decodeWithDetail(filePath, hash, barCount) }
        }

    private suspend fun decodeWithDetail(filePath: String, hash: String, barCount: Int): WaveformPair =
        decoding.withLock(hash) {
            val cachedCoarse = cached(hash)
            val counts = if (cachedCoarse == null) listOf(Constants.WAVEFORM_BAR_COUNT, barCount) else listOf(barCount)
            val decoded = extractWaveforms(filePath, counts)
            if (cachedCoarse != null) return@withLock WaveformPair(cachedCoarse, decoded?.single())
            val coarse = decoded?.first()
            if (coarse == null) {
                markFailed(hash)
            } else {
                writeToDisk(hash, coarse)
                ramCache.put(hash, coarse)
            }
            WaveformPair(coarse, decoded?.last())
        }

    /**
     * The keys of everything on disk, read with one directory listing, a failed decode included,
     * so the generation pass does not try a file it cannot read on every run.
     */
    fun storedKeys(): Set<String> = cacheDir.list()
        ?.filter { it.endsWith(WAVEFORM_SUFFIX) || it.endsWith(FAILED_SUFFIX) }
        ?.mapTo(HashSet()) { it.substringBefore('.') }
        .orEmpty()

    fun clearCache() {
        ramCache.evictAll()
        cacheDir.listFiles()?.forEach { it.delete() }
        cacheBytes = UNKNOWN_CACHE_SIZE
    }

    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        cacheMutex.withLock { measureCacheBytes() }
    }

    private fun cached(hash: String): FloatArray? {
        ramCache.get(hash)?.let { return it }
        val file = waveformFile(hash)
        if (!file.exists()) return null
        val waveform = readFromDisk(file) ?: return null
        // Eviction goes by modification time, so a read is what keeps a waveform in use from going first.
        file.setLastModified(System.currentTimeMillis())
        ramCache.put(hash, waveform)
        return waveform
    }

    private fun waveformFile(hash: String) = File(cacheDir, "$hash$WAVEFORM_SUFFIX")

    private fun failedFile(hash: String) = File(cacheDir, "$hash$FAILED_SUFFIX")

    private fun markFailed(hash: String) {
        try {
            failedFile(hash).createNewFile()
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Failed to mark a waveform as undecodable", e, category = ErrorCategory.PLAYBACK)
        }
    }

    // Decoding arbitrary media: a codec can throw IO, state, argument or vendor-specific errors.
    // Any of them must degrade to "no waveform for this track", never take the app down.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun extractWaveforms(
        filePath: String,
        barCounts: List<Int>,
        span: DecodeSpan = DecodeSpan.WHOLE,
    ): List<FloatArray>? = try {
        withAudioDecoder(
            filePath,
            span,
            accepts = { it.durationMs() >= MIN_TRACK_DURATION_MS },
        ) { extractor, codec, format ->
            decodeBars(extractor, codec, format, format.durationMs(), barCounts, span).map(::smoothed)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.e(TAG, "Failed to extract waveform: $filePath", e, category = ErrorCategory.PLAYBACK)
        null
    }

    private fun MediaFormat.durationMs(): Long = getLong(MediaFormat.KEY_DURATION) / MICROS_PER_MILLI

    /**
     * Decodes the track once into per-bar RMS levels (0..1) at each of [barCounts], laid out on the decoder's output.
     */
    private suspend fun decodeBars(
        extractor: MediaExtractor,
        codec: MediaCodec,
        format: MediaFormat,
        durationMs: Long,
        barCounts: List<Int>,
        span: DecodeSpan,
    ): List<FloatArray> {
        val bars = barCounts.map(::BarAccumulator)
        val samplesPerBar = barCounts.mapTo(ArrayList()) { samplesPerBar(format, format, durationMs, it) }
        var samplesProcessed = 0L

        decodePcm(
            extractor,
            codec,
            span = span,
            onFormat = { output ->
                if (samplesProcessed == 0L) {
                    barCounts.forEachIndexed { i, count ->
                        samplesPerBar[i] = samplesPerBar(output, format, durationMs, count)
                    }
                }
            },
        ) { window, byteCount, encoding, _ ->
            var samples = 0
            bars.forEachIndexed { i, accumulator ->
                samples = accumulator.add(window, byteCount, encoding, samplesProcessed, samplesPerBar[i])
            }
            samplesProcessed += samples
            true
        }
        return bars.map(BarAccumulator::normalised)
    }

    private fun samplesPerBar(format: MediaFormat, fallback: MediaFormat, durationMs: Long, barCount: Int): Long {
        fun integer(key: String) = (if (format.containsKey(key)) format else fallback).getInteger(key)
        val sampleRate = integer(MediaFormat.KEY_SAMPLE_RATE)
        val channelCount = integer(MediaFormat.KEY_CHANNEL_COUNT)
        val totalSamples = (sampleRate.toLong() * channelCount * durationMs) / MILLIS_PER_SECOND
        return (totalSamples / barCount).coerceAtLeast(1)
    }

    /** Light 3-tap smoothing so single loud samples do not spike a bar. */
    private fun smoothed(peaks: FloatArray): FloatArray = FloatArray(peaks.size) { i ->
        val prev = if (i > 0) peaks[i - 1] else peaks[i]
        val next = if (i < peaks.lastIndex) peaks[i + 1] else peaks[i]
        prev * SMOOTHING_SIDE + peaks[i] * SMOOTHING_CENTRE + next * SMOOTHING_SIDE
    }

    /** Written beside its final name and renamed into place, so a reader never meets half a file. */
    private suspend fun writeToDisk(hash: String, waveform: FloatArray) {
        val target = waveformFile(hash)
        val partial = File(cacheDir, "$hash$PARTIAL_SUFFIX")
        try {
            // The system clears the cache folder itself when storage runs low.
            cacheDir.mkdirs()
            partial.outputStream().use { out ->
                val buffer = ByteBuffer.allocate(waveform.size * BYTES_PER_FLOAT)
                    .order(ByteOrder.LITTLE_ENDIAN)
                buffer.asFloatBuffer().put(waveform)
                out.write(buffer.array())
            }
            if (!partial.renameTo(target)) throw IOException("Could not move ${partial.name} into place")
        } catch (e: IOException) {
            partial.delete()
            KitsuLog.w(TAG, "Failed to write waveform cache", e, category = ErrorCategory.PLAYBACK)
            return
        }
        registerWrite(allocatedBytes(target.length()))
    }

    private fun readFromDisk(file: File): FloatArray? {
        return try {
            val bytes = file.readBytes()
            val floatCount = bytes.size / BYTES_PER_FLOAT
            if (floatCount != Constants.WAVEFORM_BAR_COUNT) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val waveform = FloatArray(floatCount)
            buffer.asFloatBuffer().get(waveform)
            waveform
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Failed to read waveform cache", e, category = ErrorCategory.PLAYBACK)
            null
        }
    }

    /** Measures the directory and re-anchors [cacheBytes] on the result. Call under [cacheMutex]. */
    private fun measureCacheBytes(): Long {
        val total = cacheDir.listFiles()?.sumOf { allocatedBytes(it.length()) } ?: 0L
        cacheBytes = total
        return total
    }

    /** Books a new file against the budget and evicts the least recently used once exceeded; the size is tracked. */
    private suspend fun registerWrite(writtenBytes: Long) = cacheMutex.withLock {
        val maxBytes = maxCacheSizeMb * BYTES_PER_MB
        cacheBytes = if (cacheBytes < 0) measureCacheBytes() else cacheBytes + writtenBytes
        if (cacheBytes <= maxBytes) return@withLock

        val files = cacheDir.listFiles() ?: return@withLock
        var totalSize = files.sumOf { allocatedBytes(it.length()) }
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalSize <= maxBytes * CACHE_SWEEP_TARGET) break
            totalSize -= allocatedBytes(file.length())
            file.delete()
        }
        cacheBytes = totalSize
    }

    companion object {
        /**
         * Cache key for a file or a cue track's [span]; size and mtime are folded in so an in-place re-encode misses.
         */
        fun cacheKey(file: File, span: DecodeSpan = DecodeSpan.WHOLE): String {
            val identity = "${file.path}|${file.length()}|${file.lastModified()}"
            return if (span.isWhole) identity.md5Hex() else "$identity|${span.startUs}-${span.endUs}".md5Hex()
        }

        /** A file takes whole filesystem blocks: an 800-byte waveform still costs one of them. */
        private fun allocatedBytes(length: Long): Long = (length + FS_BLOCK_BYTES - 1) / FS_BLOCK_BYTES * FS_BLOCK_BYTES

        private const val TAG = "WaveformCache"
        private const val WAVEFORM_SUFFIX = ".wf"
        private const val FAILED_SUFFIX = ".fail"
        private const val PARTIAL_SUFFIX = ".part"
        private const val RAM_CACHE_ENTRIES = 100
        private const val DEFAULT_WAVEFORM_CACHE_SIZE_MB = 50
        private const val MIN_TRACK_DURATION_MS = 3000L
        private const val MICROS_PER_MILLI = 1000L
        private const val MILLIS_PER_SECOND = 1000L
        private const val BYTES_PER_FLOAT = 4
        private const val SMOOTHING_SIDE = 0.2f
        private const val SMOOTHING_CENTRE = 0.6f
        private const val BYTES_PER_MB = 1024L * 1024L
        private const val FS_BLOCK_BYTES = 4096L
        private const val UNKNOWN_CACHE_SIZE = -1L

        /** Evict down to this share of the limit so the next writes do not trigger a sweep again. */
        private const val CACHE_SWEEP_TARGET = 0.8
    }
}

/**
 * Per-bar sums of squared samples. A buffer is folded in runs that each stay inside one bar, so the
 * bar index is computed once per run, not per sample.
 */
internal class BarAccumulator(barCount: Int) {
    private val sums = DoubleArray(barCount)
    private val counts = LongArray(barCount)

    /** Folds [byteCount] bytes of [window] in; returns how many samples they held. */
    fun add(
        window: ByteBuffer,
        byteCount: Int,
        encoding: PcmEncoding,
        firstSampleIndex: Long,
        samplesPerBar: Long,
    ): Int {
        val sampleCount = encoding.sampleCount(minOf(byteCount, window.capacity()))
        var index = 0
        while (index < sampleCount) {
            val bar = ((firstSampleIndex + index) / samplesPerBar).coerceAtMost(sums.lastIndex.toLong()).toInt()
            val runEnd = if (bar == sums.lastIndex) {
                sampleCount
            } else {
                minOf(sampleCount.toLong(), (bar + 1) * samplesPerBar - firstSampleIndex).toInt()
            }
            var sum = 0.0
            for (i in index until runEnd) {
                val sample = encoding.sampleAt(window, i)
                sum += sample * sample
            }
            sums[bar] += sum
            counts[bar] += (runEnd - index).toLong()
            index = runEnd
        }
        return sampleCount
    }

    /** RMS per bar, scaled so the loudest bar is 1. */
    fun normalised(): FloatArray {
        val peaks = FloatArray(sums.size) { i ->
            if (counts[i] > 0) sqrt(sums[i] / counts[i]).toFloat() else 0f
        }
        val maxRms = peaks.maxOrNull() ?: 0f
        if (maxRms > 0f) {
            for (i in peaks.indices) peaks[i] = (peaks[i] / maxRms).coerceIn(0f, 1f)
        }
        return peaks
    }
}

/** The cached, standard-length waveform and a finer one; either is null when the file has none. */
class WaveformPair(val coarse: FloatArray?, val detailed: FloatArray?)
