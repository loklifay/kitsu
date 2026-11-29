package dev.loklifay.kitsu.domain.service.replace

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Every rewrite of a user's file goes through here so a failure halfway never damages it: an atomic rename over
 * the file with direct access, else an in-place MediaStore write with [ReplaceJournal] keeping the old bytes.
 */
@Singleton
class FileReplacer internal constructor(
    private val cacheDir: File,
    private val resolver: ContentResolver?,
    private val journal: ReplaceJournal,
    private val mutations: FileMutations = FileMutations(),
) {
    @Inject
    constructor(@ApplicationContext context: Context, mutations: FileMutations) : this(
        cacheDir = context.cacheDir,
        resolver = context.contentResolver,
        journal = ReplaceJournal(File(context.filesDir, JOURNAL_DIR)),
        mutations = mutations,
    )

    private val recoveryLock = Mutex()

    private val _refusedRestores = MutableStateFlow<List<Uri>>(emptyList())

    /** Files an interrupted write damaged and the platform would not let [recover] restore without consent. */
    val refusedRestores: StateFlow<List<Uri>> = _refusedRestores.asStateFlow()

    /** Lets [edit] change a copy of [target] (same extension, jaudiotagger picks its reader by it) and swaps it in. */
    suspend fun edit(target: File, mediaUri: Uri?, edit: (File) -> Unit) = write(target, mediaUri) { copy ->
        openOriginal(target, mediaUri).use { input -> copy.outputStream().use(input::copyTo) }
        edit(copy)
    }

    /** Puts [content] in place of [target]; [content] itself is left where it is. */
    suspend fun replace(target: File, mediaUri: Uri?, content: File) = write(target, mediaUri) { copy ->
        content.copyTo(copy, overwrite = true)
    }

    /**
     * Settles the writes a previous process did not finish. Returns the files that were restored or
     * found complete: their library rows may be stale either way.
     */
    suspend fun recover(): List<String> = withContext(Dispatchers.IO) {
        recoveryLock.withLock {
            val pending = journal.pendingPaths().map(::File)
            val recovery = mutations.ofAll(pending) { journal.recover(accessOf = ::accessOf) }
            _refusedRestores.value = recovery.refused.mapNotNull { refused -> refused.uri?.let(Uri::parse) }
            recovery.settled
        }
    }

    /** Lets [fill] write the whole new content of [target] into a file that then takes its place. */
    suspend fun write(target: File, mediaUri: Uri?, fill: (File) -> Unit): Unit = mutations.of(target) {
        withContext(Dispatchers.IO) {
            settlePending(target)
            val folder = target.absoluteFile.parentFile
            if (target.canWrite() && folder?.canWrite() == true) {
                val staged = File(folder, stagedName(target))
                journal.staging(staged) {
                    fill(staged)
                    FileOutputStream(staged, true).use { it.fd.sync() }
                    if (!moveOver(staged, target)) overwrite(target, null, staged)
                }
            } else {
                val scratch = File(cacheDir, stagedName(target))
                try {
                    fill(scratch)
                    overwrite(target, mediaUri, scratch)
                } finally {
                    scratch.delete()
                }
            }
        }
    }

    /** A write that failed and could not put the old bytes back is restored before anything builds on the file. */
    private fun settlePending(target: File) {
        if (target.path !in journal.pendingPaths()) return
        journal.recover(target.path, ::accessOf)
        if (target.path in journal.pendingPaths()) {
            throw IOException("${target.name} awaits the restore of a failed write")
        }
    }

    private fun accessOf(path: String, uri: String?): FileAccess = accessOf(File(path), uri?.let(Uri::parse))

    /** Short and unique: a long track name plus a prefix could pass the 255-byte limit of a file name. */
    private fun stagedName(target: File) =
        "$STAGED_PREFIX${UUID.randomUUID().toString().take(STAGED_ID_LENGTH)}.${target.extension}"

    private fun overwrite(target: File, mediaUri: Uri?, content: File) {
        val uri = mediaUri.takeUnless { target.canWrite() }
        journal.overwrite(target.path, uri?.toString(), accessOf(target, uri), content)
    }

    private fun moveOver(staged: File, target: File): Boolean = try {
        Files.move(staged.toPath(), target.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
        true
    } catch (_: IOException) {
        false
    }

    private fun accessOf(file: File, uri: Uri?): FileAccess = when {
        file.canWrite() || uri == null -> PathAccess(file)
        else -> UriAccess(checkNotNull(resolver), uri)
    }

    private fun openOriginal(target: File, mediaUri: Uri?): InputStream = when {
        target.canRead() || mediaUri == null -> target.inputStream()
        else -> checkNotNull(resolver).openInputStream(mediaUri) ?: throw IOException("Cannot read $mediaUri")
    }

    private class UriAccess(private val resolver: ContentResolver, private val uri: Uri) : FileAccess {
        override fun openRead(): InputStream = resolver.openInputStream(uri) ?: throw IOException("Cannot read $uri")

        override fun overwrite(content: File) {
            val descriptor = resolver.openFileDescriptor(uri, TRUNCATING_WRITE)
                ?: throw IOException("Cannot write $uri")
            descriptor.use { FileOutputStream(it.fileDescriptor).use { out -> out.writeDurably(content) } }
        }
    }

    private companion object {
        const val JOURNAL_DIR = "replace_journal"

        /** Hidden, so neither MediaStore nor a file manager lists it while it exists. */
        const val STAGED_PREFIX = ".kitsu-"
        const val STAGED_ID_LENGTH = 8
        const val TRUNCATING_WRITE = "rwt"
    }
}
