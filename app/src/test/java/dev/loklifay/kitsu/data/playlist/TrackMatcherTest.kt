package dev.loklifay.kitsu.data.playlist

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrackMatcherTest {

    private val library = listOf(
        track(1, "Группа крови", "Кино", "/storage/emulated/0/Music/Кино/01 Группа крови.mp3", 285_000),
        track(2, "Штиль", "Ария", "/storage/emulated/0/Music/Ария/Штиль.mp3", 278_000),
        track(3, "Master of Puppets", "Metallica", "/storage/emulated/0/Music/Metallica/master.mp3", 515_000),
        track(4, "Back in Black", "AC/DC", "/storage/emulated/0/Music/ACDC/back.mp3", 255_000),
        track(5, "Ёлка на снегу", "Зимовье Зверей", "/storage/emulated/0/Music/zz/elka.mp3", 200_000),
        track(6, "Intro", "Кино", "/storage/emulated/0/Music/Кино/intro.mp3", 30_000),
        track(7, "Intro", "Ария", "/storage/emulated/0/Music/Ария/intro.mp3", 40_000),
    )

    private val matcher = TrackMatcher(library)

    @Test
    fun `an exact path is matched with high confidence`() {
        val result = matcher.match(ImportedEntry(filePath = library[0].filePath))

        assertEquals(1L, result.track?.id)
        assertEquals(MatchConfidence.HIGH, result.confidence)
    }

    @Test
    fun `a path shared by a cue image's tracks is settled by the track number a backup kept`() {
        val image = cueImage()

        val result = TrackMatcher(library + image).match(ImportedEntry(filePath = IMAGE, title = "?", cueTrack = 2))

        assertEquals(12L, result.track?.id)
    }

    @Test
    fun `a path shared by a cue image's tracks is settled by the title an M3U carried`() {
        val result = TrackMatcher(library + cueImage()).match(ImportedEntry(filePath = IMAGE, title = "Война"))

        assertEquals(13L, result.track?.id)
    }

    @Test
    fun `a path shared by a cue image's tracks with nothing else to go on matches none of them by path`() {
        val result = TrackMatcher(library + cueImage()).match(ImportedEntry(filePath = IMAGE))

        assertNull(result.track)
    }

    @Test
    fun `a cue track a backup kept does not match the whole image now at its path`() {
        val wholeImage = track(20, "image", "Кино", IMAGE, 840_000)
        val entry = ImportedEntry(filePath = IMAGE, title = "?", cueTrack = 2)

        val result = TrackMatcher(library + wholeImage).match(entry)

        assertNull(result.track)
    }

    @Test
    fun `a cue track a backup kept does not match another track left of its image`() {
        val onlyFirst = cueImage().take(1)
        val entry = ImportedEntry(filePath = IMAGE, title = "?", cueTrack = 2)

        val result = TrackMatcher(library + onlyFirst).match(entry)

        assertNull(result.track)
    }

    @Test
    fun `a cue track a backup kept is found by file name among the tracks left of its image`() {
        val leftOfImage = TrackMatcher(library + cueImage().filter { it.cue?.number != 2 })
        val moved = "/storage/emulated/0/Old/image.flac"

        val third = leftOfImage.match(ImportedEntry(filePath = moved, cueTrack = 3))
        val second = leftOfImage.match(ImportedEntry(filePath = moved, title = "?", cueTrack = 2))

        assertEquals(13L, third.track?.id)
        assertNull(second.track)
    }

    @Test
    fun `a cue track a backup kept does not match by names another track of its image`() {
        val second = cueImage()[1].copy(title = "Intro", artist = "Nova", duration = 33_000)
        val entry = ImportedEntry(filePath = IMAGE, title = "Intro", artist = "Nova", durationMs = 28_000, cueTrack = 1)

        assertNull(TrackMatcher(listOf(second)).match(entry).track)
        assertNull(TrackMatcher(listOf(second)).match(entry.copy(artist = "Nova feat. Echo")).track)
        assertEquals(12L, TrackMatcher(listOf(second)).match(entry.copy(cueTrack = 2)).track?.id)
    }

    @Test
    fun `a cue track a backup kept is found by names in a file of its own`() {
        val split = track(20, "Intro", "Nova", "/music/01.flac", 28_000)
        val entry = ImportedEntry(filePath = IMAGE, title = "Intro", artist = "Nova", durationMs = 28_000, cueTrack = 1)

        assertEquals(MatchConfidence.HIGH, TrackMatcher(listOf(split)).match(entry).confidence)
    }

    @Test
    fun `a windows path from a desktop export still matches by file name`() {
        val result = matcher.match(ImportedEntry(filePath = """D:\Music\Metallica\master.mp3"""))

        assertEquals(3L, result.track?.id)
        assertEquals(MatchConfidence.HIGH, result.confidence)
    }

    @Test
    fun `an ambiguous file name falls through to the metadata`() {
        val result = matcher.match(
            ImportedEntry(filePath = "/elsewhere/intro.mp3", title = "Intro", artist = "Ария"),
        )

        assertEquals(7L, result.track?.id)
    }

    @Test
    fun `artist and title match with no path at all, as in a spotify export`() {
        val result = matcher.match(ImportedEntry(title = "Штиль", artist = "Ария"))

        assertEquals(2L, result.track?.id)
        assertEquals(MatchConfidence.HIGH, result.confidence)
    }

    @Test
    fun `metadata matching ignores case and diacritics`() {
        val result = matcher.match(ImportedEntry(title = "ГРУППА КРОВИ", artist = "кино"))

        assertEquals(1L, result.track?.id)
    }

    @Test
    fun `elka matches whether the export wrote yo or ye`() {
        assertEquals(5L, matcher.match(ImportedEntry(title = "Елка на снегу", artist = "Зимовье Зверей")).track?.id)
        assertEquals(5L, matcher.match(ImportedEntry(title = "Ёлка на снегу", artist = "Зимовье зверей")).track?.id)
    }

    @Test
    fun `a spotify remaster suffix does not prevent the match`() {
        val result = matcher.match(
            ImportedEntry(title = "Master of Puppets - Remastered 2017", artist = "Metallica"),
        )

        assertEquals(3L, result.track?.id)
        assertTrue(result.confidence != MatchConfidence.NONE)
    }

    @Test
    fun `a featured artist list still resolves to the right track`() {
        val result = matcher.match(ImportedEntry(title = "Back in Black", artist = "AC/DC, Brian Johnson"))

        assertEquals(4L, result.track?.id)
    }

    @Test
    fun `duration picks between two tracks with the same name`() {
        val short = matcher.match(ImportedEntry(title = "Intro", artist = "Кино", durationMs = 30_000))
        assertEquals(6L, short.track?.id)
    }

    @Test
    fun `the same artist and title at a far-off length is not taken for certain`() {
        val result = matcher.match(ImportedEntry(title = "Intro", artist = "Кино", durationMs = 180_000))

        assertTrue(result.confidence != MatchConfidence.HIGH) { "confidence was ${result.confidence}" }
    }

    @Test
    fun `a unique file name at a far-off length is not taken for certain`() {
        val result = matcher.match(ImportedEntry(filePath = "/elsewhere/master.mp3", durationMs = 120_000))

        assertTrue(result.confidence != MatchConfidence.HIGH) { "confidence was ${result.confidence}" }
    }

    @Test
    fun `a length the library does not know keeps a single name match certain`() {
        val unknown = TrackMatcher(listOf(track(1, "Штиль", "Ария", "/music/shtil.mp3", 0)))

        val result = unknown.match(ImportedEntry(title = "Штиль", artist = "Ария", durationMs = 278_000))

        assertEquals(1L, result.track?.id)
        assertEquals(MatchConfidence.HIGH, result.confidence)
    }

    @Test
    fun `the album settles two equal names of the same length`() {
        val twoAlbums = TrackMatcher(
            listOf(
                track(1, "Кукушка", "Кино", "/music/a/kukushka.mp3", 400_000).copy(album = "Звезда по имени Солнце"),
                track(2, "Кукушка", "Кино", "/music/b/kukushka.mp3", 400_000).copy(album = "Последний герой"),
            ),
        )

        val result = twoAlbums.match(
            ImportedEntry(title = "Кукушка", artist = "Кино", album = "последний герой", durationMs = 400_000),
        )

        assertEquals(2L, result.track?.id)
        assertEquals(MatchConfidence.HIGH, result.confidence)
    }

    @Test
    fun `equal names nothing else tells apart are left for the user with the other as an alternative`() {
        val twoAlbums = TrackMatcher(
            listOf(
                track(1, "Кукушка", "Кино", "/music/a/kukushka.mp3", 400_000).copy(album = "Звезда по имени Солнце"),
                track(2, "Кукушка", "Кино", "/music/b/kukushka.mp3", 400_000).copy(album = "Последний герой"),
            ),
        )

        val result = twoAlbums.match(ImportedEntry(title = "Кукушка", artist = "Кино", durationMs = 400_000))

        assertEquals(MatchConfidence.MEDIUM, result.confidence)
        assertEquals(setOf(1L, 2L), (listOfNotNull(result.track) + result.alternatives).map { it.id }.toSet())
    }

    @Test
    fun `near titles nothing tells apart are left for the user in either order`() {
        val signals = listOf(
            track(1, "Signal", "Nova", "/music/a/signal.mp3", 200_000),
            track(2, "Signal", "Nova", "/music/b/signal.mp3", 200_000),
        )
        val entry = ImportedEntry(title = "Signal Live", artist = "Nova", durationMs = 200_000)

        for (library in listOf(signals, signals.reversed())) {
            val result = TrackMatcher(library).match(entry)

            assertEquals(MatchConfidence.MEDIUM, result.confidence)
            assertEquals(setOf(1L, 2L), (listOfNotNull(result.track) + result.alternatives).map { it.id }.toSet())
        }
        assertEquals(MatchConfidence.HIGH, TrackMatcher(signals.take(1)).match(entry).confidence)
    }

    @Test
    fun `the entry's own title wins over a longer one that contains it`() {
        val titles = listOf(
            track(1, "Signal Live", "Nova", "/music/a/live.mp3", 200_000),
            track(2, "Signal", "Nova", "/music/b/signal.mp3", 200_000),
        )
        val entry = ImportedEntry(title = "Signal", artist = "Nova feat. Echo", durationMs = 200_000)

        for (library in listOf(titles, titles.reversed())) {
            val result = TrackMatcher(library).match(entry)

            assertEquals(2L, result.track?.id)
            assertEquals(MatchConfidence.HIGH, result.confidence)
        }
    }

    @Test
    fun `a track that is simply absent is reported as unmatched`() {
        val result = matcher.match(ImportedEntry(title = "Creep", artist = "Radiohead"))

        assertNull(result.track)
        assertEquals(MatchConfidence.NONE, result.confidence)
    }

    @Test
    fun `a wrong duration downgrades a name-only match`() {
        val result = matcher.match(
            ImportedEntry(title = "Master of Puppets live", artist = "Metallica", durationMs = 900_000),
        )

        assertTrue(result.confidence != MatchConfidence.HIGH) { "confidence was ${result.confidence}" }
    }

    @Test
    fun `a partial match offers the runners up`() {
        val result = matcher.match(ImportedEntry(title = "Intro"))

        assertNotNull(result.track)
        assertTrue(result.alternatives.isNotEmpty()) { "the other Intro should be offered" }
    }

    @Test
    fun `an entry with nothing to go on is unmatched rather than guessed`() {
        assertEquals(MatchConfidence.NONE, matcher.match(ImportedEntry()).confidence)
        assertEquals(MatchConfidence.NONE, matcher.match(ImportedEntry(artist = "Кино")).confidence)
    }

    @Test
    fun `matchAll keeps the order of the file`() {
        val entries = listOf(
            ImportedEntry(title = "Штиль", artist = "Ария"),
            ImportedEntry(title = "Creep", artist = "Radiohead"),
            ImportedEntry(title = "Группа крови", artist = "Кино"),
        )

        val results = matcher.matchAll(entries)

        assertEquals(listOf(2L, null, 1L), results.map { it.track?.id })
    }

    @Test
    fun `an empty library matches nothing and does not throw`() {
        val empty = TrackMatcher(emptyList())

        assertEquals(MatchConfidence.NONE, empty.match(ImportedEntry(title = "Штиль", artist = "Ария")).confidence)
    }

    private fun track(id: Long, title: String, artist: String, path: String, duration: Long) = Track(
        id = id,
        title = title,
        artist = artist,
        duration = duration,
        filePath = path,
        fileName = path.substringAfterLast('/'),
        fileSize = 1,
    )

    private fun cueImage() = listOf("Группа крови", "Закрой за мной дверь", "Война").mapIndexed { index, title ->
        track(11L + index, title, "Кино", IMAGE, 280_000).copy(
            cue = TrackCue(
                index + 1,
                index * 280_000_000L,
                (index + 1) * 280_000_000L,
                "/storage/emulated/0/Music/image.cue",
            ),
        )
    }

    private companion object {
        const val IMAGE = "/storage/emulated/0/Music/image.flac"
    }
}
