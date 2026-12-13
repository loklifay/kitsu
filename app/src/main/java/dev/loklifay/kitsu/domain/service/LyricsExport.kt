package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Writes a track's `.lrc` beside its file as the row names it now; the path is reread under the file's hold. */
@Singleton
class LyricsExport @Inject constructor(
    private val trackDao: TrackDao,
    private val fileMutations: FileMutations,
    private val localLyrics: LocalLyrics,
) {

    /** The `.lrc` written; null when the track is gone, its file is missing or a cue image, or the write failed. */
    suspend fun write(trackId: Long, lrc: String): String? =
        writeBeside(trackId) { row -> localLyrics.writeSidecar(row.filePath, lrc) }

    /** [write] only where no `.lrc` exists and the row is still the song the lyrics of [track] were found for. */
    suspend fun writeIfAbsent(track: Track, lrc: String): String? = writeBeside(track.id) { row ->
        if (row.isVersionOf(track)) localLyrics.writeSidecarIfAbsent(row.filePath, lrc) else null
    }

    private suspend fun writeBeside(trackId: Long, write: suspend (row: TrackEntity) -> String?): String? {
        repeat(MAX_ATTEMPTS) {
            val path = rowOf(trackId)?.filePath ?: return null
            var moved = false
            val written = fileMutations.of(File(path)) {
                val row = rowOf(trackId)
                when (row?.filePath) {
                    null -> null

                    path -> if (File(path).exists()) write(row) else null

                    // Moved while this waited for the file: the next attempt goes after its new path.
                    else -> null.also { moved = true }
                }
            }
            if (!moved) return written
        }
        return null
    }

    private suspend fun rowOf(trackId: Long): TrackEntity? = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }

    /** Same title, artist and length, as in the lyrics cache key; an unknown length matches any. */
    private fun TrackEntity.isVersionOf(track: Track): Boolean = lyricsCacheKey(title) == lyricsCacheKey(track.title) &&
        lyricsCacheKey(artist) == lyricsCacheKey(track.artist) &&
        (track.duration <= 0 || abs(duration - track.duration) <= VERSION_TOLERANCE_MS)

    private companion object {
        /** A file moved more often than this while the export waited for it gets no `.lrc`. */
        const val MAX_ATTEMPTS = 3
    }
}
