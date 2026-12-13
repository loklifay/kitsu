package dev.loklifay.kitsu.data.scanner.cue

import java.util.Locale

/**
 * A parsed cue sheet. [remarks] are the sheet's `REM` lines by upper-cased name (GENRE, DATE,
 * DISCNUMBER, REPLAYGAIN_ALBUM_GAIN, …); a track keeps its own.
 */
data class CueSheet(
    val title: String?,
    val performer: String?,
    val remarks: Map<String, String>,
    val files: List<CueFile>,
    val songwriter: String? = null,
) {
    /** True when a track has a number below 1, so tracks cannot be matched to rows. */
    val isBroken: Boolean get() = files.any { file -> file.tracks.any { it.number < 1 } }
}

/** One `FILE` line and the audio tracks that play out of it, in sheet order. */
data class CueFile(val name: String, val tracks: List<CueTrack>)

/** [startUs] is `INDEX 01`: the track's pregap (`INDEX 00`) plays at the end of the track before it. */
data class CueTrack(
    val number: Int,
    val title: String?,
    val performer: String?,
    val startUs: Long,
    val remarks: Map<String, String>,
    val songwriter: String? = null,
)

/**
 * Reads the subset of the cue format a player needs and skips data tracks and tracks without an index.
 * Null when no audio track is left or the sheet [CueSheet.isBroken].
 */
fun parseCueSheet(text: String): CueSheet? = parseCueSheetAsWritten(text)?.takeUnless { it.isBroken }

/** [parseCueSheet] that also returns a broken sheet. */
internal fun parseCueSheetAsWritten(text: String): CueSheet? {
    val builder = SheetBuilder()
    text.lineSequence().forEach { builder.accept(it.trim()) }
    return builder.build()
}

private class SheetBuilder {
    private val texts = CueTexts()
    private val remarks = mutableMapOf<String, String>()
    private val files = mutableListOf<CueFile>()

    private var fileName: String? = null
    private val fileTracks = mutableListOf<CueTrack>()
    private var track: TrackBuilder? = null

    fun accept(line: String) {
        val rest = line.substringAfter(' ', "").trim()
        when (val command = line.substringBefore(' ').uppercase()) {
            "FILE" -> startFile(rest)
            "TRACK" -> startTrack(rest)
            "TITLE", "PERFORMER", "SONGWRITER" -> (track?.texts ?: texts).set(command, unquote(rest))
            "INDEX" -> track?.index(rest)
            "REM" -> remark(rest)
        }
    }

    private fun startFile(rest: String) {
        finishFile()
        fileName = if (rest.startsWith('"')) unquote(rest) else rest.substringBeforeLast(' ')
    }

    private fun startTrack(rest: String) {
        finishTrack()
        val number = rest.substringBefore(' ').toIntOrNull()
        if (fileName == null || number == null) return
        track = TrackBuilder(number, audio = rest.substringAfter(' ', "").trim().equals("AUDIO", ignoreCase = true))
    }

    private fun remark(rest: String) {
        val name = rest.substringBefore(' ').uppercase()
        val value = unquote(rest.substringAfter(' ', ""))
        if (name.isNotEmpty() && value.isNotEmpty()) (track?.remarks ?: remarks)[name] = value
    }

    fun build(): CueSheet? {
        finishFile()
        if (files.isEmpty()) return null
        return CueSheet(texts.title, texts.performer, remarks.toMap(), files.toList(), texts.songwriter)
    }

    private fun finishTrack() {
        track?.build()?.let(fileTracks::add)
        track = null
    }

    private fun finishFile() {
        finishTrack()
        val name = fileName
        if (name != null && fileTracks.isNotEmpty()) files += CueFile(name, fileTracks.toList())
        fileName = null
        fileTracks.clear()
    }

    /** The quoted part up to the last quote (`FILE "a b.flac" WAVE`), or the bare value. */
    private fun unquote(value: String): String {
        val trimmed = value.trim()
        if (trimmed.startsWith('"')) {
            val close = trimmed.lastIndexOf('"')
            return if (close > 0) trimmed.substring(1, close) else trimmed.substring(1)
        }
        return trimmed
    }
}

/** `TITLE`, `PERFORMER` and `SONGWRITER`, the sheet's or one track's; blank is none. */
private class CueTexts {
    var title: String? = null
        private set
    var performer: String? = null
        private set
    var songwriter: String? = null
        private set

    fun set(command: String, value: String) {
        val text = value.ifBlank { null }
        when (command) {
            "TITLE" -> title = text
            "PERFORMER" -> performer = text
            "SONGWRITER" -> songwriter = text
        }
    }
}

private class TrackBuilder(val number: Int, val audio: Boolean) {
    val texts = CueTexts()
    val remarks = mutableMapOf<String, String>()
    private var index00: Long? = null
    private var index01: Long? = null

    fun index(value: String) {
        val number = value.substringBefore(' ').toIntOrNull() ?: return
        val position = parseCueTime(value.substringAfter(' ', "").trim()) ?: return
        when (number) {
            0 -> index00 = position
            1 -> index01 = position
        }
    }

    fun build(): CueTrack? {
        if (!audio) return null
        val start = index01 ?: index00 ?: return null
        return CueTrack(number, texts.title, texts.performer, start, remarks.toMap(), texts.songwriter)
    }
}

/** `mm:ss:ff` in microseconds, where a frame is 1/75 s and minutes may run past 59; null for anything else. */
internal fun parseCueTime(value: String): Long? {
    val parts = value.split(':')
    if (parts.size != CUE_TIME_PARTS) return null
    val (minutes, seconds, frames) = parts.map { it.toLongOrNull() ?: return null }
    if (minutes < 0 || seconds !in 0 until SECONDS_PER_MINUTE || frames !in 0 until FRAMES_PER_SECOND) return null
    return microsOf((minutes * SECONDS_PER_MINUTE + seconds) * FRAMES_PER_SECOND + frames, FRAMES_PER_SECOND)
}

/** [frames] at 75 a second as `mm:ss:ff`, the minutes running past 59 as the format allows. */
internal fun formatCueTime(frames: Long): String {
    val seconds = frames / FRAMES_PER_SECOND
    return String.format(
        Locale.ROOT,
        "%02d:%02d:%02d",
        seconds / SECONDS_PER_MINUTE,
        seconds % SECONDS_PER_MINUTE,
        frames % FRAMES_PER_SECOND,
    )
}

/**
 * [units] counted at [perSecond] in microseconds, rounded to the nearest: back at any rate up to 384 kHz
 * the nearest sample is the exact one, which is what lets playback cut a cue track on its sample.
 */
internal fun microsOf(units: Long, perSecond: Long): Long = (units * MICROS_PER_SECOND + perSecond / 2) / perSecond

private const val CUE_TIME_PARTS = 3
private const val SECONDS_PER_MINUTE = 60L
private const val FRAMES_PER_SECOND = 75L
private const val MICROS_PER_SECOND = 1_000_000L
