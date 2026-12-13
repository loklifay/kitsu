package dev.loklifay.kitsu.data.playlist

import dev.loklifay.kitsu.data.scanner.WINDOWS_1251
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Past this a picked file is no playlist: the longest real one is a few megabytes of paths. */
const val MAX_PLAYLIST_FILE_BYTES = 16L * 1024 * 1024

/** Reads M3U/M3U8, PLS and the CSV that Spotify exporters produce into a common shape. */
fun parsePlaylistFile(fileName: String, bytes: ByteArray): ParsedPlaylist {
    val content = bytes.decodePlaylistText().removePrefix(BOM)
    val format = detectFormat(fileName, content)
    val entries = when (format) {
        PlaylistFileFormat.PLS -> parsePls(content)
        PlaylistFileFormat.CSV -> parseCsvPlaylist(content)
        PlaylistFileFormat.M3U -> parseM3u(content)
    }
    return ParsedPlaylist(
        name = fileName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim(),
        format = format,
        entries = entries.filterNot { it.isEmpty },
    )
}

private fun detectFormat(fileName: String, content: String): PlaylistFileFormat {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    return when {
        content.trimStart().startsWith("[playlist]", ignoreCase = true) -> PlaylistFileFormat.PLS
        extension == "pls" -> PlaylistFileFormat.PLS
        extension == "csv" || extension == "tsv" -> PlaylistFileFormat.CSV
        looksLikeCsvHeader(content.lineSequence().firstOrNull()) -> PlaylistFileFormat.CSV
        else -> PlaylistFileFormat.M3U
    }
}

private fun looksLikeCsvHeader(line: String?): Boolean {
    if (line.isNullOrBlank()) return false
    val header = parseCsv(line, sniffDelimiter(line)).firstOrNull() ?: return false
    return header.size > 1 && header.any { columnRole(it) == CsvColumn.TITLE }
}

/** `#EXTINF:245,Кино - Группа крови` describes the line that follows it. */
private fun parseM3u(content: String): List<ImportedEntry> {
    val entries = mutableListOf<ImportedEntry>()
    var pending: ImportedEntry? = null

    for (raw in content.lineSequence()) {
        val line = raw.trim()
        when {
            line.isEmpty() -> Unit

            line.startsWith("#EXTINF:", ignoreCase = true) -> pending = parseExtInf(line)

            line.startsWith("#") -> Unit

            else -> {
                entries += (pending ?: ImportedEntry()).copy(filePath = line)
                pending = null
            }
        }
    }
    return entries
}

private fun parseExtInf(line: String): ImportedEntry {
    val payload = line.substringAfter(':')
    val seconds = payload.substringBefore(',').trim().toLongOrNull()
    val label = payload.substringAfter(',', "").trim()
    val (artist, title) = splitArtistTitle(label)
    return ImportedEntry(
        title = title,
        artist = artist,
        durationMs = seconds?.takeIf { it > 0 }?.times(MILLIS_PER_SECOND),
    )
}

private fun parsePls(content: String): List<ImportedEntry> {
    val byIndex = sortedMapOf<Int, ImportedEntry>()

    fun update(index: Int, transform: (ImportedEntry) -> ImportedEntry) {
        byIndex[index] = transform(byIndex[index] ?: ImportedEntry())
    }

    for (raw in content.lineSequence()) {
        val line = raw.trim()
        val key = line.substringBefore('=', "").trim().lowercase()
        val value = line.substringAfter('=', "").trim()
        val index = key.dropWhile { !it.isDigit() }.toIntOrNull()
        if (key.isEmpty() || value.isEmpty() || index == null) continue
        when {
            key.startsWith("file") -> update(index) { it.copy(filePath = value) }

            key.startsWith("title") -> update(index) {
                val (artist, title) = splitArtistTitle(value)
                it.copy(artist = artist, title = title)
            }

            key.startsWith("length") -> update(index) {
                it.copy(durationMs = value.toLongOrNull()?.takeIf { seconds -> seconds > 0 }?.times(MILLIS_PER_SECOND))
            }
        }
    }
    return byIndex.values.toList()
}

private enum class CsvColumn { TITLE, ARTIST, ALBUM, DURATION, PATH }

private fun parseCsvPlaylist(content: String): List<ImportedEntry> {
    val headerLine = content.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
    val rows = parseCsv(content, sniffDelimiter(headerLine))
    if (rows.isEmpty()) return emptyList()

    val header = rows.first()
    val columns = buildMap {
        // First column wins: Exportify writes "Album Name" long before "Album Genres".
        header.forEachIndexed { index, name -> columnRole(name)?.let { putIfAbsent(it, index) } }
    }
    if (CsvColumn.TITLE !in columns && CsvColumn.PATH !in columns) return emptyList()
    val durationUnitMs = columns[CsvColumn.DURATION]?.let { durationUnitMs(header[it]) }

    return rows.drop(1).map { row ->
        fun cell(column: CsvColumn) = columns[column]?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
        ImportedEntry(
            filePath = cell(CsvColumn.PATH),
            title = cell(CsvColumn.TITLE),
            artist = cell(CsvColumn.ARTIST),
            album = cell(CsvColumn.ALBUM),
            durationMs = cell(CsvColumn.DURATION)?.toDurationMs(durationUnitMs),
        )
    }
}

