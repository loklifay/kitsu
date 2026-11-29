package dev.loklifay.kitsu.data.search

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TransliteratorTest {

    @Test
    fun `latin names read as cyrillic`() {
        assertEquals("кино", "kino".transliterateToCyrillic())
        assertEquals("земфира", "zemfira".transliterateToCyrillic())
        assertEquals("ленинград", "leningrad".transliterateToCyrillic())
    }

    @Test
    fun `digraphs win over their prefixes`() {
        assertEquals("щи", "shchi".transliterateToCyrillic())
        assertEquals("шина", "shina".transliterateToCyrillic())
        assertEquals("чай", "chay".transliterateToCyrillic())
        assertEquals("жара", "zhara".transliterateToCyrillic())
        assertEquals("царь", "tsar".transliterateToCyrillic()?.plus("ь"))
    }

    @Test
    fun `y is short i at the end of a word and yeru inside it`() {
        assertEquals("мой", "moy".transliterateToCyrillic())
        assertEquals("мыши", "myshi".transliterateToCyrillic())
        assertEquals("мой край", "moy kray".transliterateToCyrillic())
    }

    @Test
    fun `cyrillic names read as latin`() {
        assertEquals("kino", "кино".transliterateToLatin())
        assertEquals("zemfira", "Земфира".transliterateToLatin())
        assertEquals("ariya", "ария".transliterateToLatin())
    }

    @Test
    fun `soft and hard signs disappear going to latin`() {
        assertEquals("shtil", "штиль".transliterateToLatin())
        assertEquals("obem", "объем".transliterateToLatin())
    }

    @Test
    fun `yo is folded onto e going to latin`() {
        assertEquals("elka", "ёлка".transliterateToLatin())
    }

    @Test
    fun `text in the wrong script returns null`() {
        assertNull("кино".transliterateToCyrillic())
        assertNull("kino".transliterateToLatin())
        assertNull("2024".transliterateToCyrillic())
        assertNull("夜に駆ける".transliterateToLatin())
    }

    @Test
    fun `digits and separators are preserved`() {
        assertEquals("группа крови", "gruppa krovi".transliterateToCyrillic())
        assertEquals("кино 90", "kino 90".transliterateToCyrillic())
    }
}
