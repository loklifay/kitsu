package dev.loklifay.kitsu.ui.screens.settings.components

import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The press and gesture pickers write keys the service runs through `perform(key)`, which knows the
 * [GestureAction] keys and the assistant and silently ignores anything else.
 */
class PressActionTest {

    @Test
    fun `every offered action is one the service can perform`() {
        val performable = GestureAction.entries.map { it.key } + SessionCommandCoordinator.ASSISTANT_ACTION

        assertTrue(PressAction.entries.all { it.key in performable })
    }

    @Test
    fun `each picker offers its own default, so a fresh install shows a real choice`() {
        val headset = BluetoothPreferences()
        val volume = HeadsetButtonProfile(name = "G435")

        assertTrue(PressAction.of(headset.doubleTapAction) in PressAction.DOUBLE_TAP_CHOICES)
        assertTrue(PressAction.of(headset.tripleTapAction) in PressAction.TRIPLE_TAP_CHOICES)
        assertTrue(PressAction.of(headset.longPressAction) in PressAction.LONG_PRESS_CHOICES)
        listOf(
            volume.volumeUpUpAction,
            volume.volumeDownDownAction,
            volume.volumeMixedAction,
            volume.volumeHoldUpAction,
        ).forEach { assertTrue(PressAction.of(it) in PressAction.VOLUME_CHOICES, it) }
    }

    @Test
    fun `an unknown stored key reads as doing nothing, which is what pressing it does`() {
        assertEquals(PressAction.NONE, PressAction.of("from_a_newer_build"))
    }
}
