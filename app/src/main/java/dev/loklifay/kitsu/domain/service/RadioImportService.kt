package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.playlist.MAX_PLAYLIST_FILE_BYTES
import dev.loklifay.kitsu.data.playlist.ParsedPlaylist
import dev.loklifay.kitsu.data.playlist.parsePlaylistFile
import dev.loklifay.kitsu.data.repository.RadioRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.isPlayableStreamUrl
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.displayNameOf
import dev.loklifay.kitsu.util.readCapped
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Stations from an `.m3u`/`.pls` through the playlist parser. A stream has nothing to match in the
 * library, so there is no preview.
 */
@Singleton
class RadioImportService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val radioRepository: RadioRepository,
) {

    data class Result(val added: Int, val skipped: Int)

    /** Null when the file could not be read; an empty file gives a [Result] with zero counts. */
    suspend fun import(uri: Uri): Result? = withContext(Dispatchers.IO) {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readCapped(MAX_PLAYLIST_FILE_BYTES) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Cannot read $uri", e, category = ErrorCategory.FILE_SYSTEM)
            null
        } ?: return@withContext null
        val parsed = parsePlaylistFile(context.displayNameOf(uri) ?: uri.lastPathSegment.orEmpty(), bytes)

        var added = 0
        for (station in parsed.streamStations()) {
            if (radioRepository.addStation(station.name, station.url) != null) added++
        }
        Result(added = added, skipped = parsed.entries.size - added)
    }
}

data class ImportedStation(val name: String, val url: String)

/**
 * The entries that are streams. A blank name stays blank: the repository names such a station after its host.
 */
internal fun ParsedPlaylist.streamStations(): List<ImportedStation> = entries.mapNotNull { entry ->
    val url = entry.filePath?.trim().orEmpty()
    if (!isPlayableStreamUrl(url)) return@mapNotNull null
    ImportedStation(name = listOfNotNull(entry.artist, entry.title).joinToString(" - "), url = url)
}

private const val TAG = "RadioImportService"
