package dev.loklifay.kitsu.domain.service.replace

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32

/**
 * How a file that is about to be rewritten is read and written over: by its path, or through the
 * descriptor MediaStore hands out for it, the only write a consented file allows.
 */
interface FileAccess {
    fun openRead(): InputStream

    /** Truncates the file, writes [content] and makes it durable; throws unless every byte landed. */
    fun overwrite(content: File)
}

class PathAccess(private val file: File) : FileAccess {
    override fun openRead(): InputStream = file.inputStream()

    override fun overwrite(content: File) = FileOutputStream(file).use { it.writeDurably(content) }
}

/** Writes [content] from the start, flushes it to the device and checks the length that resulted. */
fun FileOutputStream.writeDurably(content: File) {
    content.inputStream().use { it.copyTo(this) }
    flush()
    channel.force(true)
    val written = channel.size()
    if (written != content.length()) throw IOException("Wrote $written of ${content.length()} bytes")
}

/**
 * Write-ahead journal of in-place rewrites: old bytes and the new checksum are kept aside until the write is
 * durable, so [recover] can keep a completed write or restore an unfinished one.
 */
class ReplaceJournal(private val directory: File) {

    /** Entries this process is still writing; [recover] leaves them to the write that owns them. */
    private val live: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Writes [content] over the file behind [access], journalled; the old bytes are back if it throws. */
    fun overwrite(path: String, uri: String?, access: FileAccess, content: File) {
        directory.mkdirs()
        val id = UUID.randomUUID().toString()
        val backup = backupOf(id)
        val entry = Entry.Overwrite(id, path, uri, backUp(access, backup), Fingerprint.of(content.inputStream()))
        store(entry)
        try {
            access.overwrite(content)
        } catch (e: IOException) {
            restoreOrKeep(entry, access, e)
            throw e
        } catch (e: SecurityException) {
            restoreOrKeep(entry, access, e)
            throw e
        } finally {
            // An entry kept for a failed restore is [recover]'s to settle now, not this write's.
            live -= entry.id
        }
        remove(entry)
    }

    /** Copies the file aside, durably, and fingerprints what it copied. */
    private fun backUp(access: FileAccess, backup: File): Fingerprint = try {
        FileOutputStream(backup).use { out ->
            Fingerprint.of(access.openRead()) { bytes, count -> out.write(bytes, 0, count) }.also { out.fd.sync() }
        }
    } catch (e: IOException) {
        backup.delete()
        throw e
    }

    /** Runs [block] with [staged] on record, so a crash before it is renamed or deleted cannot orphan it. */
    fun <T> staging(staged: File, block: () -> T): T {
        directory.mkdirs()
        val entry = Entry.Staged(UUID.randomUUID().toString(), staged.path)
        store(entry)
        try {
            return block()
        } finally {
            staged.delete()
            remove(entry)
        }
    }

    /**
     * Settles every entry a previous process left. [accessOf] opens the file an entry names; a restore
     * the platform refuses stays in the journal and is reported, so it can be retried with consent.
     */
    fun recover(path: String? = null, accessOf: (path: String, uri: String?) -> FileAccess): Recovery {
        val settled = mutableListOf<String>()
        val refused = mutableListOf<Refused>()
        for (entry in entries().filter { it.id !in live && (path == null || it.path == path) }) {
            when (entry) {
                is Entry.Staged -> {
                    File(entry.staged).delete()
                    remove(entry)
                }

                is Entry.Overwrite -> when (settle(entry, accessOf(entry.path, entry.uri))) {
                    Settled.DONE -> settled += entry.path
                    Settled.REFUSED -> refused += Refused(entry.path, entry.uri)
                    Settled.FAILED -> Unit
                }
            }
        }
        return Recovery(settled, refused)
    }

    /** The files whose overwrite is still unsettled, with no write of this process on them. */
    fun pendingPaths(): List<String> =
        entries().filterIsInstance<Entry.Overwrite>().filter { it.id !in live }.map { it.path }.distinct()

    private enum class Settled { DONE, REFUSED, FAILED }

    private fun settle(entry: Entry.Overwrite, access: FileAccess): Settled = try {
        val current = Fingerprint.of(access.openRead())
        if (current != entry.replacement && current != entry.original) {
            access.overwrite(backupOf(entry.id))
            KitsuLog.w(TAG, "Restored ${entry.path} after an interrupted write", category = ErrorCategory.FILE_SYSTEM)
        }
        remove(entry)
        Settled.DONE
    } catch (e: SecurityException) {
        KitsuLog.w(TAG, "No access to restore ${entry.path} yet", e, category = ErrorCategory.FILE_SYSTEM)
        Settled.REFUSED
    } catch (e: IOException) {
        KitsuLog.e(TAG, "Could not restore ${entry.path}", e, category = ErrorCategory.FILE_SYSTEM)
        Settled.FAILED
    }

