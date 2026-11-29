package dev.loklifay.kitsu.data.datastore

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
    fun `an empty array is a list emptied on purpose`() {
        assertEquals(emptyList<String>(), decodeStringList("[]"))
    }
}
