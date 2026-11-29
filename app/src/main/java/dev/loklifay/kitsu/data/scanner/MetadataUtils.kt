package dev.loklifay.kitsu.data.scanner

/** U+FFFD, "??", or a third of the string in C1 controls or private use. */
internal fun String.hasGarbledChars(): Boolean {
    if (contains('\uFFFD') || contains("??")) return true
    if (length <= MIN_SAMPLE_LENGTH) return false

    val broken = count { it.code in C1_CONTROLS }
    val privateUse = count { it.code in PRIVATE_USE_AREA }
    val limit = length / GARBLED_SHARE
    return broken > limit || privateUse > limit
}

/**
 * True when this looks like [reference] (the file name) with its non-ASCII characters replaced by
 * '?'/U+FFFD or dropped.
 */
internal fun String.hasUnicodeLoss(reference: String): Boolean {
    if (isEmpty() || reference.isEmpty()) return false

    val refNonAscii = reference.count { it.code > ASCII_MAX }
    // '?' where the filename has none, but does have non-ASCII: the extractor replaced them.
    val replacedWithQuestionMarks = '?' in this && '?' !in reference && refNonAscii > 0
    val droppedNonAscii = refNonAscii > 0 &&
        none { it.code > ASCII_MAX } &&
        length < reference.length

    return replacedWithQuestionMarks || '\uFFFD' in this || droppedNonAscii
}

/**
 * The fixed string, or null if no fix was possible. [tryFixMojibake] covers bytes read as Latin-1; the
 * fallback below covers UTF-8 bytes read as Windows-1251.
 */
internal fun String.tryFixEncoding(): String? {
    tryFixMojibake()?.let { return it }

    val cp1251 = WINDOWS_1251 ?: return null
    val utf8 = String(toByteArray(cp1251), Charsets.UTF_8)
    return utf8.takeIf { !it.hasGarbledChars() && it.isNotBlank() }
}

/** The tag title, unless it is garbled or lossier than [fileNameNoExt]. */
internal fun resolveTitle(metadata: String?, fileNameNoExt: String): String {
    if (metadata.isNullOrBlank()) return fileNameNoExt

    // A recovered tag beats the filename: it lacks the download-site junk filenames carry.
    metadata.tryFixMojibake()?.let { return it }

    if (metadata.hasGarbledChars()) {
        val fixed = metadata.tryFixEncoding()?.takeIf { !it.hasUnicodeLoss(fileNameNoExt) }
        return fixed ?: fileNameNoExt
    }

    return if (metadata.hasUnicodeLoss(fileNameNoExt)) fileNameNoExt else metadata
}

/**
 * The stored artist of a track with no artist tag. The UI supplies the display text, so every scanner
 * stores the same value and the artists tab shows one entry.
 */
internal const val NO_ARTIST = ""

/** [metadata] repaired if garbled; [default] when absent, one of [ignoreValues], or unrecoverable. */
internal fun cleanMetadata(metadata: String?, default: String?, ignoreValues: Set<String> = emptySet()): String? {
    if (metadata.isNullOrBlank() || metadata in ignoreValues) return default
    metadata.tryFixMojibake()?.let { return it }
    if (metadata.hasGarbledChars()) return metadata.tryFixEncoding() ?: default

    return metadata
}

/** A year tag often carries the whole date ("2018-07-17", "20180717"); only the year is kept. */
internal fun parseTagYear(raw: String?): Int? =
    raw?.trim()?.takeWhile(Char::isDigit)?.take(YEAR_DIGITS)?.toIntOrNull()?.takeIf { it > 0 }

private const val YEAR_DIGITS = 4

/** A track or disc number, which tags often write as "3/12". */
internal fun parseTagNumber(raw: String?): Int? = raw?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

private const val ASCII_MAX = 0x7F

/** Bytes that a mis-decoded tag is full of and real text never contains. */
private val C1_CONTROLS = 0x80..0x9F
private val PRIVATE_USE_AREA = 0xE000..0xF8FF

/** Below this length a couple of odd characters mean nothing. */
private const val MIN_SAMPLE_LENGTH = 3

/** A third of the string being broken is what marks it as garbled. */
private const val GARBLED_SHARE = 3
