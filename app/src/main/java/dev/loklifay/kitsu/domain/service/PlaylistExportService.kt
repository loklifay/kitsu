package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.util.requireOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

enum class PlaylistFormat(val extension: String, val mimeType: String) {
    M3U("m3u", "audio/x-mpegurl"),
    M3U8("m3u8", "audio/x-mpegurl"),
    PLS("pls", "audio/x-scpls"),
}

@Singleton
class PlaylistExportService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playlistRepository: PlaylistRepository,
) {

    suspend fun exportPlaylist(playlistId: Long, uri: Uri, format: PlaylistFormat) {
        exportTracks(playlistRepository.getTracksForPlaylist(playlistId).first(), uri, format)
    }

    /**
     * For smart playlists, whose contents are computed. Written line by line: a whole-library list is never
     * built as one string.
     */
    suspend fun exportTracks(tracks: List<Track>, uri: Uri, format: PlaylistFormat) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.requireOutputStream(uri)
        // UTF-8: the Latin-1 default of .m3u/.pls cannot hold Cyrillic. The importer tries UTF-8 first.
        stream.bufferedWriter(Charsets.UTF_8).use { writer ->
            when (format) {
                PlaylistFormat.M3U, PlaylistFormat.M3U8 -> writer.writeM3U(tracks)
                PlaylistFormat.PLS -> writer.writePLS(tracks)
            }
        }
    }

    private fun Appendable.writeM3U(tracks: List<Track>) {
        appendLine("#EXTM3U")
        appendLine("#EXTENC:UTF-8")
        for (track in tracks) {
            val durationSec = track.duration / 1000
            appendLine("#EXTINF:$durationSec,${track.artist} - ${track.title}")
            appendLine(track.filePath)
        }
    }

    private fun Appendable.writePLS(tracks: List<Track>) {
        appendLine("[playlist]")
        tracks.forEachIndexed { index, track ->
            val num = index + 1
            appendLine("File$num=${track.filePath}")
            appendLine("Title$num=${track.artist} - ${track.title}")
            appendLine("Length$num=${track.duration / 1000}")
        }
        appendLine("NumberOfEntries=${tracks.size}")
        appendLine("Version=2")
    }
}
