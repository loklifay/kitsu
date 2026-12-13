package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.PARTIAL_SUFFIX
import dev.loklifay.kitsu.util.uniqueFileName
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How an upload, a move and a rename take a free name. A rename replaces an existing file, so the check and the rename
 * are one step. Nothing inside the monitor waits for another lock.
 */
@Singleton
class NameClaims internal constructor(private val rename: (File, File) -> Boolean) {

    @Inject
    constructor() : this(File::renameTo)

    private val claims = Any()

    /** False when [target] is taken or the rename failed; nothing has changed then. */
    fun take(file: File, target: File): Boolean = synchronized(claims) { !target.exists() && rename(file, target) }

    /** Renames [file] to [name] in [dir], numbered when the name is taken. */
    fun takeNumbered(file: File, dir: File, name: String): File? = synchronized(claims) {
        val free = uniqueFileName(dir, name.substringBeforeLast('.'), name.substringAfterLast('.', ""))
        File(dir, free).takeIf { take(file, it) }
    }

    /** [take] across volumes too: the copy is staged beside [target], so the name never holds a partial file. */
    fun move(file: File, target: File): Boolean {
        if (take(file, target)) return true
        if (target.exists()) return false
        val staged = stagedFileIn(target.absoluteFile.parentFile)
        return try {
            file.copyTo(staged)
            take(staged, target) && file.delete().also { deleted -> if (!deleted) target.delete() }
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Moving ${file.name} failed", e, category = ErrorCategory.FILE_SYSTEM)
            false
        } finally {
            staged.delete()
        }
    }

    private companion object {
        const val TAG = "NameClaims"
    }
}

/** Hidden, so neither MediaStore nor a scan lists a partial file. */
internal const val STAGED_FILE_PREFIX = ".kitsu-upload-"

internal fun stagedFileIn(dir: File?): File = File(dir, "$STAGED_FILE_PREFIX${UUID.randomUUID()}$PARTIAL_SUFFIX")
