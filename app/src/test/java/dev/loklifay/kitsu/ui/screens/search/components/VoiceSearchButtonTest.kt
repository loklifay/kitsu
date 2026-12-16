package dev.loklifay.kitsu.ui.screens.search.components

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.speech.RecognitionService
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class VoiceSearchButtonTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var listening by mutableStateOf(false)
    private var shown by mutableStateOf(true)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val service = ComponentName(context, "Recogniser")
        shadowOf(context.packageManager).apply {
            addServiceIfNotPresent(service)
            addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        }
        shadowOf(rule.activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @Test
    fun leavingWhileListeningEndsTheSession() {
        rule.setContent {
            if (shown) {
                VoiceSearchButton(
                    isListening = listening,
                    onStartListening = { listening = true },
                    onStopListening = { listening = false },
                    onPartialResult = {},
                    onResult = {},
                    onError = {},
                )
            }
        }
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.voice_search)).performClick()
        rule.waitForIdle()
        assertTrue(listening)

        shown = false
        rule.waitForIdle()

        assertFalse(listening)
    }
}
