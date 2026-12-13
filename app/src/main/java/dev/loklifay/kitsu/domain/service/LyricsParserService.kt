package dev.loklifay.kitsu.domain.service

import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Parses standard LRC (`[mm:ss.xx] text`) and enhanced LRC with per-word `<mm:ss.xx>` timing. */
@Singleton
class LyricsParserService @Inject constructor() {

    fun parseLrc(lrcContent: String): List<LyricsLine> {
        if (lrcContent.isBlank()) return emptyList()

        val lines = lrcContent.lines()
        val offsetMs = lines.firstNotNullOfOrNull { OFFSET_PATTERN.matchEntire(it.trim()) }
            ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return lines
            .flatMap { parseLine(it.trim()) }
            .map { it.shiftedEarlier(offsetMs) }
            .sortedBy { it.timestampMs }
            .withTranslations()
    }

    /**
     * Lines sharing a timestamp after the first translate it, as Gramophone, Symfonium and MusicBee read them;
     * the sort is stable, so file order picks the original. Lines at zero stay apart: song credits pile up there.
     */
    private fun List<LyricsLine>.withTranslations(): List<LyricsLine> {
        val folded = ArrayList<LyricsLine>(size)
        for (line in this) {
            val previous = folded.lastOrNull()
            if (previous != null && line.timestampMs != 0L && line.timestampMs == previous.timestampMs) {
                folded[folded.lastIndex] = previous.translatedBy(line.text)
            } else {
                folded += line
            }
        }
        return folded
    }

    /** One raw LRC line can carry several timestamps for the same text, hence a list. */
    private fun parseLine(trimmed: String): List<LyricsLine> {
        val matches = TAG_PATTERN.findAll(trimmed).toList()
        // Metadata like [ar:Artist] has no timestamp; a shape check would also eat lyrics ending in "]".
        if (matches.isEmpty()) return emptyList()

        val tagged = trimmed.substring(matches.last().range.last + 1).trim()
        if (tagged.isEmpty()) return emptyList()

        val line = readTagged(tagged)
        return matches.map { match -> line.copy(timestampMs = match.toTimestampMs()) }
    }

    /**
     * Takes the word tags out of the text and keeps them as positions.
     * Whitespace on both sides of a tag is one gap.
     */
    private fun readTagged(tagged: String): LyricsLine {
        val text = StringBuilder()
        val words = ArrayList<LyricsWord>()
        var from = 0
        for (tag in WORD_TAG_PATTERN.findAll(tagged)) {
            text.appendAfterTag(tagged.substring(from, tag.range.first))
            words += LyricsWord(tag.toTimestampMs(), text.length)
            from = tag.range.last + 1
        }
        text.appendAfterTag(tagged.substring(from))
        val trimmed = text.trimEnd().toString()
        return LyricsLine(
            timestampMs = 0L,
            text = trimmed,
            words = words.map { it.copy(start = it.start.coerceAtMost(trimmed.length)) }.ifEmpty { null },
        )
    }

    private fun StringBuilder.appendAfterTag(piece: String) {
        append(if (isEmpty() || last().isWhitespace()) piece.trimStart() else piece)
    }

    /**
     * Written so that [parseLrc] reads the same lines back: word timing as enhanced LRC, a translation as
     * a second line with the same timestamp. [songOnly] leaves both out, for LRCLIB.
     */
    fun generateLrc(lines: List<LyricsLine>, songOnly: Boolean = false): String {
        val sb = StringBuilder()
        for (line in lines.sortedBy { it.timestampMs }) {
            val stamp = "[${clock(line.timestampMs)}]"
            sb.appendLine("$stamp ${if (songOnly) line.text else tagged(line)}")
            if (!songOnly) line.translation?.lines()?.forEach { sb.appendLine("$stamp $it") }
        }
        return sb.toString()
    }

    private fun tagged(line: LyricsLine): String = buildString {
        var from = 0
        for (word in line.words.orEmpty()) {
            append(line.text, from, word.start).append('<').append(clock(word.timestampMs)).append('>')
            from = word.start
        }
        append(line.text, from, line.text.length)
    }

    /** `mm:ss.xx` in ASCII digits regardless of locale, which players read. */
    private fun clock(timestampMs: Long): String = String.format(
        Locale.ROOT,
        "%02d:%02d.%02d",
        timestampMs / MS_PER_MINUTE,
        (timestampMs % MS_PER_MINUTE) / MS_PER_SECOND,
        (timestampMs % MS_PER_SECOND) / LRC_STEP_MS,
    )

