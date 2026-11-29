package dev.loklifay.kitsu.ui.screens.lyrics

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The "back to the current line" pill is `!following`: a tap on a line restores following at once,
 * and the list's own jump to the tapped line must not read as the user's scroll.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsFollowTest {

    private val activity = MutableStateFlow(ListActivity(dragged = false, scrolling = false))
    private val follow = LyricsFollow(RESUME_MS)

    @Test
    fun `a scroll the list makes itself keeps following`() = runTest {
        watch()

        emit(dragged = false, scrolling = true)
        emit(dragged = false, scrolling = false)

        assertTrue(follow.following)
    }

    @Test
    fun `a drag stops following until resumed, which is immediate`() = runTest {
        watch()

        emit(dragged = true, scrolling = true)
        assertFalse(follow.following)

        follow.resume()
        assertTrue(follow.following)
    }

    @Test
    fun `following returns only after the fling has stopped too`() = runTest {
        watch()
        emit(dragged = true, scrolling = true)

        emit(dragged = false, scrolling = true)
        advanceTimeBy(RESUME_MS * 2)
        assertFalse(follow.following)

        emit(dragged = false, scrolling = false)
        advanceTimeBy(RESUME_MS - 1)
        assertFalse(follow.following)
        advanceTimeBy(2)
        assertTrue(follow.following)
    }

    @Test
    fun `a new drag before the timer runs out keeps the list with the user`() = runTest {
        watch()
        emit(dragged = true, scrolling = true)
        emit(dragged = false, scrolling = false)
        advanceTimeBy(RESUME_MS - 1)

        emit(dragged = true, scrolling = true)
        advanceTimeBy(RESUME_MS * 2)

        assertFalse(follow.following)
    }

    @Test
    fun `the jump after a tap on a line does not stop following again`() = runTest {
        watch()
        emit(dragged = true, scrolling = true)
        emit(dragged = false, scrolling = false)

        follow.resume()
        emit(dragged = false, scrolling = true)
        assertTrue(follow.following)
        emit(dragged = false, scrolling = false)

        assertTrue(follow.following)
    }

    private fun TestScope.watch() {
        backgroundScope.launch { follow.watch(activity) }
        runCurrent()
    }

    private fun TestScope.emit(dragged: Boolean, scrolling: Boolean) {
        activity.value = ListActivity(dragged = dragged, scrolling = scrolling)
        runCurrent()
    }

    private companion object {
        const val RESUME_MS = 3_000L
    }
}
