package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The gains the crossfade plays and the settings graph draws. */
class FadeCurveTest {

    @Test
    fun `every curve starts on the outgoing track and ends on the incoming one`() {
        FadeCurve.entries.forEach { curve ->
            assertEquals(FadeGains(outgoing = 1f, incoming = 0f), curve.gains(0f), "$curve at 0")
            val end = curve.gains(1f)
            assertEquals(0f, end.outgoing, TOLERANCE, "$curve at 1")
            assertEquals(1f, end.incoming, TOLERANCE, "$curve at 1")
        }
    }

    @Test
    fun `equal power keeps the summed power constant`() {
        listOf(0.1f, 0.25f, 0.5f, 0.9f).forEach { progress ->
            val gains = FadeCurve.EQUAL_POWER.gains(progress)
            assertEquals(1f, gains.outgoing * gains.outgoing + gains.incoming * gains.incoming, TOLERANCE)
        }
    }

    @Test
    fun `progress outside the fade is held at its ends`() {
        assertEquals(FadeCurve.LINEAR.gains(0f), FadeCurve.LINEAR.gains(-0.5f))
        assertEquals(FadeCurve.LINEAR.gains(1f), FadeCurve.LINEAR.gains(2f))
    }

    @Test
    fun `a stored key reads back as its curve and anything else as equal power`() {
        FadeCurve.entries.forEach { assertEquals(it, FadeCurve.fromKey(it.key)) }
        assertEquals(FadeCurve.EQUAL_POWER, FadeCurve.fromKey("cubic"))
    }

    private companion object {
        const val TOLERANCE = 1e-5f
    }
}
