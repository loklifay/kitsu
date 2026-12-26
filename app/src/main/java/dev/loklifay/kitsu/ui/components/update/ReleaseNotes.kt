package dev.loklifay.kitsu.ui.components.update

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

enum class NoteStyle { HEADING, BULLET, TEXT }

data class NoteLine(val style: NoteStyle, val text: AnnotatedString)

private val HEADING = Regex("""#{1,6}\s+(.*)""")
private val BULLET = Regex("""[-*]\s+(.*)""")
private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
private val BOLD = Regex("""\*\*(.+?)\*\*""")

/** Supports headings, bullets and bold; code and links become plain text. */
fun releaseNotes(markdown: String): List<NoteLine> = markdown.lines().map(String::trim).filter(String::isNotEmpty)
    .map { line ->
        val heading = HEADING.matchEntire(line)
        val bullet = BULLET.matchEntire(line)
        when {
            heading != null -> NoteLine(NoteStyle.HEADING, inline(heading.groupValues[1]))
            bullet != null -> NoteLine(NoteStyle.BULLET, inline(bullet.groupValues[1]))
            else -> NoteLine(NoteStyle.TEXT, inline(line))
        }
    }

private fun inline(markdown: String): AnnotatedString = buildAnnotatedString {
    val plain = markdown.replace(LINK, "$1").replace("`", "")
    var end = 0
    BOLD.findAll(plain).forEach { match ->
        append(plain.substring(end, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(match.groupValues[1]) }
        end = match.range.last + 1
    }
    append(plain.substring(end))
}
