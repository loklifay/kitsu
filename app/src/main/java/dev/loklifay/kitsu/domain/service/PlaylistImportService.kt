package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.playlist.ImportMatch
import dev.loklifay.kitsu.data.playlist.ImportedEntry
import dev.loklifay.kitsu.data.playlist.MAX_PLAYLIST_FILE_BYTES
import dev.loklifay.kitsu.data.playlist.MatchConfidence
import dev.loklifay.kitsu.data.playlist.PlaylistFileFormat
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.data.playlist.parsePlaylistFile
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.util.displayNameOf
import dev.loklifay.kitsu.util.readCapped
import dev.loklifay.kitsu.util.requireOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ParsedImport(val suggestedName: String, val format: PlaylistFileFormat, val matches: List<ImportMatch>) {
    val matchedCount: Int get() = matches.count { it.track != null }
    val unmatched: List<ImportedEntry> get() = matches.filter { it.track == null }.map { it.entry }
    val uncertainCount: Int get() = matches.count { it.confidence == MatchConfidence.MEDIUM }
}

/**
 * Reads a playlist file and resolves its entries against the library. Writes nothing to the database;
 * the import screen decides what to keep.
 */
@Singleton
class PlaylistImportService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackRepository: TrackRepository,
    private val playlistRepository: PlaylistRepository,
) {

    suspend fun parse(uri: Uri): ParsedImport = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readCapped(MAX_PLAYLIST_FILE_BYTES) }
            ?: error("Cannot read $uri")
        val fileName = context.displayNameOf(uri) ?: uri.lastPathSegment.orEmpty()
        val parsed = parsePlaylistFile(fileName, bytes)

        val library = trackRepository.getTrackList()
        val matches = withContext(Dispatchers.Default) {
            TrackMatcher(library).matchAll(parsed.entries)
        }
        val name = parsed.name.ifBlank { context.getString(R.string.playlist_default_name) }
        ParsedImport(name, parsed.format, matches)
    }

    suspend fun createPlaylist(name: String, trackIds: List<Long>): Long =
        playlistRepository.createWithEntries(name, trackIds)

    suspend fun addToExisting(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isNotEmpty()) playlistRepository.addTracksToPlaylist(playlistId, trackIds)
    }

    /** Writes the entries that matched no library track, so the list can be taken where they exist. */
    suspend fun exportUnmatched(uri: Uri, entries: List<ImportedEntry>) = withContext(Dispatchers.IO) {
        val text = entries.joinToString(separator = "\n") { entry ->
            listOfNotNull(entry.artist, entry.title, entry.album)
                .joinToString(" — ")
                .ifBlank { entry.filePath.orEmpty() }
        }
        context.contentResolver.requireOutputStream(uri).use { it.write(text.toByteArray()) }
    }
}
