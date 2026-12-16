package dev.loklifay.kitsu.data.scanner

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

// Re-decodes tags read as Latin-1 ("ìåäëÿê" → "медляк"): clean UTF-8 is accepted outright, a legacy
// charset only when it yields coherent non-Latin text, so "Motörhead" and "Café" are never rewritten.

/** Null where the runtime lacks the charset; every caller has a plain fallback. */
private fun charsetOrNull(name: String): Charset? = if (Charset.isSupported(name)) Charset.forName(name) else null

/** The legacy Cyrillic encoding tags and Windows playlists are written in. */
internal val WINDOWS_1251: Charset? = charsetOrNull("windows-1251")

/** Charsets commonly mislabelled as Latin-1 in ID3 tags. Order breaks ties between equal scores. */
private val LEGACY_CHARSETS: List<Charset> = listOfNotNull(
    WINDOWS_1251, // Russian / Cyrillic, by far the most common case
    charsetOrNull("Shift_JIS"), // Japanese
    charsetOrNull("GBK"), // Simplified Chinese
    charsetOrNull("Big5"), // Traditional Chinese
    charsetOrNull("EUC-KR"), // Korean
    charsetOrNull("windows-1253"), // Greek
)

private val CP1252: Charset? = charsetOrNull("windows-1252")

private const val ASCII_MAX = 0x7F
private const val LATIN1_MAX = 0xFF

/** Never produced by real text: these are cp1252 punctuation bytes read as Latin-1. */
private val C1_CONTROLS = 0x80..0x9F

/** Single bytes 0xA1–0xDF, i.e. what Cyrillic turns into when force-fed to Shift_JIS. */
private val HALFWIDTH_KATAKANA = 0xFF61..0xFF9F

/** Consecutive high bytes marking a whole word in another charset; no European language stacks four accents. */
private const val MIN_HIGH_BYTE_RUN = 4

/** Letters the dominant script needs before a re-decode is believable. */
private const val MIN_RECOVERED_LETTERS = 4

/** Share of foreign letters that must belong to a single script. */
private const val SCRIPT_COHERENCE = 0.85f

/** Share of letters allowed to be leftover accents/oddities; a good decode leaves almost none. */
private const val MAX_NOISE_RATIO = 0.15f

/** Share of all letters that must be foreign; below this the string is really just Latin text. */
private const val MIN_FOREIGN_RATIO = 0.4f

/** Longest consonant run Russian words realistically reach ("контрстратегия" hits six). */
private const val MAX_CYRILLIC_CONSONANT_RUN = 6

private const val RUSSIAN_VOWELS = "аеёиоуыэюяАЕЁИОУЫЭЮЯ"

/** Punctuation that legitimately shows up in track/artist/album names. Anything else is noise. */
private const val ALLOWED_PUNCTUATION = ".,!?;:'\"‘’“”«»()[]{}<>-–—_/\\|&+*=@#%№…$~^`†"

/** Separates otherwise identical candidates by charset order. */
private const val PRIORITY_TIEBREAK = 0.001f

/** Penalty for a kana-free Han reading, the one outcome several CJK charsets can all produce. */
private const val HAN_ONLY_DISCOUNT = 0.9f

private val FORBIDDEN_CATEGORIES = setOf(
    CharCategory.UNASSIGNED,
    CharCategory.CONTROL,
    CharCategory.FORMAT,
    CharCategory.PRIVATE_USE,
    CharCategory.SURROGATE,
)

/** Script buckets for the tally; LATIN and NOISE never count as a recovery target, since mojibake itself is Latin. */
private enum class Script { CYRILLIC, GREEK, CJK, KANA, HANGUL, LATIN, NOISE }

/** [tryFixMojibake] with the original value as the fallback, for read paths outside the scanner. */
internal fun String.repairEncoding(): String = tryFixMojibake() ?: this

/**
 * Re-decodes a mis-read tag value, or returns null when it doesn't look mis-read. Text above U+00FF or pure ASCII
 * has no raw bytes to recover; stray Windows-1252 punctuation (smart quotes as C1 controls) is repaired either way.
 */
