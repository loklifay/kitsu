package dev.loklifay.kitsu.data.search

/** Latin ↔ Cyrillic transliteration for cross-script search; leans towards recall, a wrong variant matches nothing. */

fun String.transliterateToCyrillic(): String? {
    if (none { it in 'a'..'z' || it in 'A'..'Z' }) return null
    val source = lowercase()
    val result = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        val digraph = LATIN_DIGRAPHS.firstNotNullOfOrNull { (key, value) ->
            if (source.startsWith(key, i)) key to value else null
        }
        if (digraph != null) {
            result.append(digraph.second)
            i += digraph.first.length
            continue
        }
        val char = source[i]
        if (char == 'y') {
            // Word-final "y" is almost always й ("moy"), inside a word it is ы ("myshi").
            val next = source.getOrNull(i + 1)
            result.append(if (next == null || !next.isLetter()) 'й' else 'ы')
        } else {
            result.append(LATIN_SINGLES[char] ?: char)
        }
        i++
    }
    return result.toString().takeIf { it != source }
}

private fun Char.isCyrillic(): Boolean = lowercaseChar().let { it in 'а'..'я' || it == 'ё' }

fun String.transliterateToLatin(): String? {
    if (none { it.isCyrillic() }) return null
    val source = lowercase()
    val result = StringBuilder(source.length)
    for (char in source) {
        val replacement = CYRILLIC_SINGLES[char]
        if (replacement != null) result.append(replacement) else result.append(char)
    }
    return result.toString().takeIf { it != source }
}

/** Longest first: "shch" has to win over "sh". */
private val LATIN_DIGRAPHS: List<Pair<String, Char>> = listOf(
    "shch" to 'щ',
    "sch" to 'щ',
    "zh" to 'ж',
    "kh" to 'х',
    "ch" to 'ч',
    "sh" to 'ш',
    "ts" to 'ц',
    "yo" to 'ё',
    "yu" to 'ю',
    "ya" to 'я',
    "ye" to 'е',
    "ju" to 'ю',
    "ja" to 'я',
)

private val LATIN_SINGLES: Map<Char, Char> = mapOf(
    'a' to 'а', 'b' to 'б', 'c' to 'к', 'd' to 'д', 'e' to 'е', 'f' to 'ф',
    'g' to 'г', 'h' to 'х', 'i' to 'и', 'j' to 'й', 'k' to 'к', 'l' to 'л',
    'm' to 'м', 'n' to 'н', 'o' to 'о', 'p' to 'п', 'q' to 'к', 'r' to 'р',
    's' to 'с', 't' to 'т', 'u' to 'у', 'v' to 'в', 'w' to 'в', 'x' to 'х',
    'z' to 'з',
)

private val CYRILLIC_SINGLES: Map<Char, String> = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
    'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k",
    'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
    'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts",
    'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
    'э' to "e", 'ю' to "yu", 'я' to "ya",
)
