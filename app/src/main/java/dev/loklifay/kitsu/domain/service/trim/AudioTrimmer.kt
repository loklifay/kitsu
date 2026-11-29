package dev.loklifay.kitsu.domain.service.trim

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.BookmarkDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.FileTagWriter
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.MediaScannerService
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.appMusicFolder
import dev.loklifay.kitsu.util.audioContentUriOf
import dev.loklifay.kitsu.util.audioMimeTypeOf
import dev.loklifay.kitsu.util.insertPending
import dev.loklifay.kitsu.util.newShareFolder
import dev.loklifay.kitsu.util.pathOfContentUri
import dev.loklifay.kitsu.util.selectFirstAudioTrack
import dev.loklifay.kitsu.util.uniqueFileName
import dev.loklifay.kitsu.util.withMediaExtractor
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Replace the file, save the result beside it, or save each piece between the cuts as a file of its own. */
enum class TrimMode { REPLACE, COPY, SPLIT }

/** How a file is trimmed: [lossless] copies coded frames, otherwise it is re-encoded to AAC. */
data class TrimSupport(val lossless: Boolean, val version: FileVersion)

sealed interface TrimResult {
    /** [outputPath] is the first file written (a split writes [files]); [tagsLost]: a copy went out untagged. */
    data class Done(
        val outputPath: String,
        val files: Int = 1,
        val tagsLost: Boolean = false,
        val movedLyrics: MovedLyrics? = null,
    ) : TrimResult

    /** Android 11+ asks the user before an app may rewrite a file it did not create; run again after consent. */
    data class NeedsPermission(val intentSender: IntentSender) : TrimResult

    data class Failed(val reason: TrimFailure) : TrimResult
}

/**
 * [TAGS_NOT_COPIED]: a replace would have swapped a tagged file for a bare one, so the original stays.
 * [SOURCE_CHANGED]: the track's row names another file now, or the file is not the version the editor opened.
 */
enum class TrimFailure {
    NOT_FOUND,
    NOTHING_LEFT,
    UNSUPPORTED,
    REPLACE_NEEDS_LOSSLESS,
    WRITE_FAILED,
    TAGS_NOT_COPIED,
    SOURCE_CHANGED,
}

/**
 * Trims one file with its container's cutter, then replaces it or saves a copy; the single-file scan
 * updates the library, so a replaced track keeps its row and a copy gets a new one.
 */
