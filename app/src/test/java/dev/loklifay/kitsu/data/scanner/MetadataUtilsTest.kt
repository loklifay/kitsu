package dev.loklifay.kitsu.data.scanner

import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MetadataUtilsTest {

    /** Text written in [charsetName], then read back as Latin-1. */
    private fun mangle(text: String, charsetName: String): String =
        String(text.toByteArray(Charset.forName(charsetName)), Charsets.ISO_8859_1)

    // ── Cyrillic (Windows-1251) ────────────────────────────────────────────────

    @Test
    fun `recovers cyrillic tag mangled as latin-1`() {
        val original = "Dan Balan(медляк 2011) - Шикарная версия песни."
        assertEquals(original, mangle(original, "windows-1251").tryFixMojibake())
    }

    @Test
    fun `recovers a fully cyrillic tag`() {
        val original = "Дискотека Авария"
        assertEquals(original, mangle(original, "windows-1251").tryFixMojibake())
    }

    // ── UTF-8 read as Latin-1 ──────────────────────────────────────────────────

    @Test
    fun `recovers utf-8 bytes read as latin-1`() {
        val original = "Агата Кристи — Как на войне"
        assertEquals(original, mangle(original, "UTF-8").tryFixMojibake())
    }

    @Test
    fun `recovers accented latin from utf-8 bytes read as latin-1`() {
        assertEquals("Motörhead", mangle("Motörhead", "UTF-8").tryFixMojibake())
        assertEquals("Sigur Rós", mangle("Sigur Rós", "UTF-8").tryFixMojibake())
    }

    // ── CJK ────────────────────────────────────────────────────────────────────

    @Test
    fun `recovers japanese tag mangled as latin-1`() {
        val original = "初音ミクの消失"
        assertEquals(original, mangle(original, "Shift_JIS").tryFixMojibake())
    }

    @Test
    fun `recovers simplified chinese tag mangled as latin-1`() {
        val original = "周杰倫 稻香"
        assertEquals(original, mangle(original, "GBK").tryFixMojibake())
    }

    @Test
    fun `recovers korean tag mangled as latin-1`() {
        val original = "소녀시대 다시 만난 세계"
        assertEquals(original, mangle(original, "EUC-KR").tryFixMojibake())
    }

    // ── Windows-1252 punctuation read as Latin-1 ───────────────────────────────

    @Test
    fun `repairs smart punctuation read as c1 controls`() {
        val mangled = mangle("Don’t Stop — Now…", "windows-1252")
        assertEquals("Don’t Stop — Now…", mangled.tryFixMojibake())
    }

    // ── False positives ────────────────────────────────────────────────────────

    @Test
    fun `leaves genuine accented latin names alone`() {
        assertNull("Motörhead".tryFixMojibake())
        assertNull("Björk".tryFixMojibake())
        assertNull("Café del Mar".tryFixMojibake())
        assertNull("Sigur Rós".tryFixMojibake())
        assertNull("Mötley Crüe".tryFixMojibake())
    }

    @Test
    fun `leaves short accented latin runs alone`() {
        // Scandinavian / German capitals sit in the same byte range as Cyrillic; only a run of
        // four or more may be re-decoded, which real Latin text never reaches.
        assertNull("ÆØÅ".tryFixMojibake())
        assertNull("Blue Öyster Cult".tryFixMojibake())
        assertNull("Højspænding".tryFixMojibake())
        assertNull("Señor Coconut".tryFixMojibake())
        assertNull("Fyra år på Sveavägen".tryFixMojibake())
    }

    @Test
    fun `leaves clean text alone`() {
        assertNull("Nothing Else Matters".tryFixMojibake())
        assertNull("Дискотека Авария".tryFixMojibake())
        assertNull("初音ミクの消失".tryFixMojibake())
        assertNull("".tryFixMojibake())
    }

    @Test
    fun `does not turn japanese bytes into cyrillic`() {
        val recovered = mangle("初音ミクの消失", "Shift_JIS").tryFixMojibake()
        assertEquals("初音ミクの消失", recovered)
    }

    // ── Call sites ─────────────────────────────────────────────────────────────

    @Test
    fun `resolveTitle prefers the repaired tag over the filename`() {
        val mangled = mangle("Шикарная версия", "windows-1251")
        assertEquals(
            "Шикарная версия",
            resolveTitle(mangled, "Шикарная версия - WaP.Ka4Ka.Ru (mp3cut.net)"),
        )
    }

    @Test
    fun `cleanMetadata repairs artist tags`() {
        val mangled = mangle("Агата Кристи", "windows-1251")
        assertEquals("Агата Кристи", cleanMetadata(mangled, default = "Неизвестный артист"))
    }

    @Test
    fun `cleanMetadata keeps a clean latin artist untouched`() {
        assertEquals("Motörhead", cleanMetadata("Motörhead", default = "Неизвестный артист"))
    }

    // ── Year ───────────────────────────────────────────────────────────────────

    @Test
    fun `parseTagYear keeps the year of a full date`() {
        assertEquals(2018, parseTagYear("20180717"))
        assertEquals(2018, parseTagYear("2018-07-17"))
        assertEquals(2018, parseTagYear("2018-07-17T10:00:00Z"))
    }

    @Test
    fun `parseTagYear reads a plain year as it is`() {
        assertEquals(1994, parseTagYear("1994"))
        assertEquals(1994, parseTagYear(" 1994 "))
    }

    @Test
    fun `parseTagYear drops what holds no year`() {
        assertNull(parseTagYear(null))
        assertNull(parseTagYear(""))
        assertNull(parseTagYear("0"))
        assertNull(parseTagYear("unknown"))
    }

    @Test
    fun `parseTagNumber reads a number with or without its total`() {
        assertEquals(3, parseTagNumber("3/12"))
        assertEquals(7, parseTagNumber(" 7 "))
        assertNull(parseTagNumber("0"))
        assertNull(parseTagNumber("/12"))
        assertNull(parseTagNumber(null))
    }
}
