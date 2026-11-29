package dev.loklifay.kitsu.service.playback

/** What a run of volume steps means. Mixed covers both orders: ＋− and −＋. */
enum class VolumeGesture { UP_UP, DOWN_DOWN, MIXED, HOLD_UP, HOLD_DOWN }

/**
 * Counts the steps of one run of volume presses. Exactly two steps are a click gesture; a steady train
 * of same-direction steps is a hold, but only for a direction that has an action.
 */
class VolumeStepRun {

    private val directions = mutableListOf<Int>()
    private val times = mutableListOf<Long>()

    /** The volume before the run began, which a recognised gesture puts back. */
    var volumeBefore: Int = 0
        private set

    /** A run is accumulating steps: the volume must not be clamped out from under it. */
    val inProgress: Boolean get() = directions.isNotEmpty()

    /** [direction] is positive for a step up; [previous] is the volume the step started from. */
    fun onStep(direction: Int, previous: Int, atMs: Long = 0L) {
        if (directions.isEmpty()) volumeBefore = previous
        directions += direction.coerceIn(-1, 1)
        times += atMs
    }

    /** Ends the run: the gesture it made, or null when it was an ordinary volume change. */
    fun finish(holdUp: Boolean = false, holdDown: Boolean = false): VolumeGesture? {
        val steps = directions.toList()
        val stamps = times.toList()
        directions.clear()
        times.clear()
        if (steps.size == CLICK_STEPS) {
            return when {
                steps.all { it > 0 } -> VolumeGesture.UP_UP
                steps.all { it < 0 } -> VolumeGesture.DOWN_DOWN
                else -> VolumeGesture.MIXED
            }
        }
        if (!isHold(steps, stamps)) return null
        return when {
            steps.first() > 0 && holdUp -> VolumeGesture.HOLD_UP
            steps.first() < 0 && holdDown -> VolumeGesture.HOLD_DOWN
            else -> null
        }
    }

    private fun isHold(steps: List<Int>, stamps: List<Long>): Boolean {
        if (steps.size < HOLD_MIN_STEPS || steps.distinct().size != 1) return false
        if (stamps.last() - stamps.first() < HOLD_MIN_SPAN_MS) return false
        val gaps = stamps.zipWithNext { a, b -> b - a }
        // The first gap is the key's repeat delay; the rest is its repeat rate, which is steady.
        if (gaps.first() > HOLD_MAX_FIRST_GAP_MS) return false
        val repeats = gaps.drop(1)
        return repeats.all { it <= HOLD_MAX_GAP_MS } && repeats.max() <= repeats.min() * HOLD_MAX_JITTER
    }

    companion object {
        const val CLICK_STEPS = 2

        // Conservative, uncalibrated values; the input monitor logs every gap for tuning.
        const val HOLD_MIN_STEPS = 4
        const val HOLD_MIN_SPAN_MS = 700L
        const val HOLD_MAX_FIRST_GAP_MS = 800L
        const val HOLD_MAX_GAP_MS = 350L
        const val HOLD_MAX_JITTER = 2

        /** A run waits this long for its next step when holds are on, or a hold would split in two. */
        const val HOLD_SETTLE_MS = HOLD_MAX_FIRST_GAP_MS + 100L
    }
}
