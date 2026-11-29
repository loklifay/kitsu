package dev.loklifay.kitsu.data.scanner.cue

import dev.loklifay.kitsu.data.scanner.WINDOWS_1251
import dev.loklifay.kitsu.data.scanner.legacyCharsetOf
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * A cue sheet's bytes as text: a byte-order mark, then strict UTF-8, then the legacy charset that makes the
 * values believable (EAC writes the system code page), Windows-1251 when none does.
 */
internal fun ByteArray.decodeCueText(): String = readCueText().text

/** The sheet's text and how it was stored, so an edit goes back in the same encoding. */
internal fun ByteArray.readCueText(): CueText {
    for ((mark, charset) in BYTE_ORDER_MARKS) {
        if (startsWith(mark)) return CueText(String(this, mark.size, size - mark.size, charset), charset, mark)
    }
    strictUtf8()?.let { return CueText(it, Charsets.UTF_8, byteOrderMark = null) }
    val charset = legacyCharsetOf(valueSample(String(this, Charsets.ISO_8859_1))) ?: WINDOWS_1251
    val resolved = charset ?: Charsets.ISO_8859_1
    return CueText(String(this, resolved), resolved, byteOrderMark = null)
}

internal class CueText(val text: String, private val charset: Charset, private val byteOrderMark: ByteArray?) {
    /**
     * [edited] in the sheet's own encoding while it can hold every character; otherwise UTF-8 with a
     * byte-order mark, which every cue reader that knows UTF-8 recognises.
     */
    val encoding: CueEncoding get() = CueEncoding(charset.name(), byteOrderMark != null)

    fun encode(edited: String): ByteArray {
        if (charset.newEncoder().canEncode(edited)) return (byteOrderMark ?: ByteArray(0)) + edited.toByteArray(charset)
        return UTF8_MARK + edited.toByteArray(Charsets.UTF_8)
    }
}

/** A sheet's charset by its canonical name (`windows-1251`, `UTF-8`, `Shift_JIS`), and whether a BOM leads it. */
data class CueEncoding(val charset: String, val byteOrderMark: Boolean)

/** The values of the lines that carry non-ASCII bytes, without the keywords that would outvote them. */
private fun valueSample(latin1: String): String = latin1.lineSequence()
    .filter { line -> line.any { it.code > ASCII_MAX } }
    .map { line ->
        val trimmed = line.trim()
        when {
            '"' in trimmed -> trimmed.substringAfter('"').substringBeforeLast('"')
            trimmed.startsWith("REM ", ignoreCase = true) -> trimmed.substringAfter(' ').substringAfter(' ')
            else -> trimmed.substringAfter(' ')
        }
    }
    .joinToString(" ")

private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun ByteArray.strictUtf8(): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(this))
        .toString()
} catch (_: CharacterCodingException) {
    null
}

private val UTF8_MARK = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

private val BYTE_ORDER_MARKS: List<Pair<ByteArray, Charset>> = listOf(
    UTF8_MARK to Charsets.UTF_8,
    byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE,
    byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE,
)

private const val ASCII_MAX = 0x7F
