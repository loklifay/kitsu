package dev.loklifay.kitsu.data.scanner

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The generation pass starts with what plays next, and never adds what the library does not hold. */
class WaveformGenerationOrderTest {

    @Test
    fun `the queue's tracks come first, in queue order, and nothing is generated twice`() {
        val library = listOf("a", "b", "c", "d")

        assertEquals(listOf("c", "a", "b", "d"), queueFirst(library, listOf("c", "a", "c")))
    }

    @Test
    fun `a queued track the library no longer holds is left out`() {
        assertEquals(listOf("a", "b"), queueFirst(listOf("a", "b"), listOf("gone")))
    }
}
