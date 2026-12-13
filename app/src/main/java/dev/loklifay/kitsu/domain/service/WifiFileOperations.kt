package dev.loklifay.kitsu.domain.service

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.RetagOrigin
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.APP_MUSIC_FOLDER_NAME
import dev.loklifay.kitsu.util.CappedInputStream
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.InputTooLargeException
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.PARTIAL_SUFFIX
import dev.loklifay.kitsu.util.appMusicFolder
import dev.loklifay.kitsu.util.audioMimeTypeOf
import dev.loklifay.kitsu.util.hasAllFilesAccess
import dev.loklifay.kitsu.util.insertPending
import dev.loklifay.kitsu.util.isInsideFolder
import dev.loklifay.kitsu.util.pathOfContentUri
import dev.loklifay.kitsu.util.uniqueFileName
import io.ktor.http.content.PartData
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class UploadCandidate(val name: String = "", val size: Long = 0L)

@Serializable
data class UploadSubfolder(val parentId: Long, val name: String)

internal sealed interface UploadOutcome {
    /** [path] to scan, "" when MediaStore hides it. */
    data class Saved(val path: String) : UploadOutcome

    /** [code] is one of [ApiErrorCode]. */
    data class Rejected(val code: String) : UploadOutcome
}

/**
 * Anything but [DONE] leaves the folder and the library unchanged.
 * [LEAVES_LIBRARY]: the scan rules hide the new name, so the next scan would drop its tracks.
 */
enum class FolderRename { DONE, FAILED, SCANNING, APP_FOLDER, LEAVES_LIBRARY }