internal fun String.tryFixMojibake(): String? {
    val hasRecoverableBytes = isNotEmpty() && none { it.code > LATIN1_MAX } && any { it.code > ASCII_MAX }
    if (!hasRecoverableBytes) return null

    val bytes = toByteArray(Charsets.ISO_8859_1)

    bytes.decodeStrictly(Charsets.UTF_8)?.let { utf8 ->
        if (utf8.length < length && utf8.none { it.code in C1_CONTROLS }) return utf8.repairC1Punctuation()
    }

    if (longestHighByteRun() >= MIN_HIGH_BYTE_RUN) {
        bytes.bestLegacyDecoding()?.let { return it.second }
    }

    return repairC1Punctuation().takeIf { it != this }
}

/**
 * The legacy charset [sample] (non-UTF-8 text read as Latin-1) was most believably written in, judged
 * by the same gates as a tag. Meant for whole files, where only the non-ASCII words count.
 */
internal fun legacyCharsetOf(sample: String): Charset? {
    if (sample.any { it.code > LATIN1_MAX } || sample.longestHighByteRun() < MIN_HIGH_BYTE_RUN) return null
    return sample.toByteArray(Charsets.ISO_8859_1).bestLegacyDecoding()?.first
}

private fun ByteArray.bestLegacyDecoding(): Pair<Charset, String>? = LEGACY_CHARSETS
    .mapIndexedNotNull { priority, charset ->
        val decoded = decodeStrictly(charset) ?: return@mapIndexedNotNull null
        decoded.scoreAsRecovery(priority)?.let { Triple(charset, decoded, it) }
    }
    .maxByOrNull { it.third }
    ?.let { (charset, decoded) -> charset to decoded }

/**
 * How believable [this] is as the recovered text (higher is better), or null when it fails a hard gate.
 * [priority] only breaks exact ties, keeping the order of [LEGACY_CHARSETS] meaningful.
 */
private fun String.scoreAsRecovery(priority: Int): Float? {
    val tally = tallyScripts() ?: return null
    val dominantEntry = tally.byScript.maxByOrNull { it.value } ?: return null
    val score = tally.scoreDominant(dominantEntry) { longestConsonantRun() } ?: return null
    return score - priority * PRIORITY_TIEBREAK
}

/** Character counts the score is built from. */
private class ScriptTally(
    val considered: Int,
    val asciiLatin: Int,
    val noise: Int,
    val kana: Int,
    val byScript: Map<Script, Int>,
)

/**
 * Counts letters per script, or null when the text holds what real tags never contain: controls, soft hyphens,
 * unassigned code points or half-width katakana (what Cyrillic bytes 0xA1–0xDF become under Shift_JIS).
 */
private fun String.tallyScripts(): ScriptTally? {
    val tally = ScriptTallyBuilder()
    for (char in this) {
        if (char.category in FORBIDDEN_CATEGORIES || char.code in HALFWIDTH_KATAKANA) return null
        if (char.isWhitespace()) continue
        tally.considered++
        when {
            char.isDigit() -> Unit

            char.isLetter() -> tally.addLetter(char)

            char in ALLOWED_PUNCTUATION -> Unit

            // Stray ‰ ‚ € ¤ ¶ … are what a wrong charset produces; real titles lack them.
            else -> tally.noise++
        }
    }
    return tally.build()
}

private class ScriptTallyBuilder {
    var considered = 0
    var asciiLatin = 0
    var noise = 0
    var kana = 0
    val byScript = mutableMapOf<Script, Int>()

    fun addLetter(char: Char) {
        when (val script = char.script()) {
            Script.LATIN -> if (char.code <= ASCII_MAX) asciiLatin++ else noise++

            Script.NOISE -> noise++

            // Kana and kanji mix in Japanese, so they share a group; kana is also tallied to tell it from Chinese.
            Script.KANA -> {
                kana++
                byScript[Script.CJK] = (byScript[Script.CJK] ?: 0) + 1
            }

            else -> byScript[script] = (byScript[script] ?: 0) + 1
        }
    }

