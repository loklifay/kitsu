package dev.loklifay.kitsu.ui

/**
 * One app-wide cadence of about 60 steps a second for endless slow animations.
 * Stepped separately, they land on different vsyncs of a 120 Hz panel and redraw up to 90 times a second.
 * Main thread only, like the frame clock.
 */
internal object FrameSteps {
    private var lastStepNanos = 0L
    private var decidedFrameNanos = -1L
    private var decision = false

    /** Whether the frame at [frameNanos] is a step; ask on every frame that may want one. */
    fun isStep(frameNanos: Long): Boolean {
        if (frameNanos != decidedFrameNanos) {
            decidedFrameNanos = frameNanos
            decision = frameNanos - lastStepNanos >= MIN_STEP_NANOS
            if (decision) lastStepNanos = frameNanos
        }
        return decision
    }

    internal fun reset() {
        lastStepNanos = 0L
        decidedFrameNanos = -1L
        decision = false
    }

    /** Just under 1/60 s, so two frames of a 120 Hz panel always reach it and every 60 Hz frame does. */
    private const val MIN_STEP_NANOS = 16_000_000L
}
