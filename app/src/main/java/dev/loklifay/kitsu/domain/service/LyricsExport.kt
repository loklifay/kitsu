package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Writes a track's `.lrc` beside its file as the row names it now; the path is reread under the file's hold. */
@Singleton
class LyricsExport @Inject constructor(
    private val trackDao: TrackDao,
    private val fileMutations: FileMutations,
    private val localLyrics: LocalLyrics,
) {

    /** The `.lrc` written; null when the track is gone, its file is missing or a cue image, or the write failed. */
    suspend fun write(trackId: Long, lrc: String): String? {
        repeat(MAX_ATTEMPTS) {
            val path = pathOf(trackId) ?: return null
            var moved = false
            val written = fileMutations.of(File(path)) {
                when (pathOf(trackId)) {
                    null -> null

                    path -> if (File(path).exists()) localLyrics.writeSidecar(path, lrc) else null

                    // Moved while this waited for the file: the next attempt goes after its new path.
                    else -> null.also { moved = true }
                }
            }
            if (!moved) return written
        }
        return null
    }

    private suspend fun pathOf(trackId: Long): String? =
        trackDao.getTrackById(trackId)?.takeIf { it.cue == null }?.filePath

    private companion object {
        /** A file moved more often than this while the export waited for it gets no `.lrc`. */
        const val MAX_ATTEMPTS = 3
    }
}
