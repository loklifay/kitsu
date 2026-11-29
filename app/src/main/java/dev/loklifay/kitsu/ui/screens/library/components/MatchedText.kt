package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import dev.loklifay.kitsu.ui.screens.search.components.highlightMatches

/** [text] with the words of [query] marked in the accent, or plain when there is no query. */
@Composable
fun matchedText(text: String, query: String?): AnnotatedString {
    val accent = MaterialTheme.colorScheme.primary
    return remember(text, query, accent) {
        if (query.isNullOrBlank()) {
            AnnotatedString(text)
        } else {
            highlightMatches(text, query, SpanStyle(color = accent, fontWeight = FontWeight.SemiBold))
        }
    }
}
