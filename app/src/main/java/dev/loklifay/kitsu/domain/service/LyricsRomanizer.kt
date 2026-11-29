package dev.loklifay.kitsu.domain.service

import android.icu.text.Transliterator
import android.os.Build
import javax.inject.Inject
import javax.inject.Singleton

/** Latin letters for a piece of text; one instance serves one pass and is never shared between threads. */
fun interface Transliteration {
    fun toLatin(text: String): String
}

/**
 * Latin letters under lines in another script, via the platform's ICU transliterator (Android 10+).
 * ICU reads every Han character as Mandarin, so once any line holds kana the kanji stay as written.
 */
@Singleton
class LyricsRomanizer internal constructor(private val newTransliteration: (() -> Transliteration)?) {

    @Inject constructor() : this(platformTransliteration())

    fun canRomanize(lines: List<LyricsLine>): Boolean {
        if (newTransliteration == null) return false
        val japanese = lines.isJapanese()
        return lines.any { line -> line.text.hasLettersToRomanize(japanese) }
    }

    /** Blocking and not cheap (building the transliterator alone takes a while), so off the main thread. */
    fun romanize(lines: List<LyricsLine>): List<LyricsLine> {
        val transliteration = newTransliteration?.invoke() ?: return lines
        val japanese = lines.isJapanese()
        return lines.map { line ->
            if (!line.text.hasLettersToRomanize(japanese)) return@map line
            val latin = if (japanese) line.text.keepingHan(transliteration) else transliteration.toLatin(line.text)
            line.copy(romanization = latin.trim().takeIf { it.isNotEmpty() && it != line.text })
        }
    }
}

private fun List<LyricsLine>.isJapanese(): Boolean = any { line ->
    line.text.codePoints().anyMatch { Character.UnicodeScript.of(it) in KANA }
}

private fun String.hasLettersToRomanize(japanese: Boolean): Boolean = codePoints().anyMatch { codePoint ->
    if (!Character.isLetter(codePoint)) return@anyMatch false
    val script = Character.UnicodeScript.of(codePoint)
    script !in LATIN_OR_SHARED && !(japanese && script == Character.UnicodeScript.HAN)
}

/** Runs of kanji are copied through; everything between them is transliterated. */
private fun String.keepingHan(transliteration: Transliteration): String {
    val out = StringBuilder(length * 2)
    val run = StringBuilder()
    var runIsHan = false
    fun flush() {
        if (run.isEmpty()) return
        out.append(if (runIsHan) run else transliteration.toLatin(run.toString()))
        run.clear()
    }
    codePoints().forEach { codePoint ->
        val isHan = Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN
        if (isHan != runIsHan) {
            flush()
            runIsHan = isHan
        }
        run.appendCodePoint(codePoint)
    }
    flush()
    return out.toString()
}

private fun platformTransliteration(): (() -> Transliteration)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    {
        val transliterator = Transliterator.getInstance("Any-Latin")
        Transliteration { text -> transliterator.transliterate(text) }
    }
} else {
    null
}

private val KANA = setOf(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)

private val LATIN_OR_SHARED = setOf(
    Character.UnicodeScript.LATIN,
    Character.UnicodeScript.COMMON,
    Character.UnicodeScript.INHERITED,
)
