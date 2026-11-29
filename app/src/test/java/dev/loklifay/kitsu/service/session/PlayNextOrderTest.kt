package dev.loklifay.kitsu.service.session

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test

/**
 * With shuffle on, the player gives an inserted item a random place; "play next" puts it, or a run of
 * them, after the current one.
 */
class PlayNextOrderTest {

    @Test
    fun `the inserted item follows the current one`() {
        val order = SessionCommandCoordinator.orderWithNext(listOf(2, 0, 4, 1, 3), current = 0, inserted = 3..3)

        assertArrayEquals(intArrayOf(2, 0, 3, 4, 1), order)
    }

    @Test
    fun `an item already right after the current one stays there`() {
        val order = SessionCommandCoordinator.orderWithNext(listOf(1, 3, 0, 2), current = 1, inserted = 3..3)

        assertArrayEquals(intArrayOf(1, 3, 0, 2), order)
    }

    @Test
    fun `several inserted items follow the current one in their own order`() {
        val order = SessionCommandCoordinator.orderWithNext(listOf(3, 1, 0, 4, 2), current = 1, inserted = 3..4)

        assertArrayEquals(intArrayOf(1, 3, 4, 0, 2), order)
    }

    @Test
    fun `the current track at the end of the order is followed by the insert`() {
        val order = SessionCommandCoordinator.orderWithNext(listOf(0, 2, 1), current = 1, inserted = 2..2)

        assertArrayEquals(intArrayOf(0, 1, 2), order)
    }
}