    /** The text the editor shows: each translation line follows its line behind [TRANSLATION_MARK]. */
    fun editableText(lines: List<LyricsLine>): String = lines.joinToString("\n") { line ->
        buildString {
            append(line.text)
            line.translation?.lines()?.forEach { append('\n').append(TRANSLATION_MARK).append(' ').append(it) }
        }
    }

    /** Reads [editableText] back; a marked line with no line above it is kept as an ordinary one. */
    fun parseEditedText(text: String): List<LyricsLine> {
        val lines = ArrayList<LyricsLine>()
        for (raw in text.lines()) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val previous = lines.lastOrNull()
            val translated = trimmed.removePrefix(TRANSLATION_MARK).trim()
            if (previous != null && trimmed.startsWith(TRANSLATION_MARK) && translated.isNotEmpty()) {
                lines[lines.lastIndex] = previous.translatedBy(translated)
            } else {
                lines += LyricsLine(timestampMs = 0L, text = trimmed)
            }
        }
        return lines
    }

    fun parsePlainText(text: String): List<LyricsLine> = text.lines()
        .filter { it.isNotBlank() }
        .map { line ->
            LyricsLine(
                timestampMs = 0L,
                text = line.trim(),
            )
        }

    /** Returns -1 before the first line, and for text that carries no timestamps. */
    fun findCurrentLineIndex(lines: List<LyricsLine>, positionMs: Long): Int {
        if (!lines.isTimed()) return -1

        var low = 0
        var high = lines.lastIndex
        var current = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (lines[mid].timestampMs <= positionMs) {
                current = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return current
    }
}

/**
 * One line as sung. [translation] comes with the text (several translation lines are joined by a line
 * break); [romanization] is never stored and only filled in for display.
 */
data class LyricsLine(
    val timestampMs: Long,
    val text: String,
    val words: List<LyricsWord>? = null,
    val translation: String? = null,
    val romanization: String? = null,
)

private fun LyricsLine.translatedBy(text: String) =
    copy(translation = listOfNotNull(translation, text).joinToString("\n"))

/** A positive offset makes the text appear sooner, as LRC's `[offset:]` does; nothing moves before the start. */
fun LyricsLine.shiftedEarlier(offsetMs: Long): LyricsLine = movedBy(-offsetMs)

/**
 * Whether the lines carry real timestamps, which is what makes a line a place to seek to. Lines are
 * sorted and sync fills them top down, so a zero at the end means untimed text.
 */
fun List<LyricsLine>.isTimed(): Boolean = isNotEmpty() && last().timestampMs != 0L

/** A word's time and its start in [LyricsLine.text]; it runs to the next word or the end of the line. */
data class LyricsWord(val timestampMs: Long, val start: Int)

/** Part of a line's text, highlighted from [timestampMs] on. */
data class SungSpan(val timestampMs: Long, val text: String)

/** The text cut at its words; text before the first word starts with the line. */
fun LyricsLine.sungSpans(): List<SungSpan> {
    val starts = listOf(LyricsWord(timestampMs, 0)) + words.orEmpty()
    return starts
        .mapIndexed { index, word ->
            val end = starts.getOrNull(index + 1)?.start ?: text.length
            SungSpan(word.timestampMs, text.substring(word.start, end))
        }
        .filter { it.text.isNotEmpty() }
}

private const val MS_PER_MINUTE = 60_000L
private const val MS_PER_SECOND = 1_000L

/** LRC keeps hundredths, so two lines closer than this read back as one line and its translation. */
internal const val LRC_STEP_MS = 10L

/** Marks a translation line in the editor: `= Translation` under the line it translates. */
const val TRANSLATION_MARK = "="

/** `[mm:ss.xx]`, the line timestamp. */
private val TAG_PATTERN = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\]""")

/** `[offset:+250]`, in milliseconds per the LRC convention. */
private val OFFSET_PATTERN = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

/** `<mm:ss.xx>`, enhanced (karaoke) word timing. */
private val WORD_TAG_PATTERN = Regex("""<(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?>""")

private const val GROUP_MINUTES = 1
private const val GROUP_SECONDS = 2
private const val GROUP_FRACTION = 3

/** LRC fractions are 1–3 digits: ".5" is 500 ms, ".05" is 50 ms, ".005" is 5 ms. */
private const val FRACTION_DIGITS = 3

private fun MatchResult.toTimestampMs(): Long {
    val minutes = groupValues[GROUP_MINUTES].toLongOrNull() ?: 0L
    val seconds = groupValues[GROUP_SECONDS].toLongOrNull() ?: 0L
    val fractionMs = groupValues[GROUP_FRACTION]
        .padEnd(FRACTION_DIGITS, '0')
        .take(FRACTION_DIGITS)
        .toLongOrNull() ?: 0L
    return minutes * MS_PER_MINUTE + seconds * MS_PER_SECOND + fractionMs
}
