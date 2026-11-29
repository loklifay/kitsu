package dev.loklifay.kitsu.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import org.junit.Rule
import org.junit.Test

/**
 * Records what a cold start touches; run `./gradlew :app:generateBaselineProfile` on an unlocked API 33+ device.
 * The journey names nothing: Compose emits no resource ids, and a label-pinned scenario silently stops covering.
 */
class StartupBaselineProfile {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()

        // Looked up per fling: Compose rebuilds the accessibility tree and an old handle goes stale.
        repeat(FLING_COUNT) { step ->
            val list = device.findObject(By.scrollable(true)) ?: return@collect
            // Without a margin the fling starts on the edge and the system takes it as a back gesture.
            list.setGestureMargin(device.displayWidth / GESTURE_MARGIN_DIVISOR)
            list.fling(if (step < FLING_COUNT - 1) Direction.DOWN else Direction.UP)
            device.waitForIdle()
        }
    }

    private companion object {
        /** BENCHMARK_ID_SUFFIX in app/build.gradle.kts: a run uninstalls what it measures. */
        const val PACKAGE_NAME = "dev.loklifay.kitsu.benchmark"
        const val GESTURE_MARGIN_DIVISOR = 5
        const val FLING_COUNT = 3
    }
}
