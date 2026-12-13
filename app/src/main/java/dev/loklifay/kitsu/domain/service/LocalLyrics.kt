package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.moveFile
import dev.loklifay.kitsu.util.readCapped
import dev.loklifay.kitsu.util.writeAtomically
import dev.loklifay.kitsu.util.writeIfAbsent
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import org.jaudiotagger.tag.FieldKey

/**
 * The lyrics a track brings with it: an `.lrc` beside the file, then the text in its own tags
 * (ID3 `USLT`, the Vorbis `LYRICS` comment, MP4 `©lyr`). Blocking, so never on the main thread.
 */
@Singleton
class LocalLyrics @Inject constructor(private val fileMutations: FileMutations) {

    fun sidecar(audioPath: String): File? {
        val audioFile = File(audioPath)
        val parentDir = audioFile.parentFile ?: return null
        val baseName = audioFile.nameWithoutExtension
        val exactMatch = File(parentDir, "$baseName.lrc")
        if (exactMatch.exists()) return exactMatch
        return parentDir.listFiles()?.firstOrNull { file ->
            file.extension.equals("lrc", ignoreCase = true) &&
                file.nameWithoutExtension.equals(baseName, ignoreCase = true)
        }
    }

    /**
     * [sidecar] for many files, keyed by audio path: each folder is listed once instead of once per track.
     * The exact name wins over another case, as there.
     */
    fun sidecars(audioPaths: Collection<String>): Map<String, File> {
        val found = HashMap<String, File>()
        for ((dir, paths) in audioPaths.groupBy { File(it).parentFile }) {
            val lrcNames = dir?.list()
                ?.filter { File(it).extension.equals("lrc", ignoreCase = true) }
                ?.groupBy { File(it).nameWithoutExtension.lowercase() }
                ?: continue
            for (path in paths) {
                val baseName = File(path).nameWithoutExtension
                lrcNames[baseName.lowercase()]?.let { candidates ->
                    found[path] = File(dir, candidates.firstOrNull { it == "$baseName.lrc" } ?: candidates.first())
                }
            }
        }
        return found
    }

    /**
     * Null (logged) when the `.lrc` found by [sidecar] cannot be read: gone since, refused, or too large.
     * A failing source is skipped; the rest of the chain still runs.
     */
    fun readSidecar(file: File): String? = try {
        file.inputStream().use { it.readCapped(MAX_SIDECAR_BYTES).decodeToString() }
    } catch (e: IOException) {
        KitsuLog.w(TAG, "Could not read ${file.path}", e, ErrorCategory.FILE_SYSTEM)
        null
    }

    // jaudiotagger throws any of six checked exceptions on a container it cannot parse; each means no usable text.
    @Suppress("TooGenericExceptionCaught")
    fun embedded(audioPath: String): String? = try {
        AudioTags.read(File(audioPath))?.getFirst(FieldKey.LYRICS)?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        KitsuLog.d(TAG, "No embedded lyrics read from $audioPath: ${e.message}")
        null
    }

    /**
     * Only synced text is saved: an `.lrc` without timestamps reads as empty.
     * An existing file is replaced whole or not at all, under its hold, so a folder rename waits.
     */
    suspend fun writeSidecar(audioPath: String, lrc: String): String? = withSidecarHold(audioPath) { canonical ->
        val lrcFile = sidecar(audioPath) ?: canonical
        lrcFile.takeIf { writeAtomically(it) { out -> out.writeLrc(lrc) } }
    }

    /** Saves [lrc] only where no `.lrc` of any case exists yet: a file the user put there is never replaced. */
    suspend fun writeSidecarIfAbsent(audioPath: String, lrc: String): String? =
        withSidecarHold(audioPath) { canonical ->
            canonical.takeIf { sidecar(audioPath) == null && writeIfAbsent(it) { out -> out.writeLrc(lrc) } }
        }

    /**
     * Carries the `.lrc` of a moved or renamed track to its new base name; one of any case already there is kept.
     * The caller holds both audio files; a sidecar that cannot follow stays where it was.
     */
    suspend fun moveSidecar(fromAudioPath: String, toAudioPath: String) {
        val target = canonicalSidecar(toAudioPath)
        fileMutations.ofAll(listOf(canonicalSidecar(fromAudioPath), target)) {
            val source = sidecar(fromAudioPath) ?: return@ofAll
            val existing = sidecar(toAudioPath)
            when {
                existing == source -> Unit

                existing != null -> KitsuLog.w(
                    TAG,
                    "${source.path} stays: ${existing.name} is already there",
                    category = ErrorCategory.FILE_SYSTEM,
                )

                !moveSidecarFile(source, target) ->
                    KitsuLog.w(TAG, "${source.path} did not follow its track", category = ErrorCategory.FILE_SYSTEM)
            }
        }
    }

    private fun moveSidecarFile(source: File, target: File): Boolean = try {
        moveFile(source, target)
    } catch (e: SecurityException) {
        KitsuLog.w(TAG, "Moving ${source.path} was refused", e, ErrorCategory.FILE_SYSTEM)
        false
    }

    /** Held on the lower-case name, so writers serialise whatever case the existing `.lrc` has. */
    @Suppress("TooGenericExceptionCaught") // scoped storage refuses most track folders
    private suspend fun withSidecarHold(audioPath: String, write: (canonical: File) -> File?): String? {
        val canonical = canonicalSidecar(audioPath)
        return fileMutations.of(canonical) {
            try {
                write(canonical)?.absolutePath
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Writing the .lrc next to $audioPath failed", e, ErrorCategory.FILE_SYSTEM)
                null
            }
        }
    }

    private fun canonicalSidecar(audioPath: String): File {
        val audioFile = File(audioPath)
        return File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
    }

    private fun OutputStream.writeLrc(lrc: String): Boolean {
        write(lrc.toByteArray())
        return true
    }

    private companion object {
        const val TAG = "LocalLyrics"

        /** A three-hour track timed line by line is a few hundred kilobytes. */
        const val MAX_SIDECAR_BYTES = 1024 * 1024L
    }
}