    fun build(): ScriptTally? =
        if (considered == 0) null else ScriptTally(considered, asciiLatin, noise, kana, byScript)
}

/**
 * Turns the tally into a 0..1 believability score, or null when one of the hard gates fails.
 * [consonantRun] is only evaluated for Cyrillic, where random bytes pile consonants up.
 */
private fun ScriptTally.scoreDominant(dominantEntry: Map.Entry<Script, Int>, consonantRun: () -> Int): Float? {
    val dominant = dominantEntry.value
    if (dominant < MIN_RECOVERED_LETTERS) return null
    if (dominantEntry.key == Script.CYRILLIC && consonantRun() > MAX_CYRILLIC_CONSONANT_RUN) return null

    val foreign = byScript.values.sum()
    val letters = foreign + asciiLatin
    val coherence = dominant.toFloat() / foreign
    val noiseRatio = noise.toFloat() / considered
    val foreignRatio = if (letters == 0) 0f else foreign.toFloat() / letters
    if (coherence < SCRIPT_COHERENCE || noiseRatio > MAX_NOISE_RATIO || foreignRatio < MIN_FOREIGN_RATIO) {
        return null
    }
    // Han without kana is ambiguous: Korean and Japanese bytes also decode to plausible hanzi under GBK.
    val ambiguity = if (dominantEntry.key == Script.CJK && kana == 0) HAN_ONLY_DISCOUNT else 1f
    return coherence * (1f - noiseRatio) * ambiguity
}

@Suppress("MagicNumber") // a Unicode block table: the ranges are the documentation
private fun Char.script(): Script = when (code) {
    in 0x0400..0x052F -> Script.CYRILLIC
    in 0x0370..0x03FF -> Script.GREEK
    in 0x3040..0x30FF, in 0x31F0..0x31FF -> Script.KANA
    in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xF900..0xFAFF -> Script.CJK
    in 0x1100..0x11FF, in 0x3130..0x318F, in 0xAC00..0xD7AF -> Script.HANGUL
    in 0x0041..0x005A, in 0x0061..0x007A, in 0x00C0..0x024F -> Script.LATIN
    else -> Script.NOISE
}

/**
 * Random bytes read as Cyrillic give consonant runs real Russian never has; this stops Japanese and Chinese tags
 * from being "recovered" as Cyrillic gibberish.
 */
private fun String.longestConsonantRun(): Int {
    var longest = 0
    var current = 0
    for (char in this) {
        if (char.script() == Script.CYRILLIC && char !in RUSSIAN_VOWELS) {
            current++
            if (current > longest) longest = current
        } else {
            current = 0
        }
    }
    return longest
}

/** Longest run of consecutive high bytes: a whole word in another charset, not a stray accent. */
private fun String.longestHighByteRun(): Int {
    var longest = 0
    var current = 0
    for (char in this) {
        if (char.code > ASCII_MAX) {
            current++
            if (current > longest) longest = current
        } else {
            current = 0
        }
    }
    return longest
}

/**
 * Maps stray C1 controls (U+0080–U+009F) back through Windows-1252. Those code points never occur
 * in real text; they are smart quotes, dashes and ellipses written as cp1252 and read as Latin-1.
 */
internal fun String.repairC1Punctuation(): String {
    val cp1252 = CP1252 ?: return this
    if (none { it.code in C1_CONTROLS }) return this
    return buildString(length) {
        for (char in this@repairC1Punctuation) {
            if (char.code in C1_CONTROLS) {
                val mapped = String(byteArrayOf(char.code.toByte()), cp1252).firstOrNull()
                // cp1252 leaves five of those bytes undefined; keep the original when unmappable.
                append(if (mapped != null && mapped != '�') mapped else char)
            } else {
                append(char)
            }
        }
    }
}

/** Null when a byte does not fit [charset]. */
internal fun ByteArray.decodeStrictly(charset: Charset): String? = try {
    charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(this))
        .toString()
} catch (_: CharacterCodingException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
