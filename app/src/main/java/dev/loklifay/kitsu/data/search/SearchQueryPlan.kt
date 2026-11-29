package dev.loklifay.kitsu.data.search

import dev.loklifay.kitsu.domain.model.MatchSource
import kotlin.math.max
import kotlin.math.roundToInt

data class SearchVariant(val match: String, val source: MatchSource)

/**
 * Everything the search layer needs for one query string: the FTS variants to try in order, and the
 * GLOB pattern that covers what FTS cannot (a fragment inside a word, CJK, Ё against Е).
 */
data class SearchPlan(
    val tokens: List<String>,
    val fieldScope: String?,
    val variants: List<SearchVariant>,
    val globPattern: String,
) {
    val isBlank: Boolean get() = tokens.isEmpty()
}

fun buildSearchPlan(raw: String): SearchPlan {
    val (scope, rest) = splitFieldScope(raw.trim())
    val tokens = tokenize(rest)
    if (tokens.isEmpty()) return SearchPlan(emptyList(), scope, emptyList(), "")

    val variants = LinkedHashMap<String, SearchVariant>()
    fun offer(source: MatchSource, words: List<String>) {
        if (words.isEmpty()) return
        val match = matchExpression(words, scope)
        variants.getOrPut(match) { SearchVariant(match, source) }
    }

    offer(MatchSource.EXACT, tokens)
    rest.swapKeyboardLayout()?.let { offer(MatchSource.LAYOUT, tokenize(it)) }
    rest.transliterateToCyrillic()?.let { offer(MatchSource.TRANSLIT, tokenize(it)) }
    rest.transliterateToLatin()?.let { offer(MatchSource.TRANSLIT, tokenize(it)) }

    return SearchPlan(
        tokens = tokens,
        fieldScope = scope,
        variants = variants.values.toList(),
        globPattern = "*" + tokens.joinToString(" ").toSearchGlob() + "*",
    )
}

/**
 * Shortened-prefix retries for when nothing matched: a mid-word typo survives the first letters, so "металика"
 * reaches «Металлика» through `метал*`; Kotlin-side scoring then ranks the real match first.
 */
fun SearchPlan.typoVariants(): List<SearchVariant> {
    if (tokens.isEmpty()) return emptyList()
    val shortened = tokens.map { token ->
        if (token.length < MIN_TYPO_LENGTH) {
            token
        } else {
            token.take(max(MIN_TYPO_PREFIX, (token.length * TYPO_KEEP_RATIO).roundToInt()))
        }
    }
    if (shortened == tokens) return emptyList()
    return listOf(SearchVariant(matchExpression(shortened, fieldScope), MatchSource.TYPO))
}

/**
 * The passes one search makes, shared by the list and its count so they cannot drift: variants until [isDone],
 * then the GLOB fallback and typo retries only for a query that found nothing.
 */
internal suspend fun SearchPlan.runPasses(
    isDone: () -> Boolean,
    isEmpty: () -> Boolean,
    fts: suspend (SearchVariant) -> Unit,
    glob: suspend () -> Unit,
) {
    for (variant in variants) {
        fts(variant)
        if (isDone()) break
    }
    if (isEmpty()) glob()
    if (isEmpty()) typoVariants().forEach { fts(it) }
}

/**
 * Bare prefix terms, ANDed. Quoting is not an option: FTS4 drops the star after a phrase and ignores a column
 * prefix before one. [tokenize] keeps letters and digits, lowercased, so OR/AND/NOT/NEAR become ordinary words.
 */
private fun matchExpression(tokens: List<String>, scope: String?): String = tokens.joinToString(" ") { token ->
    if (scope == null) "$token*" else "$scope:$token*"
}

private fun splitFieldScope(raw: String): Pair<String?, String> {
    val separator = raw.indexOf(':')
    if (separator <= 0) return null to raw
    val prefix = raw.take(separator).trim().lowercase()
    val column = FIELD_ALIASES[prefix] ?: return null to raw
    return column to raw.substring(separator + 1)
}

/**
 * Tokenized exactly like unicode61 does it: letters and digits are token characters, everything
 * else separates. CJK runs stay whole, which is why they need the GLOB fallback.
 */
internal fun tokenize(raw: String): List<String> = raw.lowercase()
    .split { !it.isLetterOrDigit() }
    .filter { it.isNotEmpty() }

private inline fun String.split(isSeparator: (Char) -> Boolean): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    for (char in this) {
        if (isSeparator(char)) {
            if (current.isNotEmpty()) {
                parts += current.toString()
                current.clear()
            }
        } else {
            current.append(char)
        }
    }
    if (current.isNotEmpty()) parts += current.toString()
    return parts
}

private val FIELD_ALIASES: Map<String, String> = mapOf(
    "title" to "title",
    "track" to "title",
    "song" to "title",
    "название" to "title",
    "трек" to "title",
    "artist" to "artist",
    "артист" to "artist",
    "исполнитель" to "artist",
    "album" to "album",
    "альбом" to "album",
    "albumartist" to "album_artist",
    "album_artist" to "album_artist",
    "genre" to "genre",
    "жанр" to "genre",
    "composer" to "composer",
    "композитор" to "composer",
    "lyricist" to "lyricist",
    "слова" to "lyricist",
    "conductor" to "conductor",
    "дирижёр" to "conductor",
    "дирижер" to "conductor",
    "orchestra" to "orchestra",
    "оркестр" to "orchestra",
    "work" to "work",
    "произведение" to "work",
)

private const val MIN_TYPO_LENGTH = 5
private const val MIN_TYPO_PREFIX = 3
private const val TYPO_KEEP_RATIO = 0.6
