package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Bulk deletion removes real files, so a rule that cannot name one winner must keep the whole group. */
class KeepRuleTest {

    private fun copy(id: Long, path: String, bitrate: Int? = 320, size: Long = 10, added: Long = 0) = Track(
        id = id,
        title = "Song",
        artist = "Artist",
        duration = 200_000,
        filePath = path,
        fileName = path.substringAfterLast('/'),
        fileSize = size,
        bitrate = bitrate,
        dateAdded = added,
    )

    @Test
    fun `best quality keeps the highest bitrate, then the bigger file`() {
        val low = copy(1, "/m/a.mp3", bitrate = 128)
        val high = copy(2, "/m/b.mp3", bitrate = 320, size = 5)
        val highBigger = copy(3, "/m/c.mp3", bitrate = 320, size = 9)

        assertEquals(highBigger, keptCopy(listOf(low, high, highBigger), KeepRule.BEST_QUALITY))
    }

    @Test
    fun `a tie names no winner`() {
        assertNull(keptCopy(listOf(copy(1, "/m/a.mp3"), copy(2, "/n/a.mp3")), KeepRule.BEST_QUALITY))
        assertNull(keptCopy(listOf(copy(1, "/m/a.mp3"), copy(2, "/n/a.mp3")), KeepRule.SHORTEST_PATH))
    }

    @Test
    fun `the folder rule wants exactly one copy inside the folder, not a name prefix`() {
        val inside = copy(1, "/Music/Rock/a.mp3")
        val lookalike = copy(2, "/Music/Rockabilly/a.mp3")
        val elsewhere = copy(3, "/Download/a.mp3")

        assertEquals(inside, keptCopy(listOf(inside, lookalike, elsewhere), KeepRule.IN_FOLDER, "/Music/Rock"))
        assertNull(keptCopy(listOf(lookalike, elsewhere), KeepRule.IN_FOLDER, "/Music/Rock"))
        assertNull(keptCopy(listOf(inside, copy(4, "/Music/Rock/b.mp3")), KeepRule.IN_FOLDER, "/Music/Rock"))
    }

    @Test
    fun `path length and date rules pick their end`() {
        val short = copy(1, "/m/a.mp3", added = 5)
        val long = copy(2, "/music/albums/a.mp3", added = 9)

        assertEquals(short, keptCopy(listOf(short, long), KeepRule.SHORTEST_PATH))
        assertEquals(long, keptCopy(listOf(short, long), KeepRule.LONGEST_PATH))
        assertEquals(short, keptCopy(listOf(short, long), KeepRule.OLDEST))
        assertEquals(long, keptCopy(listOf(short, long), KeepRule.NEWEST))
    }

    @Test
    fun `groups without a winner lose nothing and every other group keeps one copy`() {
        val decided = listOf(copy(1, "/m/a.mp3", bitrate = 128), copy(2, "/m/b.mp3", bitrate = 320))
        val undecided = listOf(copy(3, "/m/c.mp3"), copy(4, "/n/c.mp3"))

        assertEquals(setOf(1L), copiesToDelete(listOf(decided, undecided), KeepRule.BEST_QUALITY))
    }

    @Test
    fun `folders are offered by how many copies they hold`() {
        val groups = listOf(
            listOf(copy(1, "/a/x.mp3"), copy(2, "/b/x.mp3")),
            listOf(copy(3, "/b/y.mp3"), copy(4, "/c/y.mp3")),
        )

        assertEquals(listOf("/b", "/a", "/c"), copyFolders(groups))
    }
}
