package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.isInsideFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Decides which files belong in the library; shared by the scanners, the prune and single-file adds.
 * [hideDotFolders] also hides what lies under a `.nomedia` folder, as MediaStore does.
 */
class LibraryScope(
    private val roots: List<String>? = null,
    private val excludedPaths: Set<String> = emptySet(),
    private val hideDotFolders: Boolean = true,
    private val hiddenFolderPatterns: List<Regex> = emptyList(),
) {
    // A library holds orders of magnitude more files than folders.
    private val folderVerdicts = ConcurrentHashMap<String, Boolean>()
    private val noMediaMarks = ConcurrentHashMap<String, Boolean>()

    fun admitsFolder(folderPath: String): Boolean = folderVerdicts.getOrPut(folderPath) {
        (roots == null || roots.any { isInsideFolder(folderPath, it) }) &&
            !isInsideExcluded(folderPath, excludedPaths) &&
            segmentsBelowVolume(folderPath).none(::isHiddenName) &&
            !(hideDotFolders && isUnderNoMedia(folderPath))
    }

    fun admitsFile(filePath: String): Boolean {
        val file = File(filePath)
        val folder = file.parent ?: return false
        return !(hideDotFolders && file.name.startsWith(".")) && admitsFolder(folder)
    }

    private fun isUnderNoMedia(folderPath: String): Boolean = generateSequence(folderPath) { File(it).parent }
        .takeWhile { segmentsBelowVolume(it).isNotEmpty() }
        .any { folder -> noMediaMarks.getOrPut(folder) { File(folder, NO_MEDIA).exists() } }

    private fun isHiddenName(name: String): Boolean =
        (hideDotFolders && name.startsWith(".") && name != "." && name != "..") ||
            hiddenFolderPatterns.any { it.matches(name) }

    companion object {
        /** Compiles the stored patterns, skipping malformed ones. */
        fun compilePatterns(patterns: List<String>): List<Regex> =
            patterns.filter { it.isNotBlank() }.mapNotNull { pattern ->
                compilePatternOrNull(pattern).also {
                    if (it == null) KitsuLog.w("LibraryScope", "Hidden-folder rule is not a valid pattern: $pattern")
                }
            }

        fun compilePatternOrNull(pattern: String): Regex? = try {
            Regex(pattern, RegexOption.IGNORE_CASE)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/**
 * The folder names a hidden-folder rule may judge: those below the storage volume, so a rule such
 * as `\d+` cannot hide `/storage/emulated/0` along with everything under it.
 */
internal fun segmentsBelowVolume(folderPath: String): List<String> {
    val segments = folderPath.split(File.separatorChar).filter { it.isNotEmpty() }
    return segments.drop(storageVolumeDepth(segments))
}

/** How many leading [segments] name the storage volume itself rather than a folder on it. */
internal fun storageVolumeDepth(segments: List<String>): Int = when {
    segments.size >= EMULATED_VOLUME_DEPTH && segments[0] == "storage" && segments[1] == "emulated" ->
        EMULATED_VOLUME_DEPTH

    segments.size >= REMOVABLE_VOLUME_DEPTH && segments[0] == "storage" -> REMOVABLE_VOLUME_DEPTH

    else -> 0
}

/** `/storage/emulated/<user>` */
private const val EMULATED_VOLUME_DEPTH = 3

/** `/storage/<volume id>` */
private const val REMOVABLE_VOLUME_DEPTH = 2

private const val NO_MEDIA = ".nomedia"

/** How many of [folderPaths] a hidden-folder [rule] would hide, judged the way [LibraryScope] judges. */
fun countFoldersHiddenBy(rule: Regex, folderPaths: List<String>): Int =
    folderPaths.count { path -> segmentsBelowVolume(path).any(rule::matches) }
