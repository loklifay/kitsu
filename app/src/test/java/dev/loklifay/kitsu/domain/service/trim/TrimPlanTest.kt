package dev.loklifay.kitsu.domain.service.trim

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What the editor hands the cutters: sorted, clamped spans with the cut-out pieces removed. */
class TrimPlanTest {

    @Test
    fun `a range with a piece cut from its middle keeps the two sides`() {
        val plan = TrimPlan.of(sourceDurationUs = 100, startUs = 10, endUs = 90, cuts = listOf(40L..60L))

        assertEquals(listOf(KeptSpan(10, 40), KeptSpan(60, 90)), plan.spans)
        assertEquals(60, plan.durationUs)
    }

    @Test
    fun `cuts arrive in any order and may overlap or run past the range`() {
        val plan = TrimPlan.of(100, 0, 100, cuts = listOf(70L..120L, 20L..30L, 25L..35L))

        assertEquals(listOf(KeptSpan(0, 20), KeptSpan(35, 70)), plan.spans)
    }

    /** A stored duration is often a few milliseconds short of the frames in the file. */
    @Test
    fun `keeping the end keeps everything after it, however long the file really is`() {
        val plan = TrimPlan.edges(sourceDurationUs = 100, headUs = 10, tailUs = 0)

        assertEquals(listOf(KeptSpan(10, TrimPlan.OPEN_END)), plan.spans)
        assertEquals(95L, plan.mapPosition(105))
    }

    @Test
    fun `handles past the ends are clamped to the source`() {
        val plan = TrimPlan.of(sourceDurationUs = 100, startUs = -5, endUs = 500)

        assertTrue(plan.keepsAllOf(100))
    }

    @Test
    fun `cutting everything leaves an empty plan`() {
        assertTrue(TrimPlan.of(100, 10, 90, cuts = listOf(0L..100L)).isEmpty)
    }

    @Test
    fun `the batch form takes the head and the tail`() {
        val plan = TrimPlan.edges(sourceDurationUs = 100, headUs = 15, tailUs = 5)

        assertEquals(listOf(KeptSpan(15, 95)), plan.spans)
        assertFalse(plan.keepsAllOf(100))
    }

    @Test
    fun `a moment maps past the removed pieces, and a removed one maps to nothing`() {
        val plan = TrimPlan.of(100, 10, 90, cuts = listOf(40L..60L))

        assertEquals(0L, plan.mapPosition(10))
        assertEquals(35L, plan.mapPosition(65))
        assertNull(plan.mapPosition(50))
        assertNull(plan.mapPosition(5))
        assertNull(plan.mapPosition(95))
    }

    @Test
    fun `a stretch keeps its end at a join and at the end of the output, and shrinks to what is left of it`() {
        val plan = TrimPlan.of(100, 10, 90, cuts = listOf(40L..60L))

        assertEquals(10L..30L, plan.mapSpan(20, 40))
        assertEquals(40L..60L, plan.mapSpan(70, 90))
        assertEquals(20L..40L, plan.mapSpan(30, 70))
        assertEquals(20L..30L, plan.mapSpan(30, 50))
        assertEquals(30L..35L, plan.mapSpan(50, 65))
        assertNull(plan.mapSpan(45, 60))
        assertEquals(0L..190L, TrimPlan.edges(100, headUs = 10, tailUs = 0).mapSpan(5, 200))
    }

    @Test
    fun `a split saves every kept span as a piece of its own`() {
        val pieces = TrimPlan.of(100, 10, 100, cuts = listOf(40L..45L, 70L..71L)).pieces()

        assertEquals(
            listOf(listOf(KeptSpan(10, 40)), listOf(KeptSpan(45, 70)), listOf(KeptSpan(71, TrimPlan.OPEN_END))),
            pieces.map { it.spans },
        )
    }

    @Test
    fun `a plan in milliseconds is the same plan in microseconds`() {
        val cases = listOf(
            TrimPlan.ofMillis(100, 0, 100) to TrimPlan.of(100_000, 0, 100_000),
            TrimPlan.ofMillis(100, 0, 250) to TrimPlan.of(100_000, 0, 250_000),
            TrimPlan.ofMillis(100, 10, 90, listOf(20L..40L, 30L..50L)) to
                TrimPlan.of(100_000, 10_000, 90_000, listOf(20_000L..40_000L, 30_000L..50_000L)),
            TrimPlan.ofMillis(100, 10, 100, listOf(40L..45L, 80L..100L)) to
                TrimPlan.of(100_000, 10_000, 100_000, listOf(40_000L..45_000L, 80_000L..100_000L)),
        )

        cases.forEach { (millis, micros) -> assertEquals(micros.spans, millis.spans) }
        assertEquals(listOf(KeptSpan(0, TrimPlan.OPEN_END)), cases[1].first.spans)
    }

    @Test
    fun `the fine waveform has a bar per 25 ms within its bounds`() {
        assertEquals(1_000, trimDetailBars(0))
        assertEquals(1_000, trimDetailBars(25_000))
        assertEquals(1_001, trimDetailBars(25_025))
        assertEquals(19_999, trimDetailBars(499_975))
        assertEquals(20_000, trimDetailBars(500_000))
        assertEquals(20_000, trimDetailBars(3_600_000))
    }
}
