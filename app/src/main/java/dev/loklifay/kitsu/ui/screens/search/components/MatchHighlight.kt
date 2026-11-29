package dev.loklifay.kitsu.ui.screens.search.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.loklifay.kitsu.data.search.toSortKey

/**
 * Where each word of [query] occurs in [text], merged where they touch. Folding is one character for one,
 * so a range in the folded text marks the same characters in the original.
 */
fun matchRanges(text: String, query: String): List<IntRange> {
    val folded = text.toSortKey()
    if (folded.length != text.length) return emptyList()
    val hits = query.split(WORD_BREAK)
        .filter { it.isNotBlank() }
        .map { it.toSortKey() }
        .distinct()
        .flatMap { word ->
            generateSequence(folded.indexOf(word)) { from -> folded.indexOf(word, from + 1).takeIf { it >= 0 } }
                .takeWhile { it >= 0 }
                .map { start -> start until start + word.length }
                .toList()
        }
        .sortedBy { it.first }
    return hits.fold(mutableListOf()) { merged, range ->
        val last = merged.lastOrNull()
        if (last != null && range.first <= last.last + 1) {
            merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
        } else {
            merged += range
        }
        merged
    }
}

fun highlightMatches(text: String, query: String, style: SpanStyle): AnnotatedString {
    val ranges = matchRanges(text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var cursor = 0
        ranges.forEach { range ->
            append(text, cursor, range.first)
            withStyle(style) { append(text, range.first, range.last + 1) }
            cursor = range.last + 1
        }
        append(text, cursor, text.length)
    }
}

private val WORD_BREAK = Regex("\\s+")
