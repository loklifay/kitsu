package dev.loklifay.kitsu.domain.model

/**
 * The artists a credit names, main artist first: "A feat. B", "A (ft. B)", "A; B" and "A / B" name A and B.
 * "&", "and", "x" and the comma stay: they are as often part of one name ("Earth, Wind & Fire") as a join.
 */
fun creditedArtists(credit: String): List<String> {
    val unwrapped = BRACKETED_FEATURE.replace(credit) { " feat. ${it.groupValues[1]}" }
    val names = SEPARATOR.split(unwrapped).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    return if (names.size < 2) listOf(credit) else names
}

/** "(feat. B)" or "[ft. B]" anywhere in the credit, read as the plain form. */
private val BRACKETED_FEATURE =
    Regex("""\s*[(\[]\s*(?:feat\.?|ft\.?|featuring)\s+([^)\]]+)[)\]]""", RegexOption.IGNORE_CASE)

private val SEPARATOR = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+|\s*;\s*|\s+/\s+""", RegexOption.IGNORE_CASE)
