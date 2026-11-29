package dev.loklifay.kitsu.data.search

import java.text.Normalizer

/**
 * GLOB patterns that fold case, and for search also diacritics and Ё/Е. A character class is the
 * only way to fold Cyrillic in SQLite: LIKE, `lower()` and `COLLATE NOCASE` all only know ASCII.
 */

/** Case-only folding, used by smart playlist rules where a rule value is meant to be taken literally. */
fun String.toCaseFoldingGlob(): String = buildGlob { char ->
    val lower = char.lowercaseChar()
    val upper = char.uppercaseChar()
    if (lower == upper) lower.toString() else "$lower$upper"
}

/** Search folding: case plus every accented form of the same base letter, and Ё next to Е. */
fun String.toSearchGlob(): String = buildGlob { char -> foldingClass(char) }

/** The `*query*` pattern the small tables (albums, artists, folders, playlists) are scanned with. */
fun substringGlob(query: String): String = "*" + query.trim().toSearchGlob() + "*"

/** Lower case, no diacritics, Ё as Е, other runs collapsed to one space: the form playlist entries are matched in. */
fun String.foldForMatching(): String {
    val result = StringBuilder(length)
    for (char in this) {
        if (char.isLetterOrDigit()) {
            result.append(baseLetter(char) ?: char.lowercaseChar())
        } else if (result.isNotEmpty() && result.last() != ' ') {
            result.append(' ')
        }
    }
    return result.toString().trim()
}

/**
 * Whether [found] names what [wanted] does, after [foldForMatching]: most of the wanted words are in
 * it, so "Master of Puppets (Remastered)" still is "Master of Puppets" and "Ride the Lightning" is not.
 */
fun nameContains(found: String?, wanted: String): Boolean =
    found.orEmpty().foldForMatching().matchTokens().containsMost(wanted.foldForMatching().matchTokens())

/** [nameContains] both ways: neither name carries much the other lacks. */
fun sameName(found: String?, wanted: String): Boolean =
    nameContains(found, wanted) && nameContains(wanted, found.orEmpty())

private fun String.matchTokens(): Set<String> = split(' ').filter { it.isNotEmpty() }.toSet()

private fun Set<String>.containsMost(wanted: Set<String>): Boolean {
    if (wanted.isEmpty() || isEmpty()) return false
    val shared = wanted.count { it in this }
    return shared.toFloat() / wanted.size >= NAME_MATCH_THRESHOLD
}

private const val NAME_MATCH_THRESHOLD = 0.75f

/**
 * The column value text is ordered by in SQL: lower case, no diacritics, Ё as Е, everything else kept.
 * SQLite compares it byte-wise, which for this form is alphabetical within a script.
 */
fun String.toSortKey(): String {
    val result = StringBuilder(length)
    for (char in this) result.append(baseLetter(char) ?: char.lowercaseChar())
    return result.toString()
}

private inline fun String.buildGlob(classOf: (Char) -> String): String = buildString {
    for (char in this@buildGlob) {
        if (char in GLOB_WILDCARDS) {
            append('[').append(char).append(']')
            continue
        }
        val equivalents = classOf(char)
        if (equivalents.length <= 1) append(char) else append('[').append(equivalents).append(']')
    }
}

private fun foldingClass(char: Char): String {
    val base = baseLetter(char) ?: char.lowercaseChar()
    equivalenceClasses[base]?.let { return it }
    val lower = char.lowercaseChar()
    val upper = char.uppercaseChar()
    return if (lower == upper) lower.toString() else "$lower$upper"
}

/** The letter left after dropping combining marks, or null when the character has no base. */
private fun baseLetter(char: Char): Char? {
    if (char in UNFOLDED) return null
    STROKE_BASES[char.lowercaseChar()]?.let { return it }
    if (char.code < FIRST_DECOMPOSABLE) return null
    val decomposed = Normalizer.normalize(char.toString(), Normalizer.Form.NFD)
    val letters = decomposed.filter { !it.isCombiningMark() }
    return letters.singleOrNull()?.lowercaseChar()
}

private fun Char.isCombiningMark(): Boolean = when (category) {
    CharCategory.NON_SPACING_MARK,
    CharCategory.COMBINING_SPACING_MARK,
    CharCategory.ENCLOSING_MARK,
    -> true
    else -> false
}

/**
 * base letter -> every character that folds onto it, both cases. Built once from the ranges that
 * actually carry accents, so the table stays a few hundred entries.
 */
private val equivalenceClasses: Map<Char, String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    val groups = LinkedHashMap<Char, StringBuilder>()

    fun add(base: Char, char: Char) {
        val bucket = groups.getOrPut(base) { StringBuilder() }
        if (char !in bucket) bucket.append(char)
    }

    fun register(base: Char, char: Char) {
        add(base, base)
        add(base, base.uppercaseChar())
        add(base, char.lowercaseChar())
        add(base, char.uppercaseChar())
    }

    ACCENTED_RANGES.asSequence()
        .flatten()
        .map { it.toChar() }
        .filter { it.isLetter() }
        .mapNotNull { char -> baseLetter(char)?.takeIf { it != char.lowercaseChar() }?.to(char) }
        .forEach { (base, char) -> register(base, char) }
    STROKE_BASES.forEach { (char, base) -> register(base, char) }

    groups.mapValues { (_, chars) -> chars.toString() }
}

/** Latin-1 + Latin Extended A/B, Greek with tonos, Cyrillic, and Latin Extended Additional. */
private val ACCENTED_RANGES = listOf(
    0x00C0..0x024F,
    0x0386..0x03CE,
    0x0400..0x04FF,
    0x1E00..0x1EFF,
)

/**
 * Й is a letter in its own right, not И with a breve: nobody types one for the other, and folding
 * it would make "мои" match "мой". Ё is deliberately absent: folding it onto Е is the point.
 */
private val UNFOLDED = setOf('й', 'Й')

/** Letters whose base is a stroke or bar, so NFD leaves them untouched. */
private val STROKE_BASES = mapOf(
    'ø' to 'o',
    'ł' to 'l',
    'đ' to 'd',
    'ħ' to 'h',
    'ð' to 'd',
    'ŧ' to 't',
    'ı' to 'i',
)

private const val GLOB_WILDCARDS = "*?["

/** Nothing below Latin-1 Supplement decomposes, so ASCII skips the normalizer entirely. */
private const val FIRST_DECOMPOSABLE = 0x00C0
