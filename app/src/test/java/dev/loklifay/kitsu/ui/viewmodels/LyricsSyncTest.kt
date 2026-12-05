package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.LyricsParserService
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Tap sync can start at any line and, for timed text, stop early with the untapped tail following the
 * last tap; untimed text must be tapped through. Leaving unfinished restores the lines, offset included.
 */
class LyricsSyncTest {

    private val parser = LyricsParserService()
    private val lines = MutableStateFlow<List<LyricsLine>>(emptyList())
    private var positionMs = 0L
    private var playsSyncedTrack = true
    private val seeks = mutableListOf<Long>()
    private var finished: Pair<List<LyricsLine>, Boolean>? = null
    private val sync = LyricsSync(
        lines = lines,
        livePositionMs = { positionMs },
        seekTo = { seeks += it },
        playsSyncedTrack = { playsSyncedTrack },
        finish = { result, everyLine -> finished = result to everyLine },
    )

    @Test
    fun `a picked line plays from a little before it`() {
        lines.value = parser.parseLrc("[00:10.00]Раз\n[00:20.00]Два\n[00:30.00]Три")
        sync.begin(offsetMs = 0)

        sync.pick(1)

        assertEquals(1, sync.progress.value.lineIndex)
        assertEquals(listOf(17_000L), seeks)
    }

    @Test
    fun `a synced text stops early and its tail follows the last tap`() {
        lines.value = parser.parseLrc("[00:10.00]Раз\n[00:20.00]Два\n[00:30.00]Три")
        sync.begin(offsetMs = 0)
        sync.pick(1)
        positionMs = 22_000

        sync.tap()
        sync.finishEarly()

        val (result, everyLine) = requireNotNull(finished)
        assertEquals(listOf(10_000L, 22_000L, 32_000L), result.map { it.timestampMs })
        assertFalse(everyLine)
    }

    @Test
    fun `while another track plays the taps stay and nothing moves, but the sync can still finish`() {
        lines.value = parser.parseLrc("[00:10.00]Раз\n[00:20.00]Два\n[00:30.00]Три")
        sync.begin(offsetMs = 0)
        positionMs = 11_000
        sync.tap()
        playsSyncedTrack = false
        positionMs = 50_000

        sync.tap()
        sync.pick(2)
        sync.lineBack()
        sync.rewind()

        assertEquals(listOf(11_000L, 20_000L, 30_000L), lines.value.map { it.timestampMs })
        assertEquals(SyncProgress(lineIndex = 1, tapped = setOf(0), wasTimed = true), sync.progress.value)
        assertTrue(seeks.isEmpty())
        sync.finishEarly()
        assertEquals(listOf(11_000L, 21_000L, 31_000L), finished?.first?.map { it.timestampMs })
    }

    @Test
    fun `the offset is taken into the lines the sync works on`() {
        lines.value = parser.parseLrc("[00:10.00]Раз\n[00:20.00]Два")
        sync.begin(offsetMs = 1_000)

        assertEquals(listOf(9_000L, 19_000L), lines.value.map { it.timestampMs })
    }

    @Test
    fun `a text without times cannot stop early and is sent back to an untapped line`() {
        lines.value = parser.parsePlainText("Раз\nДва\nТри")
        sync.begin(offsetMs = 0)
        sync.pick(2)
        positionMs = 30_000

        sync.tap()
        sync.finishEarly()

        assertNull(finished)
        assertEquals(0, sync.progress.value.lineIndex)
        positionMs = 10_000
        sync.tap()
        positionMs = 20_000
        sync.tap()
        assertEquals(listOf(10_000L, 20_000L, 30_000L), finished?.first?.map { it.timestampMs })
        assertTrue(finished?.second == true)
    }

    @Test
    fun `leaving without finishing puts the lines back`() {
        val original = parser.parseLrc("[00:10.00]Раз\n[00:20.00]Два")
        lines.value = original
        sync.begin(offsetMs = 1_000)
        positionMs = 12_000
        sync.tap()

        sync.abandon()

        assertEquals(original, lines.value)
        assertFalse(sync.hasTaps)
    }
}
