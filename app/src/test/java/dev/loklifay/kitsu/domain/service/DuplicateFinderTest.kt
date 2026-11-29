package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.Track
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Deleting a track is not undoable, so the two modes must mean what they say: by tags is a
 * suggestion, by content is a promise that the files are the same bytes.
 */
class DuplicateFinderTest {

    private val finder = DuplicateFinder()

    @Test
    fun `tracks with the same title and artist group together`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky"),
                track(2, title = "Nightcall", artist = "Kavinsky"),
                track(3, title = "Protovision", artist = "Kavinsky"),
            ),
        )

        assertEquals(1, groups.size)
        assertEquals(listOf(1L, 2L), groups.single().map { it.id }.sorted())
    }

    @Test
    fun `case and stray spaces do not split a group`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky"),
                track(2, title = " NIGHTCALL ", artist = "kavinsky"),
            ),
        )

        assertEquals(1, groups.size)
    }

    @Test
    fun `the best bitrate is listed first, so the copy to keep is obvious`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky", bitrate = 128_000),
                track(2, title = "Nightcall", artist = "Kavinsky", bitrate = 320_000),
            ),
        )

        assertEquals(2L, groups.single().first().id)
    }

    @Test
    fun `Cyrillic case folds too — SQLite only ever folded ASCII`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Группа крови", artist = "Кино"),
                track(2, title = "ГРУППА КРОВИ", artist = "КИНО"),
            ),
        )

        assertEquals(1, groups.size)
    }

    /** One tagger writes Ё, the next writes Е; the copies are still the same recording. */
    @Test
    fun `yo and ye do not split a group`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Прованс", artist = "Ёлка"),
                track(2, title = "Прованс", artist = "Елка"),
            ),
        )

        assertEquals(1, groups.size)
    }

    /** A tagger that cannot type ö writes o. */
    @Test
    fun `diacritics do not split a group`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Jóga", artist = "Björk"),
                track(2, title = "Joga", artist = "Bjork"),
            ),
        )

        assertEquals(1, groups.size)
    }

    /** Punctuation is the taggers' own, not the recording's. */
    @Test
    fun `punctuation does not split a group`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall (Remastered)", artist = "Kavinsky"),
                track(2, title = "Nightcall - Remastered", artist = "Kavinsky"),
            ),
        )

        assertEquals(1, groups.size)
    }

    /** Folding must not go so far that two different songs become one. */
    @Test
    fun `different titles still stay apart`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky"),
                track(2, title = "Night Call Home", artist = "Kavinsky"),
            ),
        )

        assertTrue(groups.isEmpty())
    }

    @Test
    fun `the same tags on lengths far apart are two recordings, not one`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky", duration = 258_000),
                track(2, title = "Nightcall", artist = "Kavinsky", duration = 480_000),
            ),
            toleranceMs = 2_000,
        )

        assertEquals(emptyList<List<Track>>(), groups)
    }

    @Test
    fun `a length within the tolerance still counts as the same recording`() {
        val groups = finder.groupByTags(
            listOf(
                track(1, title = "Nightcall", artist = "Kavinsky", duration = 258_000),
                track(2, title = "Nightcall", artist = "Kavinsky", duration = 259_500),
            ),
            toleranceMs = 2_000,
        )

        assertEquals(listOf(1L, 2L), groups.single().map { it.id }.sorted())
    }

    @Test
    fun `a lone track is not a duplicate`() {
        assertEquals(emptyList<List<Track>>(), finder.groupByTags(listOf(track(1))))
    }

    @Test
    fun `identical files group by content`(@TempDir dir: File) = runTest {
        val first = write(dir, "a.mp3", "the same bytes")
        val second = write(dir, "b.mp3", "the same bytes")
        val other = write(dir, "c.mp3", "different bytes!")

        val groups = finder.groupByContent(listOf(first, second, other))

        assertEquals(1, groups.size)
        assertEquals(listOf("a.mp3", "b.mp3"), groups.single().map { File(it.filePath).name })
    }

    /** The head and tail agree, so only reading the whole file tells these two apart. */
    @Test
    fun `files that differ only in the middle are not identical`(@TempDir dir: File) = runTest {
        val first = writeBytes(dir, "a.flac", ByteArray(200_000))
        val second = writeBytes(dir, "b.flac", ByteArray(200_000).also { it[100_000] = 1 })

        assertEquals(emptyList<List<Track>>(), finder.groupByContent(listOf(first, second)))
    }

    /** Between one and two chunks long, the tail chunk is all that covers the end. */
    @Test
    fun `files under two chunks that differ in their last byte are not identical`(@TempDir dir: File) = runTest {
        val first = writeBytes(dir, "a.flac", ByteArray(96_000))
        val second = writeBytes(dir, "b.flac", ByteArray(96_000).also { it[it.lastIndex] = 1 })

        assertEquals(emptyList<List<Track>>(), finder.groupByContent(listOf(first, second)))
    }

    @Test
    fun `copies found identical are no longer so once one of them changes`(@TempDir dir: File) = runTest {
        val first = writeBytes(dir, "a.flac", ByteArray(200_000))
        val second = writeBytes(dir, "b.flac", ByteArray(200_000))
        val group = finder.groupByContent(listOf(first, second)).single()
        assertTrue(finder.stillIdentical(group))

        File(second.filePath).writeBytes(ByteArray(200_000).also { it[100_000] = 1 })

        assertFalse(finder.stillIdentical(group))
    }

    @Test
    fun `identical copies come back with the versions they were compared at`(@TempDir dir: File) = runTest {
        val first = writeBytes(dir, "a.flac", ByteArray(200_000))
        val second = writeBytes(dir, "b.flac", ByteArray(200_000))
        val group = finder.groupByContent(listOf(first, second)).single()

        val versions = finder.identicalVersions(group)

        assertEquals(
            group.associate { it.filePath to FileVersion.of(File(it.filePath)) },
            versions,
        )
    }

    @Test
    fun `files of different length are never compared`(@TempDir dir: File) = runTest {
        val first = write(dir, "a.mp3", "short")
        val second = write(dir, "b.mp3", "a good deal longer")

        assertEquals(emptyList<List<Track>>(), finder.groupByContent(listOf(first, second)))
    }

    @Test
    fun `progress counts only the files that are actually hashed`(@TempDir dir: File) = runTest {
        val first = write(dir, "a.mp3", "same size")
        val second = write(dir, "b.mp3", "same size")
        val odd = write(dir, "c.mp3", "a different length entirely")

        var total = -1
        finder.groupByContent(listOf(first, second, odd)) { _, count -> total = count }

        assertEquals(2, total) { "the odd-sized file should never be read" }
    }

    @Test
    fun `the hash covers the file's length as well as its bytes`(@TempDir dir: File) {
        val short = File(dir, "short.bin").apply { writeText("abc") }
        val long = File(dir, "long.bin").apply { writeText("abcd") }

        assertNotEquals(finder.partialHash(short), finder.partialHash(long))
    }

    @Test
    fun `an unreadable path has no hash rather than a crash`(@TempDir dir: File) {
        assertNull(finder.partialHash(File(dir, "missing.mp3")))
    }

    @Test
    fun `hashing is stable across calls`(@TempDir dir: File) {
        val file = File(dir, "a.bin").apply { writeText("stable") }

        assertEquals(finder.partialHash(file), finder.partialHash(file))
        assertTrue(finder.partialHash(file)!!.length == SHA256_HEX_LENGTH)
    }

    private fun write(dir: File, name: String, content: String): Track {
        val file = File(dir, name).apply { writeText(content) }
        return track(id = name.hashCode().toLong(), path = file.absolutePath, size = file.length())
    }

    private fun writeBytes(dir: File, name: String, content: ByteArray): Track {
        val file = File(dir, name).apply { writeBytes(content) }
        return track(id = name.hashCode().toLong(), path = file.absolutePath, size = file.length())
    }

    private fun track(
        id: Long,
        title: String = "Track $id",
        artist: String = "Artist",
        bitrate: Int? = null,
        path: String = "/music/$id.mp3",
        size: Long = 0,
        duration: Long = 0,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        duration = duration,
        filePath = path,
        fileName = "$id.mp3",
        fileSize = size,
        bitrate = bitrate,
    )
}

private const val SHA256_HEX_LENGTH = 64
