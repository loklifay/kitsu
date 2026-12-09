package dev.loklifay.kitsu.data.scanner.cue

/**
 * Changes to a sheet's text: null leaves a line as it is, blank removes it. Sheet-wide fields are the album's
 * (before the first `FILE`). [replayGain] holds `REM REPLAYGAIN_*` lines by name, unquoted as EAC writes them.
 */
data class CueSheetEdit(
    val title: String? = null,
    val performer: String? = null,
    val genre: String? = null,
    val date: String? = null,
    val discNumber: String? = null,
    val replayGain: Map<String, String?> = emptyMap(),
    val tracks: Map<Int, CueTrackEdit> = emptyMap(),
)

data class CueTrackEdit(
    val title: String? = null,
    val performer: String? = null,
    val songwriter: String? = null,
    val replayGain: Map<String, String?> = emptyMap(),
)

/**
 * [text] with this edit applied and every other line kept. Missing sheet lines go before the first `FILE`,
 * track lines right under their `TRACK`, indented like their neighbours. Track numbers are unique across a sheet.
 */
fun CueSheetEdit.applyTo(text: String): String {
    val newline = if ("\r\n" in text) "\r\n" else "\n"
    val lines = text.split(LINE_BREAK).toMutableList()
    // Bottom-up, so a line added under one track does not move the tracks still to be edited.
    trackLines(lines).asReversed().forEach { (number, at) ->
        val edit = tracks[number] ?: return@forEach
        edit.replayGain.entries.reversed().forEach { (name, value) ->
            lines.put(at, CueLine.Remark(name, bare = true), value)
        }
        lines.put(at, CueLine.Command(SONGWRITER), edit.songwriter)
        lines.put(at, CueLine.Command(PERFORMER), edit.performer)
        lines.put(at, CueLine.Command(TITLE), edit.title)
    }
    replayGain.forEach { (name, value) -> lines.put(HEADER, CueLine.Remark(name, bare = true), value) }
    lines.put(HEADER, CueLine.Remark(REM_GENRE), genre)
    lines.put(HEADER, CueLine.Remark(REM_DATE), date)
    lines.put(HEADER, CueLine.Remark(REM_DISC_NUMBER), discNumber)
    lines.put(HEADER, CueLine.Command(PERFORMER), performer)
    lines.put(HEADER, CueLine.Command(TITLE), title)
    return lines.joinToString(newline)
}

/** The index of each track's `TRACK` line, the first one where a number repeats. */
private fun trackLines(lines: List<String>): List<Pair<Int, Int>> = lines.indices
    .mapNotNull { index ->
        val words = lines[index].trim().split(WHITESPACE)
        val number = words.getOrNull(1)?.toIntOrNull()
        if (number != null && words.first().equals(TRACK, ignoreCase = true)) number to index else null
    }
    .distinctBy { it.first }

/** A line kind the edit can set: a command such as `TITLE`, or a named `REM`. */
private sealed interface CueLine {
    fun matches(line: String): Boolean

    fun render(value: String): String

    data class Command(val keyword: String) : CueLine {
        override fun matches(line: String) = line.trim().substringBefore(' ').equals(keyword, ignoreCase = true)

        override fun render(value: String) = "$keyword \"${value.quotable()}\""
    }

    data class Remark(val name: String, val bare: Boolean = false) : CueLine {
        override fun matches(line: String): Boolean {
            val trimmed = line.trim()
            return trimmed.substringBefore(' ').equals(REM, ignoreCase = true) &&
                trimmed.substringAfter(' ', "").trim().substringBefore(' ').equals(name, ignoreCase = true)
        }

        override fun render(value: String): String {
            val clean = value.quotable()
            return if (!bare && clean.any(Char::isWhitespace)) "$REM $name \"$clean\"" else "$REM $name $clean"
        }
    }
}

/**
 * Sets one line of a block: the sheet's header when [blockStart] is [HEADER], otherwise the track whose
 * `TRACK` line is at [blockStart]. A block ends at the next `TRACK` or `FILE`.
 */
private fun MutableList<String>.put(blockStart: Int, kind: CueLine, value: String?) {
    if (value == null) return
    val first = if (blockStart == HEADER) 0 else blockStart + 1
    val end = (first until size).firstOrNull { startsBlock(this[it]) } ?: size
    val existing = (first until end).filter { kind.matches(this[it]) }
    if (value.isBlank()) {
        existing.asReversed().forEach(::removeAt)
        return
    }
    val line = kind.render(value.trim())
    val at = existing.firstOrNull()
    when {
        at != null -> {
            this[at] = indentOf(this[at]) + line
            existing.drop(1).asReversed().forEach(::removeAt)
        }

        blockStart == HEADER -> add(end, line)

        else -> {
            val sibling = (first until end).firstOrNull { this[it].isNotBlank() }
            val indent = sibling?.let { indentOf(this[it]) } ?: (indentOf(this[blockStart]) + TRACK_INDENT)
            add(first, indent + line)
        }
    }
}

private fun startsBlock(line: String): Boolean {
    val keyword = line.trim().substringBefore(' ')
    return keyword.equals(TRACK, ignoreCase = true) || keyword.equals(FILE, ignoreCase = true)
}

private fun indentOf(line: String): String = line.takeWhile { it == ' ' || it == '\t' }

/** A cue value cannot escape a quote, so one becomes an apostrophe; a line break would end the line. */
private fun String.quotable(): String = replace('"', '\'').replace(LINE_BREAK, " ")

private val LINE_BREAK = Regex("\r?\n")
private val WHITESPACE = Regex("\\s+")
private const val HEADER = -1
private const val TRACK_INDENT = "  "
private const val TITLE = "TITLE"
private const val PERFORMER = "PERFORMER"
private const val SONGWRITER = "SONGWRITER"
private const val TRACK = "TRACK"
private const val FILE = "FILE"
private const val REM = "REM"
internal const val REM_GENRE = "GENRE"
internal const val REM_DATE = "DATE"
internal const val REM_DISC_NUMBER = "DISCNUMBER"
