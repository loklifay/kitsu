package dev.loklifay.kitsu.service.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A controller's page arguments are someone else's numbers: none of them may wrap into the list's middle. */
class BrowsePageTest {

    private val list = (0 until 10).toList()

    @Test
    fun `a page is its slice of the list`() {
        assertEquals(listOf(4, 5), list.page(BrowsePage(page = 2, pageSize = 2)))
    }

    @Test
    fun `a page far past the end is empty rather than an overflow`() {
        assertEquals(emptyList<Int>(), list.page(BrowsePage(page = Int.MAX_VALUE, pageSize = Int.MAX_VALUE)))
    }

    @Test
    fun `negative arguments ask for nothing past the start`() {
        assertEquals(emptyList<Int>(), list.page(BrowsePage(page = 0, pageSize = -5)))
        assertEquals(listOf(0, 1), list.page(BrowsePage(page = -3, pageSize = 2)))
    }
}
