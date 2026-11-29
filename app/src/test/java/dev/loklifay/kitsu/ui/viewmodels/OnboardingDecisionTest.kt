package dev.loklifay.kitsu.ui.viewmodels

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The setup must never open for someone who already has Kitsu set up, only on a new, empty install. */
class OnboardingDecisionTest {

    @Test
    fun `a new install with no library gets the setup`() {
        assertEquals(OnboardingState.PENDING, decideOnboarding(stored = null, freshInstall = true, libraryEmpty = true))
    }

    @Test
    fun `an update of an older build never sees it`() {
        assertEquals(OnboardingState.DONE, decideOnboarding(stored = null, freshInstall = false, libraryEmpty = true))
    }

    @Test
    fun `a library already there skips it`() {
        assertEquals(OnboardingState.DONE, decideOnboarding(stored = null, freshInstall = true, libraryEmpty = false))
    }

    @Test
    fun `a stored answer is kept whatever the install looks like now`() {
        assertEquals(
            OnboardingState.SKIPPED,
            decideOnboarding(stored = OnboardingState.SKIPPED, freshInstall = true, libraryEmpty = true),
        )
    }

    @Test
    fun `stored keys read back as their state`() {
        OnboardingState.entries.forEach { assertEquals(it, OnboardingState.fromKey(it.key)) }
        assertEquals(null, OnboardingState.fromKey(""))
    }
}
