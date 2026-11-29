package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.loklifay.kitsu.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The swipe-to-skip carousel only earns its keep if the neighbouring tracks are already laid out
 * when the finger starts moving, and if the slot that slid in keeps its artwork once the skip lands.
 */
@RunWith(RobolectricTestRunner::class)
class TrackCarouselTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun track(title: String) = Track(
        id = title.hashCode().toLong(),
        title = title,
        artist = "Artist",
        duration = 0L,
        filePath = "/music/$title.mp3",
        fileName = "$title.mp3",
        fileSize = 0L,
    )

    private fun slots(previous: String?, current: String?, next: String?) = CarouselSlots(
        previous = previous?.let(::track),
        current = current?.let(::track),
        next = next?.let(::track),
    )

    /** Mirrors the player: the stride between slots is the width of the screen the carousel fills. */
    private fun show(showNeighbours: Boolean, offsetFraction: Float) {
        rule.setContent {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val pageWidthPx = constraints.maxWidth.toFloat()
                TrackCarousel(
                    slots = slots("prev", "current", "next"),
                    basePage = 0,
                    offsetPx = { offsetFraction * pageWidthPx },
                    pageWidthPx = pageWidthPx,
                    showNeighbours = showNeighbours,
                ) { slotTrack, _ ->
                    Text(text = slotTrack?.title.orEmpty(), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    @Test
    fun `idle carousel composes only the playing track`() {
        show(showNeighbours = false, offsetFraction = 0f)

        rule.onNodeWithText("current").assertIsDisplayed()
        rule.onNodeWithText("prev").assertDoesNotExist()
        rule.onNodeWithText("next").assertDoesNotExist()
    }

    @Test
    fun `neighbours rest one page away, off screen`() {
        show(showNeighbours = true, offsetFraction = 0f)

        rule.onNodeWithText("current").assertIsDisplayed()
        rule.onNodeWithText("prev").assertIsNotDisplayed()
        rule.onNodeWithText("next").assertIsNotDisplayed()
    }

    @Test
    fun `a swipe in progress already shows the track it is heading to`() {
        show(showNeighbours = true, offsetFraction = -0.5f)

        rule.onNodeWithText("next").assertIsDisplayed()
    }

    /**
     * The whole point of the absolute page keys: a finished skip must hand the arriving track's slot
     * to the centre rather than build a new one, or its artwork reloads and the cover flickers.
     */
    @Test
    fun `a finished skip keeps the arriving track in the slot it slid in on`() {
        var advanced by mutableStateOf(false)
        val instances = mutableMapOf<String, Int>()

        rule.setContent {
            val nextInstance = remember { mutableIntStateOf(0) }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val pageWidthPx = constraints.maxWidth.toFloat()
                TrackCarousel(
                    slots = if (advanced) {
                        slots("current", "next", "after")
                    } else {
                        slots("prev", "current", "next")
                    },
                    basePage = if (advanced) 1 else 0,
                    offsetPx = { 0f },
                    pageWidthPx = pageWidthPx,
                ) { slotTrack, _ ->
                    val instance = remember { nextInstance.intValue++ }
                    slotTrack?.let { instances[it.title] = instance }
                    Text(text = slotTrack?.title.orEmpty(), modifier = Modifier.fillMaxWidth())
                }
            }
        }

        rule.runOnIdle { }
        val beforeSkip = instances.getValue("next")

        advanced = true
        rule.runOnIdle { }

        assertEquals(beforeSkip, instances.getValue("next"))
    }

    /** The player makes only the centre slot's artist and folder clickable, so the answer must follow a skip. */
    @Test
    fun `the slot that slid into the centre knows it is the playing one`() {
        var advanced by mutableStateOf(false)

        rule.setContent {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val pageWidthPx = constraints.maxWidth.toFloat()
                val slots = if (advanced) slots("current", "next", "after") else slots("prev", "current", "next")
                TrackCarousel(
                    slots = slots,
                    basePage = if (advanced) 1 else 0,
                    offsetPx = { 0f },
                    pageWidthPx = pageWidthPx,
                ) { slotTrack, isCurrent ->
                    Text(text = "${slotTrack?.title}:$isCurrent", modifier = Modifier.fillMaxWidth())
                }
            }
        }

        rule.runOnIdle { }
        advanced = true
        rule.runOnIdle { }

        rule.onNodeWithText("next:true").assertExists()
        rule.onNodeWithText("current:false").assertExists()
    }
}
