package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.loklifay.kitsu.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The speed dialog's values and its "remember for this track" belong to the track it was opened on. */
@RunWith(RobolectricTestRunner::class)
class PlaybackSpeedHostTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val trackA = SpeedDialogOwner(trackId = 1L, filePath = "/music/a.mp3")
    private val trackB = SpeedDialogOwner(trackId = 2L, filePath = "/music/b.mp3")

    private var open by mutableStateOf(true)
    private var playing by mutableStateOf(trackA)
    private val applied = mutableListOf<Pair<Long?, Long?>>()

    private fun showHost() {
        rule.setContent {
            if (open) {
                PlaybackSpeedHost(
                    owner = trackA,
                    playing = playing,
                    speed = 1.25f,
                    pitch = 1f,
                    keptTrackIds = setOf(1L),
                    onApply = { _, _, keepFor, current -> applied += keepFor to current },
                    onClose = { open = false },
                )
            }
        }
    }

    @Test
    fun theDialogClosesWhenTheNextTrackStarts() {
        showHost()

        playing = trackB
        rule.waitForIdle()

        assertFalse(open)
        rule.onNodeWithText(rule.activity.getString(R.string.player_speed_and_pitch)).assertDoesNotExist()
        assertTrue(applied.isEmpty())
    }

    @Test
    fun applyKeepsThePairForTheTrackItWasOpenedOn() {
        showHost()

        rule.onNodeWithText(rule.activity.getString(R.string.common_apply)).performClick()
        rule.waitForIdle()

        assertEquals(listOf<Pair<Long?, Long?>>(1L to 1L), applied)
        assertFalse(open)
    }
}
