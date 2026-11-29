package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.scanner.cue.readCueSheetFile
import dev.loklifay.kitsu.data.scanner.cue.readEmbeddedCueSheet
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.model.parseReplayGainTags
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagTextField
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX

/** Reads a file's ReplayGain tags; blocking, so never on the main thread. */
@Singleton
class ReplayGainTagReader @Inject constructor() {

    // jaudiotagger answers a container it cannot parse with any of six checked exceptions; each one
    // means the same here: the file carries no gain this reader can use.
    @Suppress("TooGenericExceptionCaught")
    fun read(file: File): ReplayGainValues = try {
        AudioTags.read(file)?.let { parseReplayGainTags(replayGainFields(it)) } ?: ReplayGainValues.NONE
    } catch (e: Exception) {
        KitsuLog.d(TAG, "No ReplayGain read from ${file.name}: ${e.message}")
        ReplayGainValues.NONE
    }

    /** A cue track's gains from its sheet's `REM REPLAYGAIN_*` lines, else the image's tags (album gain only). */
    fun readCueTrack(image: File, sheetPath: String, number: Int): ReplayGainValues {
        val sheet = if (sheetPath == image.path) readEmbeddedCueSheet(image) else readCueSheetFile(File(sheetPath))
        val track = sheet?.files?.flatMap { it.tracks }?.firstOrNull { it.number == number }
        val fromSheet = sheet?.let { parseReplayGainTags(it.remarks + track?.remarks.orEmpty()) }
        if (fromSheet != null && !fromSheet.isEmpty) return fromSheet
        val tags = read(image)
        return ReplayGainValues(
            albumGainDb = tags.albumGainDb ?: tags.trackGainDb,
            albumPeak = tags.albumPeak ?: tags.trackPeak,
        )
    }

    private companion object {
        const val TAG = "ReplayGainTagReader"
    }
}

/**
 * Every text field by the name the ReplayGain spec gives it: an ID3 TXXX frame by its description,
 * an MP4 `----:com.apple.iTunes:` field by the part after the last colon, a Vorbis comment as is.
 */
internal fun replayGainFields(tag: Tag): Map<String, String> {
    val fields = mutableMapOf<String, String>()
    for (field in tag.fields) {
        val body = (field as? AbstractID3v2Frame)?.body
        when {
            body is FrameBodyTXXX -> fields[body.description] = body.text
            field is TagTextField -> fields[field.id.substringAfterLast(':')] = field.content
        }
    }
    return fields
}
