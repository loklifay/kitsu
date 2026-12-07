package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackFileSource
import dev.loklifay.kitsu.util.uniqueFileName
import java.io.File

/** One file of a ZIP download: [path] on the device, [entryName] in the archive. */
internal data class WifiZipEntry(val path: String, val entryName: String)

/**
 * Where each file of [sources] goes in the archive, in order and once. A cue sheet binds its images by name,
 * so it travels with them in a folder named after theirs. The rest lies at the root; non-files are left out.
 */
internal fun zipLayout(sources: List<TrackFileSource>, isFile: (String) -> Boolean): List<WifiZipEntry> {
    val entries = ArrayList<WifiZipEntry>()
    val placed = HashSet<String>()
    // Root files and sheet folders share one namespace: an archive cannot hold "Album" as both.
    val rootNames = HashSet<String>()
    val sheetFolders = HashMap<String, String>()

    fun place(path: String, folder: String?) {
        if (!placed.add(path) || !isFile(path)) return
        val file = File(path)
        val entryName = if (folder == null) {
            uniqueFileName(file.nameWithoutExtension, file.extension) { it in rootNames }.also { rootNames += it }
        } else {
            "$folder/${file.name}"
        }
        entries += WifiZipEntry(path, entryName)
    }

    for (source in sources) {
        val sheet = source.cueSheet?.takeIf { it != source.filePath }
        if (sheet == null) {
            place(source.filePath, folder = null)
            continue
        }
        val folder = sheetFolders.getOrPut(sheet) {
            val sheetFile = File(sheet)
            val name = sheetFile.parentFile?.name.orEmpty().ifBlank { sheetFile.nameWithoutExtension }
            uniqueFileName(name, "") { it in rootNames }.also { rootNames += it }
        }
        place(source.filePath, folder)
        place(sheet, folder)
    }
    return entries
}