    /** A write refused before it began leaves the file whole; anything else gets the old bytes back. */
    private fun restoreOrKeep(entry: Entry.Overwrite, access: FileAccess, failure: Exception) {
        try {
            if (Fingerprint.of(access.openRead()) != entry.original) access.overwrite(backupOf(entry.id))
            remove(entry)
        } catch (e: IOException) {
            e.addSuppressed(failure)
            KitsuLog.e(TAG, "${entry.path} is damaged until the next start restores it", e, ErrorCategory.FILE_SYSTEM)
        } catch (e: SecurityException) {
            e.addSuppressed(failure)
            KitsuLog.e(TAG, "${entry.path} is damaged until the next start restores it", e, ErrorCategory.FILE_SYSTEM)
        }
    }

    private fun entries(): List<Entry> =
        directory.listFiles { file -> file.name.endsWith(ENTRY_SUFFIX) }.orEmpty().mapNotNull(::load)

    private fun load(file: File): Entry? {
        val properties = try {
            Properties().apply { file.inputStream().use(::load) }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Unreadable journal entry ${file.name}", e, category = ErrorCategory.FILE_SYSTEM)
            return null
        }
        val id = file.name.removeSuffix(ENTRY_SUFFIX)
        properties.getProperty(KEY_STAGED)?.let { return Entry.Staged(id, it) }
        val path = properties.getProperty(KEY_PATH)
        val original = Fingerprint.parse(properties.getProperty(KEY_ORIGINAL))
        val replacement = Fingerprint.parse(properties.getProperty(KEY_REPLACEMENT))
        if (path == null || original == null || replacement == null) {
            KitsuLog.w(TAG, "Incomplete journal entry ${file.name}", category = ErrorCategory.FILE_SYSTEM)
            return null
        }
        return Entry.Overwrite(id, path, properties.getProperty(KEY_URI), original, replacement)
    }

    private fun store(entry: Entry) {
        val properties = Properties()
        when (entry) {
            is Entry.Staged -> properties.setProperty(KEY_STAGED, entry.staged)

            is Entry.Overwrite -> {
                properties.setProperty(KEY_PATH, entry.path)
                entry.uri?.let { properties.setProperty(KEY_URI, it) }
                properties.setProperty(KEY_ORIGINAL, entry.original.toString())
                properties.setProperty(KEY_REPLACEMENT, entry.replacement.toString())
            }
        }
        live += entry.id
        val stored = writeAtomically(File(directory, entry.id + ENTRY_SUFFIX)) { out ->
            properties.store(out, null)
            (out as FileOutputStream).fd.sync()
            true
        }
        if (!stored) {
            live -= entry.id
            throw IOException("Could not record the write of ${entry.id}")
        }
    }

    /** The entry first: a backup without one is never read, an entry without its backup would be. */
    private fun remove(entry: Entry) {
        File(directory, entry.id + ENTRY_SUFFIX).delete()
        backupOf(entry.id).delete()
        live -= entry.id
    }

    private fun backupOf(id: String) = File(directory, id + BACKUP_SUFFIX)

    private sealed interface Entry {
        val id: String
        val path: String

        data class Staged(override val id: String, val staged: String) : Entry {
            override val path: String get() = staged
        }

        data class Overwrite(
            override val id: String,
            override val path: String,
            val uri: String?,
            val original: Fingerprint,
            val replacement: Fingerprint,
        ) : Entry
    }

    private companion object {
        const val TAG = "ReplaceJournal"
        const val ENTRY_SUFFIX = ".entry"
        const val BACKUP_SUFFIX = ".backup"
        const val KEY_STAGED = "staged"
        const val KEY_PATH = "path"
        const val KEY_URI = "uri"
        const val KEY_ORIGINAL = "original"
        const val KEY_REPLACEMENT = "replacement"
    }
}

/** What [ReplaceJournal.recover] did: files it settled either way, and restores the platform refused. */
data class Recovery(val settled: List<String>, val refused: List<Refused>)

data class Refused(val path: String, val uri: String?)

/** A file's length and CRC-32: enough to tell its old content from its new one, not an integrity proof. */
private data class Fingerprint(val length: Long, val crc: Long) {
    override fun toString() = "$length:$crc"

    companion object {
        fun parse(value: String?): Fingerprint? {
            val (length, crc) = value?.split(':')?.takeIf { it.size == 2 } ?: return null
            return Fingerprint(length.toLongOrNull() ?: return null, crc.toLongOrNull() ?: return null)
        }

        /** Reads [input] to its end and closes it, handing every chunk read to [onChunk]. */
        fun of(input: InputStream, onChunk: (ByteArray, Int) -> Unit = { _, _ -> }): Fingerprint = input.use {
            val crc = CRC32()
            var length = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                crc.update(buffer, 0, read)
                length += read
                onChunk(buffer, read)
            }
            Fingerprint(length, crc.value)
        }
    }
}
