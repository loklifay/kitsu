package dev.loklifay.kitsu.data.datastore

import dev.loklifay.kitsu.util.KitsuLog
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** List preferences are JSON arrays on disk; anything else reads as unset, never as a crash. */
class StoredListsTest {

    @Test
    fun `a list survives the round trip`() {
        val folders = listOf("/storage/emulated/0/Music", "/storage/1234-5678/Музыка")

        assertEquals(folders, decodeStringList(encodeStringList(folders)))
    }

    @Test
    fun `unset, blank, malformed or non-array values read as unset`() {
        assertNull(decodeStringList(null))
        assertNull(decodeStringList(""))
        assertNull(decodeStringList("not json"))
        assertNull(decodeStringList("""{"a":1}"""))
    }

    @Test
    fun `an unreadable value is logged once however often it is decoded`() {
        mockkObject(KitsuLog)
        try {
            repeat(3) { decodeStringList("[broken") }

            verify(exactly = 1) { KitsuLog.w(any(), any(), any(), any()) }
        } finally {
            unmockkObject(KitsuLog)
        }
    }

    @Test
    fun `an id list keeps the known ids in order, each once`() {
        val known = mapOf("a" to 1, "b" to 2)

        assertEquals(listOf(2, 1), decodeIdList("""["b","gone","a","b"]""", known::get))
        assertEquals(emptyList<Int>(), decodeIdList("[]", known::get))
        assertNull(decodeIdList("", known::get))
    }

    @Test
    fun `an empty array is a list emptied on purpose`() {
        assertEquals(emptyList<String>(), decodeStringList("[]"))
    }
}
