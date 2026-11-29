package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A playlist's chosen order is stored as a short key; a key from an older or newer build must not break it. */
class PlaylistTrackOrderTest {

    @Test
    fun `a stored order reads back as it was written`() {
        val orders = listOf(
            PlaylistTrackOrder(),
            PlaylistTrackOrder(PlaylistTrackSort.TITLE, SortDirection.DESCENDING),
            PlaylistTrackOrder(PlaylistTrackSort.ADDED),
        )

        orders.forEach { order -> assertEquals(order, PlaylistTrackOrder.decode(order.encode())) }
        assertEquals("", PlaylistTrackOrder().encode())
    }

    @Test
    fun `an unknown or damaged key falls back to the playlist's own order`() {
        assertEquals(PlaylistTrackOrder(), PlaylistTrackOrder.decode("rating:asc"))
        assertEquals(
            PlaylistTrackOrder(PlaylistTrackSort.ADDED, SortDirection.DESCENDING),
            PlaylistTrackOrder.decode("added:sideways"),
        )
    }
}
