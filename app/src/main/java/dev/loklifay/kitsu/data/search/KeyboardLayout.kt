package dev.loklifay.kitsu.data.search

/**
 * ЙЦУКЕН ↔ QWERTY, for the query typed without switching the keyboard: "rbyj" is "кино".
 * Direction is decided by whichever side matches more of the input.
 */
fun String.swapKeyboardLayout(): String? {
    if (isEmpty()) return null
    val toCyrillic = count { it in LATIN_TO_CYRILLIC }
    val toLatin = count { it in CYRILLIC_TO_LATIN }
    if (toCyrillic == 0 && toLatin == 0) return null

    val table = if (toCyrillic >= toLatin) LATIN_TO_CYRILLIC else CYRILLIC_TO_LATIN
    val swapped = map { table[it] ?: it }.joinToString("")
    return swapped.takeIf { it != this }
}

private const val QWERTY_KEYS = "qwertyuiop[]asdfghjkl;'zxcvbnm,.`"
private const val JCUKEN_KEYS = "йцукенгшщзхъфывапролджэячсмитьбюё"

private val LATIN_TO_CYRILLIC: Map<Char, Char> =
    QWERTY_KEYS.indices.associate { QWERTY_KEYS[it] to JCUKEN_KEYS[it] }

private val CYRILLIC_TO_LATIN: Map<Char, Char> =
    JCUKEN_KEYS.indices.associate { JCUKEN_KEYS[it] to QWERTY_KEYS[it] }
