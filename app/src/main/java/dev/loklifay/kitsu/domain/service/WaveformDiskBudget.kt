package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.util.Constants
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [isFull]: no room is left for the library pass; played tracks still get waveforms. */
data class WaveformCacheUsage(val bytes: Long = 0, val isFull: Boolean = false)

/** Space taken by the waveform files in [directory] out of [limitMb], for both eviction and the library pass. */
internal class WaveformDiskBudget(private val directory: () -> File, private val limitMb: Flow<Int>) {

    /** Null until measured. Written under [mutex], which also serialises sweeps. */
    private val tracked = MutableStateFlow<Long?>(null)
    private val mutex = Mutex()

    /** Measured once per collection, then updated on every write. */
    val usage: Flow<WaveformCacheUsage> = flow {
        measure()
        emitAll(
            combine(tracked.filterNotNull(), limitMb) { bytes, limit ->
                WaveformCacheUsage(bytes, isFull = freeFiles(bytes, limit * BYTES_PER_MB) == 0)
            },
        )
    }

    /** Measures again, as the system clears the cache folder when storage runs low. */
    suspend fun measure(): Long = withContext(Dispatchers.IO) { mutex.withLock { measureLocked() } }

    suspend fun roomForPass(): Int = freeFiles(tracked.value ?: measure(), limitBytes())

    /** Records a new file and evicts the least recently used ones past the limit. */
    suspend fun registerWrite(length: Long) {
        val maxBytes = limitBytes()
        mutex.withLock {
            val bytes = tracked.value?.plus(allocatedBytes(length)) ?: measureLocked()
            tracked.value = if (bytes <= maxBytes) bytes else sweep(maxBytes)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory().listFiles()?.forEach { it.delete() }
            tracked.value = 0L
        }
    }

    private suspend fun limitBytes(): Long = limitMb.first() * BYTES_PER_MB

    private fun measureLocked(): Long {
        val total = directory().listFiles()?.sumOf { allocatedBytes(it.length()) } ?: 0L
        tracked.value = total
        return total
    }

    /** Empty files stay: they mark failed decodes and take no space. */
    private fun sweep(maxBytes: Long): Long {
        val files = directory().listFiles().orEmpty().filter { it.length() > 0 }
        var totalSize = files.sumOf { allocatedBytes(it.length()) }
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalSize <= sweptBytes(maxBytes)) break
            totalSize -= allocatedBytes(file.length())
            file.delete()
        }
        return totalSize
    }

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
        const val FS_BLOCK_BYTES = 4096L
        const val WAVEFORM_BYTES = Constants.WAVEFORM_BAR_COUNT.toLong() * Float.SIZE_BYTES

        /** Share of the limit a sweep evicts down to, so that the next writes do not start another. */
        const val SWEEP_TARGET = 0.8

        fun sweptBytes(maxBytes: Long): Long = (maxBytes * SWEEP_TARGET).toLong()

        /** A file takes whole filesystem blocks. */
        fun allocatedBytes(length: Long): Long = (length + FS_BLOCK_BYTES - 1) / FS_BLOCK_BYTES * FS_BLOCK_BYTES

        /** The pass stops at the eviction target: files past it would be evicted and decoded again on every launch. */
        fun freeFiles(usedBytes: Long, maxBytes: Long): Int =
            ((sweptBytes(maxBytes) - usedBytes) / allocatedBytes(WAVEFORM_BYTES)).toInt().coerceAtLeast(0)
    }
}
