package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A long queue's window: what goes in on either side of the playing item and what is let go behind
 * it, over a walk that is the list as listed or a seeded permutation of it.
 */
class QueueWindowTest {

    private val limits = WindowLimits(lowAhead = 5, lowBehind = 2, chunk = 10, keepBehind = 4, maxBehind = 8)
    private val listed = QueueSequence(LongArray(100) { it + 1L }, seed = null)

    /** Items at consecutive steps [from] until [to], laid out in the timeline in that order. */
    private fun window(from: Int, to: Int) = (from until to).mapIndexed { index, step -> WindowEntry(index, step) }

    @Test
    fun `a lone tapped item gets the walk after it and a little before it`() {
        val plan = planWindow(window(50, 51), current = 0, sequence = listed, cyclic = false, limits = limits)

        assertEquals((51 until 61).toList(), plan.append)
        assertEquals((40 until 50).toList(), plan.prepend)
        assertEquals(100 - 61, plan.remaining)
        assertEquals(40, plan.earlier)
    }

    @Test
    fun `nothing changes while both sides are long enough and the past is short`() {
        val plan = planWindow(window(40, 60), current = 5, sequence = listed, cyclic = false, limits = limits)

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `a finite walk stops at the end of the list`() {
        val plan = planWindow(window(90, 98), current = 5, sequence = listed, cyclic = false, limits = limits)

        assertEquals(listOf(98, 99), plan.append)
        assertEquals(0, plan.remaining)
    }

    @Test
    fun `a cyclic walk runs on past the end and reports no end`() {
        val plan = planWindow(window(90, 98), current = 5, sequence = listed, cyclic = true, limits = limits)

        assertEquals((98 until 108).toList(), plan.append)
        assertEquals(listOf(98, 99, 0, 1), plan.append.take(4).map(listed::positionAt))
        assertEquals(-1, plan.remaining)
        assertEquals(-1, plan.earlier)
    }

    @Test
    fun `the walk does not go back past the start of the list`() {
        val plan = planWindow(window(0, 20), current = 1, sequence = listed, cyclic = false, limits = limits)

        assertTrue(plan.prepend.isEmpty())
        assertEquals(0, plan.earlier)
    }

    @Test
    fun `far behind, only the oldest items from the list are let go`() {
        val entries = window(20, 40).toMutableList()
        entries[1] = WindowEntry(1, sourcePosition = null)

        assertEquals(listOf(0, 2, 3, 4, 5, 6, 7), planTrim(entries, current = 12, limits = limits))
    }

    @Test
    fun `a long past of items added by hand lets nothing of the list near the playing one go`() {
        val entries = (0 until 30).map { WindowEntry(it, sourcePosition = null) } +
            (0 until 10).map { WindowEntry(30 + it, sourcePosition = it) }

        assertTrue(planTrim(entries, current = 31, limits = limits).isEmpty())
    }

    @Test
    fun `a window settles for any run of items ahead of the list`() {
        for (byHand in 0..40) {
            for (current in byHand..byHand + 30) {
                assertTrue(passesToSettle(byHand, current) < MAX_PASSES, "$byHand by hand, playing $current")
            }
        }
    }

    /** Applies the plans one per pass, as the feeder does, until nothing changes. */
    private fun passesToSettle(byHand: Int, start: Int): Int {
        val positions = (List<Int?>(byHand) { null } + (0..40)).toMutableList()
        var current = start
        var frontier = LoadFrontier(from = 0, to = 41)
        repeat(MAX_PASSES) { pass ->
            val entries = positions.mapIndexed { index, position -> WindowEntry(index, position) }
            val plan = planWindow(entries, current, listed, cyclic = false, frontier, limits)
            frontier = plan.frontier
            val trim = planTrim(entries, current, limits)
            when {
                plan.append.isNotEmpty() -> {
                    positions.addAll(plan.appendAfter + 1, plan.append)
                    frontier = frontier.copy(to = plan.append.last() + 1)
                }

                plan.prepend.isNotEmpty() -> {
                    positions.addAll(plan.prependBefore, plan.prepend)
                    current += plan.prepend.size
                    frontier = frontier.copy(from = plan.prepend.first())
                }

                trim.isNotEmpty() -> {
                    trim.sortedDescending().forEach(positions::removeAt)
                    current -= trim.size
                    frontier = frontier.copy(from = null)
                }

                else -> return pass
            }
        }
        return MAX_PASSES
    }

    @Test
    fun `nothing is let go while the past is short`() {
        assertTrue(planTrim(window(20, 40), current = 8, limits = limits).isEmpty())
    }

    @Test
    fun `items queued by hand after the list do not stop it growing`() {
        val entries = window(40, 50) + (10 until 30).map { WindowEntry(it, sourcePosition = null) }

        val plan = planWindow(entries, current = 6, sequence = listed, cyclic = false, limits = limits)

        assertEquals((50 until 60).toList(), plan.append)
        assertEquals(9, plan.appendAfter)
    }

    @Test
    fun `a list play has not reached grows only once play comes near its end`() {
        val manual = (0 until 3).map { WindowEntry(it, sourcePosition = null) }
        val head = (0 until 4).map { WindowEntry(3 + it, sourcePosition = it) }

        val far = planWindow(manual + head, current = 0, sequence = listed, cyclic = true, limits = limits)
        val near = planWindow(manual + head, current = 2, sequence = listed, cyclic = true, limits = limits)

        assertTrue(far.isEmpty)
        assertEquals((4 until 14).toList(), near.append)
        assertTrue(near.prepend.isEmpty())
    }

    @Test
    fun `a list play has left behind does not grow`() {
        val entries = window(40, 50) + (10 until 15).map { WindowEntry(it, sourcePosition = null) }

        val plan = planWindow(entries, current = 12, sequence = listed, cyclic = false, limits = limits)

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `a queue without a source item has nothing to plan`() {
        val plan = planWindow(listOf(WindowEntry(0, null)), 0, listed, cyclic = false, limits = limits)

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `growth starts past what was loaded, not past an item removed from the end`() {
        val entries = window(40, 59)

        val plan = planWindow(entries, 15, listed, cyclic = false, frontier = LoadFrontier(40, 60), limits = limits)

        assertEquals((60 until 70).toList(), plan.append)
        assertEquals(100 - 70, plan.remaining)
    }

    @Test
    fun `an item moved to the end anchors growth but does not set where it starts`() {
        val steps = listOf(40) + (42 until 60) + 41
        val entries = steps.mapIndexed { index, step -> WindowEntry(index, step) }

        val plan = planWindow(entries, 16, listed, cyclic = false, frontier = LoadFrontier(40, 60), limits = limits)

        assertEquals((60 until 70).toList(), plan.append)
        assertEquals(19, plan.appendAfter)
    }

    @Test
    fun `growth backwards starts before what was loaded, not before an item removed from the start`() {
        val entries = window(41, 60)

        val plan = planWindow(entries, 1, listed, cyclic = false, frontier = LoadFrontier(40, 60), limits = limits)

        assertEquals((30 until 40).toList(), plan.prepend)
        assertEquals(30, plan.earlier)
    }

    @Test
    fun `a finite walk with no frontier starts past its outermost steps`() {
        val steps = listOf(40) + (42 until 60) + 41
        val entries = steps.mapIndexed { index, step -> WindowEntry(index, step) }

        val plan = planWindow(entries, 16, listed, cyclic = false, limits = limits)

        assertEquals((60 until 70).toList(), plan.append)
        assertEquals(LoadFrontier(40, 60), plan.frontier)
    }

    @Test
    fun `a cyclic walk with no frontier goes on from its edge items, past the wrap`() {
        val entries = ((95 until 100) + (0 until 5)).mapIndexed { index, step -> WindowEntry(index, step) }

        val plan = planWindow(entries, 6, listed, cyclic = true, limits = limits)

        assertEquals((5 until 15).toList(), plan.append)
    }

    @Test
    fun `a cyclic frontier carried into a finite walk counts within the list`() {
        assertEquals(LoadFrontier(95, 5), LoadFrontier(-5, 105).withinList(100))
        assertEquals(LoadFrontier(0, 100), LoadFrontier(0, 100).withinList(100))
    }

    @Test
    fun `a seeded walk visits every position once and comes back the same`() {
        val shuffled = QueueSequence(LongArray(1000) { it.toLong() }, seed = 42L)
        val again = QueueSequence(LongArray(1000) { it.toLong() }, seed = 42L)

        val positions = (0 until 1000).map(shuffled::positionAt)

        assertEquals((0 until 1000).toSet(), positions.toSet())
        assertEquals(positions, (0 until 1000).map(again::positionAt))
        positions.forEachIndexed { step, position -> assertEquals(step, shuffled.stepOf(position)) }
    }

    @Test
    fun `a shuffled window grows from where the playing item stands in the walk`() {
        val shuffled = QueueSequence(LongArray(100) { it.toLong() }, seed = 7L)
        val playing = shuffled.positionAt(30)

        val plan = planWindow(listOf(WindowEntry(0, playing)), 0, shuffled, cyclic = false, limits = limits)

        assertEquals((31 until 41).toList(), plan.append)
    }

    @Test
    fun `a run put after its anchor plays right after it, the rest keeping their order`() {
        // Timeline 0..3 plays as 2, 0, 3, 1; two items go in at timeline 1, after the old item 0.
        val order = orderWithRun(listOf(2, 0, 3, 1), at = 1, count = 2, anchor = 0, before = false)

        assertEquals(listOf(4, 0, 1, 2, 5, 3), order.toList())
    }

    @Test
    fun `a run put before its anchor plays right before it`() {
        val order = orderWithRun(listOf(1, 0), at = 0, count = 2, anchor = 0, before = true)

        assertEquals(listOf(3, 0, 1, 2), order.toList())
    }

    private companion object {
        const val MAX_PASSES = 20
    }
}