/** Exporters word headers differently (Exportify "Track Name", TuneMyMusic "Track name"); matched loosely. */
private fun columnRole(rawName: String): CsvColumn? {
    val name = rawName.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim()
    // "Album Artist Name(s)", "Album Release Date", "Track URI", "Artist Genres" are all traps.
    if (name.isEmpty() || name.startsWith("album artist")) return null
    if (IGNORED_WORDS.any { it in name }) return null
    return COLUMN_MATCHERS.firstOrNull { (_, matches) -> matches(name) }?.first
}

private val COLUMN_MATCHERS: List<Pair<CsvColumn, (String) -> Boolean>> = listOf(
    CsvColumn.TITLE to { name: String ->
        name in TITLE_NAMES || name.startsWith("track name") || name.startsWith("song name")
    },
    CsvColumn.ARTIST to { name: String -> name.startsWith("artist") },
    CsvColumn.ALBUM to { name: String -> name in ALBUM_NAMES },
    CsvColumn.DURATION to { name: String ->
        name.startsWith("duration") || name.startsWith("length") || name.startsWith("track duration")
    },
    CsvColumn.PATH to { name: String ->
        name.startsWith("path") || name.startsWith("location") || name.startsWith("file")
    },
)

/** The unit named in a header such as "Duration (ms)" or "duration_ms", in milliseconds; null when there is none. */
private fun durationUnitMs(rawName: String): Long? {
    val words = rawName.lowercase().split(NOT_LETTERS).map { it.removePrefix("duration").removePrefix("length") }
    return when {
        words.any { it in MILLISECOND_NAMES } -> 1L
        words.any { it in SECOND_NAMES } -> MILLIS_PER_SECOND
        else -> null
    }
}

/** A number in [unitMs] or `m:ss`. Without a unit, it is guessed from the size of the number. */
private fun String.toDurationMs(unitMs: Long?): Long? {
    toLongOrNull()?.let { return it * (unitMs ?: if (it > MAX_PLAUSIBLE_SECONDS) 1L else MILLIS_PER_SECOND) }
    val parts = split(':').mapNotNull { it.trim().toLongOrNull() }
    if (parts.size !in MIN_CLOCK_PARTS..MAX_CLOCK_PARTS) return null
    val seconds = parts.fold(0L) { total, part -> total * SECONDS_PER_MINUTE + part }
    return seconds * MILLIS_PER_SECOND
}

/** `Artist - Title`, the convention every exporter uses in a display label. */
internal fun splitArtistTitle(label: String): Pair<String?, String?> {
    if (label.isBlank()) return null to null
    val separator = SEPARATORS.firstNotNullOfOrNull { separator ->
        label.indexOf(separator).takeIf { it > 0 }?.let { it to separator.length }
    } ?: return null to label.trim()
    val (index, length) = separator
    val artist = label.take(index).trim()
    val title = label.substring(index + length).trim()
    return artist.ifBlank { null } to title.ifBlank { null }
}

/** Tries strict UTF-8 first (it validates itself), then Windows-1251. */
internal fun ByteArray.decodePlaylistText(): String {
    strictUtf8()?.let { return it }
    return String(this, WINDOWS_1251 ?: Charsets.ISO_8859_1)
}

private fun ByteArray.strictUtf8(): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(this))
        .toString()
} catch (_: CharacterCodingException) {
    null
}

private val IGNORED_WORDS = listOf("uri", "url", " id", "id ", "date", "genre", "image", "isrc")
private val TITLE_NAMES = setOf("title", "track", "name", "song", "track title")
private val ALBUM_NAMES = setOf("album", "album name")
private val NOT_LETTERS = Regex("[^a-z]+")
private val MILLISECOND_NAMES = setOf("ms", "msec", "millis", "milliseconds")
private val SECOND_NAMES = setOf("s", "sec", "secs", "seconds")

private val SEPARATORS = listOf(" — ", " – ", " - ", " -- ")
private const val BOM = "\uFEFF"
private const val MILLIS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L

/** `m:ss` or `h:mm:ss`; anything else is not a duration. */
private const val MIN_CLOCK_PARTS = 2
private const val MAX_CLOCK_PARTS = 3

/** Nothing is 10000 seconds long, so a number that big is already milliseconds. */
private const val MAX_PLAUSIBLE_SECONDS = 10_000L
