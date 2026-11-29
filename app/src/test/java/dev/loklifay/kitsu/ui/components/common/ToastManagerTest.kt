package dev.loklifay.kitsu.ui.components.common

import androidx.compose.ui.platform.AccessibilityManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * An undoable change whose toast is silenced commits at once, and a toast that leaves by any road
 * other than its button (time, swipe, a newer twin, stack overflow) commits too.
 */
class ToastManagerTest {

    @AfterEach
    fun clear() {
        ToastManager.silenced = emptySet()
        ToastManager.toasts.map { it.id }.forEach(ToastManager::dismiss)
    }

    @Test
    fun `a silenced undo commits at once and shows nothing`() {
        ToastManager.silenced = setOf(ToastCategory.UNDO)
        var committed = 0
        var undone = 0

        ToastManager.undoable("Track hidden", "Undo", onExpired = { committed++ }) { undone++ }

        assertTrue(ToastManager.toasts.isEmpty())
        assertEquals(1, committed)
        assertEquals(0, undone)
    }

    @Test
    fun `errors show with every category silenced`() {
        ToastManager.silenced = ToastCategory.silenceable.toSet()

        ToastManager.show("Could not play", ToastType.ERROR)
        ToastManager.show("Only five buttons fit", ToastType.WARNING)
        ToastManager.show("Saved", ToastType.SUCCESS)
        ToastManager.show("Scanning", ToastType.INFO)

        assertEquals(listOf("Could not play", "Only five buttons fit"), ToastManager.toasts.map { it.message })
    }

    @Test
    fun `undo runs its action and never commits`() {
        var committed = 0
        var undone = 0
        ToastManager.undoable("Removed from queue", "Undo", onExpired = { committed++ }) { undone++ }

        ToastManager.performAction(ToastManager.toasts.single().id)

        assertEquals(1, undone)
        assertEquals(0, committed)
        assertTrue(ToastManager.toasts.isEmpty())
    }

    @Test
    fun `a toast that runs out commits once`() {
        var committed = 0
        ToastManager.undoable("Removed from queue", "Undo", onExpired = { committed++ }) {}
        val id = ToastManager.toasts.single().id

        ToastManager.dismiss(id)
        ToastManager.dismiss(id)

        assertEquals(1, committed)
    }

    @Test
    fun `a newer identical toast commits the one it replaces`() {
        val committed = mutableListOf<String>()
        ToastManager.undoable("Track hidden", "Undo", onExpired = { committed += "first" }) {}
        ToastManager.undoable("Track hidden", "Undo", onExpired = { committed += "second" }) {}

        assertEquals(listOf("first"), committed)
        assertEquals(1, ToastManager.toasts.size)
    }

    @Test
    fun `the oldest toast pushed off the stack commits`() {
        val committed = mutableListOf<String>()
        listOf("a", "b", "c", "d").forEach { message ->
            ToastManager.undoable(message, "Undo", onExpired = { committed += message }) {}
        }

        assertEquals(listOf("a"), committed)
        assertEquals(listOf("b", "c", "d"), ToastManager.toasts.map { it.message })
    }

    @Test
    fun `silenced categories survive a round trip and unknown keys are skipped`() {
        val muted = setOf(ToastCategory.INFO, ToastCategory.CONFIRMATION)

        assertEquals(muted, ToastCategory.decode(ToastCategory.encode(muted)))
        assertEquals(setOf(ToastCategory.UNDO), ToastCategory.decode("undo,celebration"))
        assertEquals(emptySet<ToastCategory>(), ToastCategory.decode(""))
        assertEquals(emptySet<ToastCategory>(), ToastCategory.decode(null))
    }

    @Test
    fun `a toast with a button asks the system for time to reach it`() {
        val asked = mutableListOf<Boolean>()
        val accessibility = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long {
                asked += containsControls
                return originalTimeoutMillis * 2
            }
        }
        val plain = ToastData(message = "Saved", durationMs = 1_000L)
        val withAction = plain.copy(action = ToastAction(icon = 0, contentDescription = "Undo") {})

        assertEquals(2_000L, plain.visibleMillis(accessibility))
        assertEquals(2_000L, withAction.visibleMillis(accessibility))
        assertEquals(listOf(false, true), asked)
        assertEquals(1_000L, plain.visibleMillis(null))
    }
}