/** The file half of the Wi-Fi transfer server: uploads, moves, renames and deletes. */
@Singleton
class WifiFileOperations @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
    private val graphWriter: LibraryGraphWriter,
    private val transactions: TransactionRunner,
    private val scopeLock: LibraryScopeLock,
    private val fileMutations: FileMutations,
    private val nameClaims: NameClaims,
    private val trackDeletion: TrackDeletion,
    private val deletedTracks: DeletedTracks,
    private val folderMoves: FolderMoves,
    private val relocatedFiles: RelocatedFiles,
    private val localLyrics: LocalLyrics,
) {

    /** The Wi-Fi layer's own view of [dev.loklifay.kitsu.util.hasAllFilesAccess]; it holds no Context. */
    fun hasAllFilesAccess(): Boolean = context.hasAllFilesAccess()

    suspend fun resolveUploadFolder(folderId: Long?): File? {
        if (hasAllFilesAccess()) {
            val folderPath = folderId?.let { folderDao.getByIdOnce(it)?.path }
            val dir = folderPath?.let { File(it) }
                ?: appMusicFolder()
            if (dir.isDirectory || dir.mkdirs()) return dir
        }
        // No all-files access → MediaStore handles placement, signalled by a null dir.
        return null
    }

    /**
     * The uploads that would land on a file of the same name and size in their target folder, such as
     * the same batch dropped twice; the numbered name would save them as a second copy.
     */
    suspend fun duplicatesOf(folderId: Long?, candidates: List<UploadCandidate>): List<String> {
        val dir = resolveUploadFolder(folderId) ?: appMusicFolder()
        return withContext(Dispatchers.IO) { duplicatesIn(dir, candidates) }
    }

    internal fun duplicatesIn(dir: File, candidates: List<UploadCandidate>): List<String> =
        candidates.filter { candidate ->
            val existing = File(dir, File(candidate.name).name)
            existing.isFile && existing.length() == candidate.size
        }.map { it.name }

    /** [cueConflictsIn] for the folder an upload into [folderId] lands in. */
    suspend fun cueConflictsOf(folderId: Long?, candidates: List<UploadCandidate>): List<String> {
        val dir = resolveUploadFolder(folderId) ?: return emptyList()
        return withContext(Dispatchers.IO) { cueConflictsIn(dir, candidates) }
    }

    /**
     * For a batch carrying a cue sheet, the names whose base name [dir] already holds as audio or a sheet, whatever
     * the size: a sheet binds by base name, so arriving numbered beside them it would cut the old image.
     */
    internal fun cueConflictsIn(dir: File, candidates: List<UploadCandidate>): List<String> {
        if (candidates.none { File(it.name).extension.equals(CUE_EXTENSION, ignoreCase = true) }) return emptyList()
        val held = dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in ALLOWED_UPLOAD_EXTENSIONS }
            ?.mapTo(HashSet()) { it.nameWithoutExtension.lowercase() }
            .orEmpty()
        return candidates.map { it.name }.filter { File(it).nameWithoutExtension.lowercase() in held }
    }

    /**
     * A folder name free in the upload target of [folderId], and the row `/api/mkdir` creates it under: the app's
     * upload folder gets one here when it has none yet. Null without all-files access.
     */
    suspend fun freeUploadSubfolder(folderId: Long?, base: String): UploadSubfolder? {
        val dir = resolveUploadFolder(folderId) ?: return null
        val parentId = folderId?.takeIf { folderDao.getByIdOnce(it) != null }
            ?: createFolder(null, APP_MUSIC_FOLDER_NAME)?.id
            ?: return null
        val name = withContext(Dispatchers.IO) { uniqueFileName(dir, base, "") }
        return UploadSubfolder(parentId, name)
    }

    internal suspend fun saveUploadedPart(part: PartData.FileItem, targetDir: File?): UploadOutcome {
        val rejected = UploadOutcome.Rejected(ApiErrorCode.UPLOAD_REJECTED)
        val safeName = File(part.originalFileName.orEmpty()).name
        if (safeName.isBlank()) return rejected
        val ext = safeName.substringAfterLast('.', "").lowercase()
        if (ext !in ALLOWED_UPLOAD_EXTENSIONS) return rejected
        // MediaStore keeps no cue sheet, and without all-files access the app could not read one back.
        if (ext == CUE_EXTENSION && targetDir == null) return rejected

        return try {
            val saved = withContext(Dispatchers.IO) {
                CappedInputStream(part.provider().toInputStream(), MAX_UPLOAD_BYTES).use { input ->
                    if (targetDir != null) {
                        saveToDisk(input, targetDir, safeName)
                    } else {
                        saveViaMediaStore(input, safeName, ext)
                    }
                }
            }
            saved?.let(UploadOutcome::Saved) ?: rejected
        } catch (e: InputTooLargeException) {
            KitsuLog.i(TAG, "Upload of $safeName refused: ${e.message}")
            UploadOutcome.Rejected(ApiErrorCode.UPLOAD_TOO_LARGE)
        }
    }

    /**
     * A taken name gets a number. The name is picked only once the staged file is whole, and the file is held until
     * published, so a folder rename or delete waits for the upload. An [InputTooLargeException] is passed on.
     */
    internal suspend fun saveToDisk(input: InputStream, dir: File, name: String): String? {
        if (!File(dir, name).canonicalPath.startsWith(dir.canonicalPath + File.separator)) return null
        val staged = stagedFileIn(dir)
        return fileMutations.of(staged) {
            // Renamed or deleted while this waited: not the folder the upload was meant for any more.
            if (!dir.isDirectory) return@of null
            sweepAbandonedUploads(dir)
            try {
                val complete = try {
                    staged.outputStream().use { out -> input.copyTo(out) }
                    true
                } catch (e: IOException) {
                    if (e is InputTooLargeException) throw e
                    KitsuLog.w(TAG, "Upload of $name broke off", e, category = ErrorCategory.NETWORK)
                    false
                }
                if (complete) nameClaims.takeNumbered(staged, dir, name)?.absolutePath else null
            } finally {
                staged.delete()
            }
        }
    }

    /** Staged files a killed process left behind; one still arriving is written to far more recently. */
    private fun sweepAbandonedUploads(dir: File) {
        val cutoff = System.currentTimeMillis() - ABANDONED_UPLOAD_MS
        dir.listFiles { file ->
            file.name.startsWith(STAGED_FILE_PREFIX) &&
                file.name.endsWith(PARTIAL_SUFFIX) &&
                file.lastModified() < cutoff
        }?.forEach { it.delete() }
    }

    private fun saveViaMediaStore(input: InputStream, name: String, ext: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, audioMimeTypeOf(ext))
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER_NAME")
        }
        // insertPending drops a thrown IOException as a failed write; this one must reach the client.
        var tooLarge: InputTooLargeException? = null
        val uri = context.insertPending(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) { out ->
            try {
                input.copyTo(out)
                true
            } catch (e: InputTooLargeException) {
                tooLarge = e
                false
            }
        }
        tooLarge?.let { throw it }
        return uri?.let { context.pathOfContentUri(it).orEmpty() }
    }

    /** Returns how many moved. Albums and the queue are updated once for the batch. */
    suspend fun moveTracks(trackIds: List<Long>, target: FolderEntity): Int {
        val origin = graphWriter.originOf(trackIds)
        val moved = LinkedHashSet<Long>()
        try {
            for (trackId in trackIds) if (moveTrack(trackId, target)) moved += trackId
        } finally {
            // Runs after a disconnect too: a later scan skips the moved files as unchanged.
            if (moved.isNotEmpty()) withContext(NonCancellable) { settleMoved(moved, origin) }
        }
        return moved.size
    }

    private suspend fun settleMoved(moved: Set<Long>, origin: RetagOrigin) = try {
        graphWriter.onTracksMoved(moved, origin)
    } finally {
        relocatedFiles.announce(Relocation.Tracks(moved))
    }

    /** A cue track is never moved, renamed or deleted alone: its file is the whole image. */
    private suspend fun moveTrack(trackId: Long, target: FolderEntity): Boolean {
        val src = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }?.let { File(it.filePath) } ?: return false
        val destDir = File(target.path)
        val dest = File(destDir, src.name)
        return fileMutations.ofAll(listOf(src, dest)) {
            // Read again under the hold: the path may have moved while this waited for it.
            val track = trackDao.getTrackById(trackId)?.takeIf { it.filePath == src.path } ?: return@ofAll false
            // Refuses a taken name, including a move onto itself.
            if (!src.exists() || !destDir.isDirectory || !nameClaims.move(src, dest)) return@ofAll false
            if (!relocate(trackId, dest, target.id, undo = { nameClaims.move(dest, src) })) return@ofAll false
            localLyrics.moveSidecar(src.path, dest.path)
            track.folderId?.let { folderDao.updateTrackCount(it, trackDao.countInFolder(it)) }
            folderDao.updateTrackCount(target.id, trackDao.countInFolder(target.id))
            true
        }
    }

    /** The row follows a file already moved; a row that cannot be written, or is gone, puts the file back. */
    private suspend fun relocate(trackId: Long, dest: File, folderId: Long?, undo: () -> Boolean): Boolean {
        val written = try {
            trackDao.moveFile(trackId, dest, folderId)
        } catch (e: SQLiteException) {
            if (!undo()) {
                KitsuLog.e(TAG, "${dest.name} moved but its row did not follow", e, category = ErrorCategory.DATABASE)
            }
            throw e
        }
        if (written > 0) return true
        if (!undo()) KitsuLog.e(TAG, "${dest.name} moved but its row is gone", category = ErrorCategory.DATABASE)
        return false
    }

    suspend fun deleteTracks(trackIds: List<Long>): Int = trackDeletion.delete(trackIds).size

    suspend fun createFolder(parentId: Long?, name: String): FolderEntity? {
        val safeName = sanitizeFolderName(name) ?: return null
        val parent = File(
            parentId?.let { folderDao.getByIdOnce(it)?.path }
                ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath,
        )
        val dir = File(parent, safeName)
        // The row's path becomes an upload target, so it must be proven inside its parent first.
        val usable = dir.canonicalPath.startsWith(parent.canonicalPath + File.separator) &&
            (dir.isDirectory || dir.mkdirs())
        if (!usable) return null

        folderDao.getByPath(dir.absolutePath)?.let { return it }
        val entity = FolderEntity(path = dir.absolutePath, name = safeName, parentPath = dir.parent, trackCount = 0)
        val id = folderDao.insert(entity)
        // -1 means a scan created the row between the lookup above and here.
        return if (id != -1L) entity.copy(id = id) else folderDao.getByPath(dir.absolutePath)
    }

    /**
     * Renames the directory and re-roots its rows in one transaction so track ids survive. Never while a scan
     * runs: its prune would judge the moved rows by the old paths and delete them.
     */
    suspend fun renameFolder(folderId: Long, newName: String): FolderRename = scopeLock.unlessScanning {
        // An unfinished earlier rename may still move this folder, so its path is read afterwards.
        if (finishPendingRename()) renameSettled(folderId, newName) else FolderRename.FAILED
    } ?: FolderRename.SCANNING

    private suspend fun renameSettled(folderId: Long, newName: String): FolderRename {
        val source = folderDao.getByIdOnce(folderId)?.let { File(it.path) } ?: return FolderRename.FAILED
        val target = renameTargetOf(source, newName)
        return when {
            isInsideFolder(appMusicFolder().path, source.path) -> FolderRename.APP_FOLDER

            target == null -> FolderRename.FAILED

            target.path == source.path -> FolderRename.DONE

            else -> fileMutations.ofTree(source) {
                when {
                    folderMoves.takesTracksOut(source, target) -> FolderRename.LEAVES_LIBRARY
                    folderMoves.move(source, target) -> FolderRename.DONE
                    else -> FolderRename.FAILED
                }
            }
        }
    }

    private suspend fun finishPendingRename(): Boolean = try {
        folderMoves.completePending()
        true
    } catch (e: IOException) {
        KitsuLog.w(TAG, "An earlier folder rename cannot be finished yet", e, category = ErrorCategory.FILE_SYSTEM)
        false
    } catch (e: SQLiteException) {
        KitsuLog.w(TAG, "An earlier folder rename cannot be finished yet", e, category = ErrorCategory.DATABASE)
        false
    }

    /** The directory [source] would become, or null when it may not or cannot be renamed there. */
    private suspend fun renameTargetOf(source: File, newName: String): File? {
        val target = sanitizeFolderName(newName)?.let { name -> source.parentFile?.let { File(it, name) } }
        val free = target != null &&
            (target.path == source.path || (!target.exists() && folderDao.getByPath(target.path) == null))
        return target?.takeIf { free && source.isDirectory && isEditableFolder(source, storageRoots()) }
    }

    /**
     * Deletes the directory with everything in it, then the rows of the files that are gone.
     * Surviving files keep their rows.
     */
    suspend fun deleteFolder(folderId: Long): Boolean {
        val folder = folderDao.getByIdOnce(folderId) ?: return false
        val dir = File(folder.path)
        if (!isEditableFolder(dir, storageRoots())) return false
        return fileMutations.ofTree(dir) { deleteDirectory(folder) }
    }

    private suspend fun deleteDirectory(folder: FolderEntity): Boolean {
        val dir = File(folder.path)
        if (dir.isDirectory && !dir.deleteRecursively()) {
            KitsuLog.w(TAG, "Folder ${dir.name} was only partly deleted", category = ErrorCategory.FILE_SYSTEM)
        }
        val goneTracks = trackDao.getUnder(folder.path).filterNot { File(it.filePath).exists() }
        val goneFolders = folderDao.getUnder(folder.path).filterNot { File(it.path).isDirectory }
        transactions.inTransaction {
            goneTracks.map { it.id }.chunked(SQL_BIND_CHUNK).forEach { trackDao.deleteByIds(it) }
            goneFolders.map { it.id }.chunked(SQL_BIND_CHUNK).forEach { folderDao.deleteByIds(it) }
        }
        deletedTracks.announce(goneTracks.mapTo(HashSet()) { it.id })
        graphWriter.onTracksRemoved()
        return !dir.isDirectory
    }

    /** Each volume's root, found from the app's own directory on it: `<root>/Android/data/<pkg>/files`. */
    private fun storageRoots(): List<File> = context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
        generateSequence(dir) { it.parentFile }.drop(APP_FILES_DEPTH).firstOrNull()
    }

    /** [newName] may carry the file's own extension or none; a dot inside a title stays. */
    suspend fun renameTrack(trackId: Long, newName: String): Boolean {
        val src = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }?.let { File(it.filePath) } ?: return false
        val ext = src.extension
        val base = baseNameOf(File(newName).name, ext)
        if (base.isBlank()) return false
        val dest = File(src.parentFile, if (ext.isBlank()) base else "$base.$ext")
        // Renaming to the same name is a no-op the caller should treat as success.
        if (dest.absolutePath == src.absolutePath) return src.exists()
        return fileMutations.ofAll(listOf(src, dest)) {
            val track = trackDao.getTrackById(trackId)?.takeIf { it.filePath == src.path } ?: return@ofAll false
            if (!src.exists() || !nameClaims.take(src, dest)) return@ofAll false
            if (!relocate(trackId, dest, track.folderId, undo = { nameClaims.take(dest, src) })) return@ofAll false
            localLyrics.moveSidecar(src.path, dest.path)
            true
        }.also { renamed -> if (renamed) relocatedFiles.announce(Relocation.Tracks(setOf(trackId))) }
    }

    internal companion object {
        private const val TAG = "WifiFileOperations"

        /**
         * Strips any directory part from a name the web client sent and refuses `.` and `..`,
         * which name a directory; `..` would move the upload target out of Music.
         */
        fun sanitizeFolderName(raw: String): String? =
            File(raw.trim()).name.takeUnless { it.isBlank() || it == "." || it == ".." }

        /**
         * A volume root and the folders directly in it (Music, Download, DCIM…) are never renamed or
         * deleted from a browser, whatever row the library holds for them.
         */
        fun isEditableFolder(dir: File, storageRoots: List<File>): Boolean {
            val parent = dir.parentFile ?: return false
            return storageRoots.none { root -> root.path == dir.path || root.path == parent.path }
        }

        /** `Android/data/<package>/files` under a volume root. */
        private const val APP_FILES_DEPTH = 4

        fun baseNameOf(name: String, extension: String): String =
            if (extension.isNotBlank() && name.endsWith(".$extension", ignoreCase = true)) {
                name.dropLast(extension.length + 1)
            } else {
                name
            }

        private const val ABANDONED_UPLOAD_MS = 24L * 60 * 60 * 1000

        private const val MAX_UPLOAD_BYTES = 2L * 1024 * 1024 * 1024

        /**
         * Past [MAX_UPLOAD_BYTES] by more than Ktor's 1 MiB part buffer, so an oversized part fails in
         * [CappedInputStream] as too large; Ktor's own limit fails the whole request without an answer.
         */
        const val MULTIPART_LIMIT = MAX_UPLOAD_BYTES + 4L * 1024 * 1024

        private const val CUE_EXTENSION = "cue"

        /** What the library takes, so an upload never lands as a file no scan adds; the web client lists the same. */
        private val ALLOWED_UPLOAD_EXTENSIONS = Constants.SUPPORTED_EXTENSIONS + CUE_EXTENSION
    }
}