@Singleton
class AudioTrimmer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fileTagWriter: FileTagWriter,
    private val fileReplacer: FileReplacer,
    private val fileMutations: FileMutations,
    private val mediaScannerService: MediaScannerService,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val database: KitsuDatabase,
    private val bookmarkDao: BookmarkDao,
    private val trackStatsDao: TrackStatsDao,
    private val waveformCacheService: WaveformCacheService,
    private val replacedFiles: ReplacedFiles,
    private val trimmedLyrics: TrimmedLyrics,
) {

    suspend fun supportFor(filePath: String): TrimSupport = withContext(Dispatchers.IO) {
        val source = File(filePath)
        TrimSupport(lossless = engineFor(source) != Engine.REENCODE, version = FileVersion.of(source))
    }

    /**
     * [sourcePeaks] is the finer waveform an editor already holds; without it the cached one is used.
     * Either way the output's waveform is cut from it, so the player draws the new file at once.
     * The trim is refused when [filePath] is no longer the track's, or not the [opened] version.
     */
    suspend fun trim(
        trackId: Long,
        filePath: String,
        plan: TrimPlan,
        mode: TrimMode,
        sourcePeaks: FloatArray? = null,
        opened: FileVersion? = null,
    ): TrimResult = withContext(Dispatchers.IO) {
        val source = File(filePath)
        val engine = engineFor(source)
        val mediaUri = context.audioContentUriOf(filePath)
        refusal(source, engine, plan, mode, mediaUri) ?: run {
            // Read before a replace rewrites the file and its cache key with it.
            val peaks = SourceWaveform(
                levels = sourcePeaks ?: waveformCacheService.cachedWaveform(filePath),
                durationUs = database.trackDao().getTrackById(trackId)?.duration?.times(MICROS_PER_MILLI),
            )
            when (mode) {
                TrimMode.SPLIT -> changed(trackId, filePath, opened) ?: split(trackId, source, engine, plan, peaks)
                // Held from the render on: the cut is made from the version it replaces.
                TrimMode.REPLACE -> fileMutations.of(source) {
                    changed(trackId, filePath, opened) ?: run {
                        val lyrics = trimmedLyrics.capture(trackId)
                        cut(trackId, source, engine, plan, mode, mediaUri, peaks, lyrics = lyrics)
                    }
                }
                TrimMode.COPY ->
                    changed(trackId, filePath, opened) ?: cut(trackId, source, engine, plan, mode, mediaUri, peaks)
            }
        }
    }

    private suspend fun changed(trackId: Long, filePath: String, opened: FileVersion?): TrimResult? {
        val current = database.trackDao().getTrackById(trackId)?.filePath == filePath &&
            (opened == null || FileVersion.of(File(filePath)) == opened)
        return if (current) null else TrimResult.Failed(TrimFailure.SOURCE_CHANGED)
    }

    /** Every piece between the cuts saved as "Name (part N)"; the first failure stops the rest. */
    private suspend fun split(
        trackId: Long,
        source: File,
        engine: Engine,
        plan: TrimPlan,
        peaks: SourceWaveform,
    ): TrimResult {
        var first: String? = null
        var tagsLost = false
        plan.pieces().forEachIndexed { index, piece ->
            val suffix = context.getString(R.string.trim_part_suffix, index + 1)
            when (val result = cut(trackId, source, engine, piece, TrimMode.COPY, mediaUri = null, peaks, suffix)) {
                is TrimResult.Done -> {
                    if (first == null) first = result.outputPath
                    tagsLost = tagsLost || result.tagsLost
                }
                else -> return result
            }
        }
        val written = first ?: return TrimResult.Failed(TrimFailure.NOTHING_LEFT)
        return TrimResult.Done(written, files = plan.pieces().size, tagsLost = tagsLost)
    }

    /** Why the trim cannot start, or the consent it needs first, or null when it can go ahead. */
    private fun refusal(source: File, engine: Engine, plan: TrimPlan, mode: TrimMode, mediaUri: Uri?): TrimResult? {
        val replacing = mode == TrimMode.REPLACE
        return when {
            !source.isFile -> TrimResult.Failed(TrimFailure.NOT_FOUND)
            plan.isEmpty -> TrimResult.Failed(TrimFailure.NOTHING_LEFT)
            replacing && engine == Engine.REENCODE -> TrimResult.Failed(TrimFailure.REPLACE_NEEDS_LOSSLESS)
            replacing && !source.canWrite() -> writeConsent(mediaUri)?.let { TrimResult.NeedsPermission(it) }
            else -> null
        }
    }

    /** The trimmed audio as a cache file for sharing; each render has its own folder, swept after [SHARED_KEEP_MS]. */
    suspend fun renderForSharing(filePath: String, plan: TrimPlan): TrimResult = withContext(Dispatchers.IO) {
        val source = File(filePath)
        if (!source.isFile) return@withContext TrimResult.Failed(TrimFailure.NOT_FOUND)
        if (plan.isEmpty) return@withContext TrimResult.Failed(TrimFailure.NOTHING_LEFT)
        val engine = engineFor(source)
        val folder = newShareFolder(File(context.cacheDir, SHARED_DIR), SHARED_KEEP_MS)
        val suffix = context.getString(R.string.trim_copy_suffix)
        val target = File(folder, "${source.nameWithoutExtension} ($suffix).${engine.extension(source)}")
        guarded(source) {
            render(source, engine, plan, target)
            TrimResult.Done(target.path)
        }.also { if (it !is TrimResult.Done) folder.deleteRecursively() }
    }

    /** A render handed over whole and no longer needed: the browser has downloaded it. */
    fun discardShared(path: String) {
        File(path).parentFile?.takeIf { it.parentFile?.name == SHARED_DIR }?.deleteRecursively()
    }

    @Suppress("LongParameterList")
    private suspend fun cut(
        trackId: Long,
        source: File,
        engine: Engine,
        plan: TrimPlan,
        mode: TrimMode,
        mediaUri: Uri?,
        peaks: SourceWaveform,
        suffix: String = context.getString(R.string.trim_copy_suffix),
        lyrics: LyricsBeforeTrim? = null,
    ): TrimResult {
        val scratchDir = File(context.cacheDir, SCRATCH_DIR).apply { mkdirs() }
        val scratch = File(scratchDir, "${UUID.randomUUID()}.${engine.extension(source)}")
        return try {
            guarded(source) {
                val tagsCopied = render(source, engine, plan, scratch)
                if (!tagsCopied && mode == TrimMode.REPLACE) {
                    return@guarded TrimResult.Failed(TrimFailure.TAGS_NOT_COPIED)
                }
                val output = if (mode == TrimMode.REPLACE) {
                    replace(source, mediaUri, scratch)
                } else {
                    saveCopy(source, scratch, engine.extension(source), suffix)
                }
                if (output == null) {
                    TrimResult.Failed(TrimFailure.WRITE_FAILED)
                } else {
                    peaks.cutTo(plan)?.let { waveformCacheService.store(output, it) }
                    val movedLyrics = updateLibrary(trackId, output, plan, replaced = mode == TrimMode.REPLACE, lyrics)
                    TrimResult.Done(output, tagsLost = !tagsCopied, movedLyrics = movedLyrics)
                }
            }
        } finally {
            scratch.delete()
        }
    }

    /** The cut itself, with the tags carried over where the engine drops them; false when they could not be. */
    private suspend fun render(source: File, engine: Engine, plan: TrimPlan, target: File): Boolean {
        engine.run(source, target, plan)
        if (!engine.dropsTags) return true
        MuxerBoxes.strip(target)
        val copied = fileTagWriter.copyTags(source, target)
        if (!copied) {
            KitsuLog.w(
                TAG,
                "The trim of ${source.name} is untagged: ${MuxerBoxes.layout(target)}",
                category = ErrorCategory.FILE_SYSTEM,
            )
        }
        return copied
    }

    /** Turns whatever a cut throws into the failure the screen can name. */
    @Suppress("TooGenericExceptionCaught") // codecs and the resolver throw unchecked; a failed trim must not crash
    private suspend fun guarded(source: File, block: suspend () -> TrimResult): TrimResult = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: NothingLeftToKeepException) {
        TrimResult.Failed(TrimFailure.NOTHING_LEFT)
    } catch (e: UnsupportedTrimException) {
        KitsuLog.w(TAG, "Cannot trim ${source.name}: ${e.message}", category = ErrorCategory.FILE_SYSTEM)
        TrimResult.Failed(TrimFailure.UNSUPPORTED)
    } catch (e: Exception) {
        KitsuLog.e(TAG, "Trimming ${source.name} failed", e, category = ErrorCategory.FILE_SYSTEM)
        TrimResult.Failed(TrimFailure.WRITE_FAILED)
    }

    /** The consent request when the platform will not let the app rewrite [uri] yet, or null. */
    private fun writeConsent(uri: Uri?): IntentSender? {
        uri ?: return null
        return try {
            context.contentResolver.openFileDescriptor(uri, "rw")?.close()
            null
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw e
            MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender
        }
    }

    /** Through [FileReplacer], which never leaves the source half written; it throws when it could not. */
    private suspend fun replace(source: File, mediaUri: Uri?, scratch: File): String? {
        if (!source.canWrite() && mediaUri == null) return null
        fileReplacer.replace(source, mediaUri, scratch)
        return source.path
    }

    /** Beside the source when the folder takes it, else through MediaStore, and into Music/Kitsu if it refuses. */
    private fun saveCopy(source: File, scratch: File, extension: String, suffix: String): String? {
        val folder = source.parentFile ?: return null
        val name = uniqueFileName(folder, "${source.nameWithoutExtension} ($suffix)", extension)
        if (folder.canWrite()) {
            val target = File(folder, name)
            scratch.copyTo(target)
            return target.path
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return insertIntoMediaStore(scratch, name, relativePathOf(folder)) ?: insertIntoMediaStore(
            scratch,
            uniqueFileName(appMusicFolder(), name.substringBeforeLast('.'), extension),
            "${Environment.DIRECTORY_MUSIC}/${appMusicFolder().name}/",
        )
    }

    private fun insertIntoMediaStore(scratch: File, name: String, relativePath: String?): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || relativePath == null) return null
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, audioMimeTypeOf(name.substringAfterLast('.')))
            put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
        }
        val uri = context.insertPending(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) { out ->
            scratch.inputStream().use { it.copyTo(out) }
            true
        } ?: return null
        return context.pathOfContentUri(uri)
    }

    private fun relativePathOf(folder: File): String? {
        val root = Environment.getExternalStorageDirectory().path
        val path = folder.path
        return if (path.startsWith(root)) path.removePrefix(root).trim('/') + "/" else null
    }

    private suspend fun updateLibrary(
        trackId: Long,
        outputPath: String,
        plan: TrimPlan,
        replaced: Boolean,
        lyrics: LyricsBeforeTrim?,
    ): MovedLyrics? {
        MediaScannerConnection.scanFile(context, arrayOf(outputPath), null, null)
        val request = userPreferencesRepository.scannerPreferences.first().toScanRequest()
        mediaScannerService.scanSingleFile(outputPath, request)
        if (!replaced) return null
        replacedFiles.announce(ReplacedFile(trackId, plan))
        // Moments of the old file mean something else now: bookmarks follow the audio or go with it.
        database.withTransaction {
            trackStatsDao.clearSavedPosition(trackId)
            bookmarkDao.getForTrack(trackId).forEach { bookmark ->
                val start = plan.mapPosition(bookmark.positionMs * MICROS_PER_MILLI)
                if (start == null) {
                    bookmarkDao.delete(bookmark)
                } else {
                    val end = bookmark.endPositionMs?.let { plan.mapPosition(it * MICROS_PER_MILLI) }
                    bookmarkDao.update(
                        bookmark.copy(
                            positionMs = start / MICROS_PER_MILLI,
                            endPositionMs = end?.div(MICROS_PER_MILLI),
                        ),
                    )
                }
            }
        }
        return lyrics?.let { trimmedLyrics.follow(it, plan) }
    }

    /** The source's waveform, spread over its length; either may be unknown, and then nothing is cut. */
    private class SourceWaveform(val levels: FloatArray?, val durationUs: Long?) {
        fun cutTo(plan: TrimPlan): FloatArray? {
            val source = levels ?: return null
            val duration = durationUs ?: return null
            return trimmedWaveform(source, duration, plan, Constants.WAVEFORM_BAR_COUNT)
        }
    }

    private enum class Engine(val dropsTags: Boolean) {
        MP3(false),
        FLAC(false),
        WAV(false),
        ADTS(false),
        MP4(true),
        REENCODE(true),
        ;

        fun extension(source: File): String = if (this == REENCODE) "m4a" else source.extension.lowercase()

        suspend fun run(source: File, target: File, plan: TrimPlan) = when (this) {
            MP3 -> Mp3Cutter.cut(source, target, plan)
            FLAC -> FlacCutter.cut(source, target, plan)
            WAV -> WavCutter.cut(source, target, plan)
            ADTS -> AdtsCutter.cut(source, target, plan)
            MP4 -> Mp4Remuxer.cut(source, target, plan)
            REENCODE -> AacTranscoder.transcode(source, target, plan)
        }
    }

    private fun engineFor(source: File): Engine = when (source.extension.lowercase()) {
        "mp3" -> Engine.MP3
        "flac" -> Engine.FLAC
        "wav" -> Engine.WAV
        "aac" -> Engine.ADTS
        "m4a", "mp4" -> if (holdsAac(source)) Engine.MP4 else Engine.REENCODE
        else -> Engine.REENCODE
    }

    /** An M4A may hold ALAC, which the muxer does not take; only AAC is remuxed. */
    @Suppress("TooGenericExceptionCaught") // an unreadable file simply is not remuxable
    private fun holdsAac(source: File): Boolean = try {
        withMediaExtractor(source.path) {
            it.selectFirstAudioTrack()?.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
        }
    } catch (e: Exception) {
        KitsuLog.i(TAG, "Cannot probe ${source.name}: ${e.message}")
        false
    }

    private companion object {
        const val TAG = "AudioTrimmer"
        const val SCRATCH_DIR = "trim"

        /** Must match the `cache-path` FileProvider hands out in `res/xml/file_paths.xml`. */
        const val SHARED_DIR = "shared_trims"
        const val SHARED_KEEP_MS = 60 * 60 * 1000L
        const val MICROS_PER_MILLI = 1_000L
    }
}
