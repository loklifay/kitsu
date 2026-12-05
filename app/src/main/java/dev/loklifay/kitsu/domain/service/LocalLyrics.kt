package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.util.KitsuLog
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

    /** Held on the lower-case name, so writers serialise whatever case the existing `.lrc` has. */
    @Suppress("TooGenericExceptionCaught") // scoped storage refuses most track folders
    private suspend fun withSidecarHold(audioPath: String, write: (canonical: File) -> File?): String? {
        val audioFile = File(audioPath)
        val canonical = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
        return fileMutations.of(canonical) {
            try {
                write(canonical)?.absolutePath
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Writing the .lrc next to $audioPath failed", e, ErrorCategory.FILE_SYSTEM)
                null
            }
        }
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
