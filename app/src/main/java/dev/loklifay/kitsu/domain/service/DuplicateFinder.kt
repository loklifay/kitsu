package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.search.foldForMatching
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.toHex
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Same recording twice: by tags (the same song ripped at another bitrate) or by content (only
 * byte-identical files, safe to delete from without listening).
 */
@Singleton
class DuplicateFinder @Inject constructor() {

    /**
     * Same title, artist and near-enough length; [toleranceMs] separates a radio edit.
     * Paired in Kotlin: SQLite folds ASCII case only, so «Кино» and «КИНО» do not meet in a self-join.
     */
    fun groupByTags(
        tracks: List<Track>,
        toleranceMs: Long = Constants.DUPLICATE_DURATION_TOLERANCE_MS,
    ): List<List<Track>> = tracks
        // A cue track shares its file, so it can neither be told apart by it nor deleted alone.
        .filter { it.ownsFile }
        // Folded, not lower-cased: «Ёлка»/«Елка», "Björk"/"Bjork" and tagger punctuation must match.
        .groupBy { it.title.foldForMatching() to it.artist.foldForMatching() }
        .values
        .flatMap { sameTags -> splitByDuration(sameTags, toleranceMs) }
        .filter { it.size > 1 }
        .map { group -> group.sortedByDescending { it.bitrate ?: 0 } }
        .sortedBy { it.first().title.toSortKey() }

    /** Cuts a same-tags group wherever the next-longest track is more than [toleranceMs] away. */
    private fun splitByDuration(tracks: List<Track>, toleranceMs: Long): List<List<Track>> {
        if (tracks.size == 1) return listOf(tracks)
        val runs = mutableListOf<MutableList<Track>>()
        for (track in tracks.sortedBy { it.duration }) {
            val current = runs.lastOrNull()
            if (current == null || track.duration - current.last().duration > toleranceMs) {
                runs += mutableListOf(track)
            } else {
                current += track
            }
        }
        return runs
    }

    /**
     * Byte-identical files: only files sharing a size are read, [partialHash] cheaply drops early differences,
     * and every group is confirmed by a full hash.
     */
    suspend fun groupByContent(
        tracks: List<Track>,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<List<Track>> {
        val bySize = tracks
            .filter { it.fileSize > 0 && it.ownsFile }
            .groupBy { it.fileSize }
            .values
            .filter { it.size > 1 }
        val total = bySize.sumOf { it.size }
        var done = 0
        val settle: suspend (Int) -> Unit = { count ->
            done += count
            onProgress(done, total)
        }

        val groups = mutableListOf<List<Track>>()
        for (sameSize in bySize) {
            val suspects = sameSize.hashedBy { partialHash(it) }
            settle(sameSize.size - suspects.sumOf { it.size })
            for (suspect in suspects) {
                val confirmed = suspect.hashedBy { fullHash(it) }
                settle(suspect.size)
                groups += confirmed
            }
        }
        return groups
            .map { group -> group.sortedBy { it.filePath } }
            .sortedBy { it.first().title.toSortKey() }
    }

    /** Reads the copies in full again: a file may have changed since the search. */
    suspend fun stillIdentical(copies: List<Track>): Boolean = identicalVersions(copies) != null

    /**
     * The version of each copy, by path, when they are still the same bytes, or null. A delete checks these
     * again under each file's hold, so a copy rewritten after this check is never taken.
     */
    suspend fun identicalVersions(copies: List<Track>): Map<String, FileVersion>? {
        if (copies.size < 2) return null
        val before = copies.associate { it.filePath to FileVersion.of(File(it.filePath)) }
        if (copies.hashedBy { fullHash(it) }.singleOrNull()?.size != copies.size) return null
        return before.takeIf { versions -> versions.all { (path, version) -> FileVersion.of(File(path)) == version } }
    }

    /** The groups of two or more that [hash] puts together; an unreadable file joins none. */
    private suspend fun List<Track>.hashedBy(hash: suspend (File) -> String?): List<List<Track>> {
        val byHash = mutableMapOf<String, MutableList<Track>>()
        for (track in this) {
            currentCoroutineContext().ensureActive()
            hash(File(track.filePath))?.let { byHash.getOrPut(it) { mutableListOf() }.add(track) }
        }
        return byHash.values.filter { it.size > 1 }
    }

    /** Head and tail chunks salted with the length: tells most different files apart without a full read. */
    fun partialHash(file: File): String? = fingerprint(file) { digest ->
        RandomAccessFile(file, "r").use { access ->
            val length = access.length()
            val chunk = ByteArray(CHUNK_BYTES)
            val head = minOf(length, CHUNK_BYTES.toLong()).toInt()
            access.readFully(chunk, 0, head)
            digest.update(chunk, 0, head)
            val tail = minOf(length - head, CHUNK_BYTES.toLong()).toInt()
            access.seek(length - tail)
            access.readFully(chunk, 0, tail)
            digest.update(chunk, 0, tail)
        }
    }

    /** Every byte, salted with the length like [partialHash]; a cancelled search stops mid-file. */
    suspend fun fullHash(file: File): String? = fingerprint(file) { digest ->
        file.inputStream().use { stream ->
            val buffer = ByteArray(CHUNK_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = stream.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
    }

    private inline fun fingerprint(file: File, read: (MessageDigest) -> Unit): String? = try {
        if (!file.isFile) {
            null
        } else {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(file.length().toString().toByteArray())
            read(digest)
            digest.digest().toHex()
        }
    } catch (e: IOException) {
        KitsuLog.i(TAG, "Cannot fingerprint ${file.name}: ${e.message}")
        null
    } catch (e: SecurityException) {
        KitsuLog.i(TAG, "Cannot fingerprint ${file.name}: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "DuplicateFinder"
        const val CHUNK_BYTES = 64 * 1024
    }
}
