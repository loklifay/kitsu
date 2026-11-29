package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** An icon is stored as a key, so the keys are the contract with every database already out there. */
class CollectionIconTest {

    @Test
    fun `every icon comes back from its own key`() {
        CollectionIcon.entries.forEach { icon -> assertEquals(icon, CollectionIcon.of(icon.key)) }
    }

    @Test
    fun `no two icons share a key`() {
        assertEquals(CollectionIcon.entries.size, CollectionIcon.entries.map { it.key }.toSet().size)
    }

    @Test
    fun `no icon, or one this build does not know, gets the default`() {
        assertEquals(CollectionIcon.DEFAULT, CollectionIcon.of(""))
        assertEquals(CollectionIcon.DEFAULT, CollectionIcon.of("saxophone"))
    }

    @Test
    fun `the keys queues shipped with still resolve`() {
        SHIPPED_KEYS.forEach { key -> assertNotEquals(CollectionIcon.DEFAULT, CollectionIcon.of(key), key) }
    }

    @Test
    fun `the picker fills whole rows`() {
        assertEquals(0, CollectionIcon.entries.size % 8)
    }

    @Test
    fun `a playlist without an icon keeps the glyph of its kind`() {
        assertEquals(CollectionIcon.DEFAULT, CollectionIcon.forPlaylist("", isSmart = false))
        assertEquals(CollectionIcon.SPARKLES, CollectionIcon.forPlaylist("", isSmart = true))
        assertEquals(CollectionIcon.GUITAR, CollectionIcon.forPlaylist("guitar", isSmart = true))
    }

    private companion object {
        val SHIPPED_KEYS = listOf(
            "music", "music-2", "disc-3", "headphones", "radio", "mic-vocal", "guitar", "piano", "drum",
            "heart", "star", "sparkles", "flame", "zap", "moon", "sun", "sunrise", "cloud-rain", "snowflake",
            "coffee", "dumbbell", "bike", "car", "plane", "train-front", "house", "briefcase", "book-open",
            "graduation-cap", "gamepad-2", "party-popper", "gift", "tree-pine", "mountain", "waves", "leaf",
            "bed", "baby", "dog",
        )
    }
}
