package dev.loklifay.kitsu.ui.screens.search.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.PermissionDeniedDialog
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion

/** The search field's microphone; absent without a speech recogniser, where it could only fail. */
@Composable
fun VoiceSearchButton(
    isListening: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onPartialResult: (String) -> Unit,
    onResult: (String) -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    } ?: return

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }

    val startListening: () -> Unit = {
        level = 0f
        onStartListening()
        speechRecognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            },
        )
    }

    // A second refusal is permanent, and the launcher then returns without a system prompt: without
    // this the microphone would simply stop responding.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) startListening() else showPermissionDialog = true
    }

    val currentOnResult by rememberUpdatedState(onResult)
    val currentOnPartialResult by rememberUpdatedState(onPartialResult)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnStopListening by rememberUpdatedState(onStopListening)

    DisposableEffect(speechRecognizer) {
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                level = ((rmsdB - RMS_FLOOR_DB) / (RMS_CEILING_DB - RMS_FLOOR_DB)).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                level = 0f
            }
            override fun onError(error: Int) {
                level = 0f
                currentOnStopListening()
                currentOnError()
                // A user-requested cancel is not reported as a failure.
                if (error != SpeechRecognizer.ERROR_CLIENT) {
                    ToastManager.warning(resources.getString(voiceErrorMessage(error)))
                }
            }
            override fun onResults(results: Bundle?) {
                level = 0f
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                matches?.firstOrNull()?.let(currentOnResult)
                currentOnStopListening()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull()
                if (!partial.isNullOrBlank()) currentOnPartialResult(partial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        onDispose {
            speechRecognizer.destroy()
            // A destroyed recogniser reports nothing more, and the state outlives this button.
            currentOnStopListening()
        }
    }

    val motion = currentMotion()
    val halo by animateFloatAsState(
        targetValue = if (isListening && motion.decorates) 1f + level * HALO_GROWTH else 1f,
        animationSpec = spring(),
        label = "voice_halo",
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (isListening) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = halo
                        scaleY = halo
                    }
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = HALO_ALPHA), CircleShape),
            )
        }

        IconButton(
            onClick = {
                when {
                    isListening -> {
                        speechRecognizer.stopListening()
                        onStopListening()
                    }

                    hasPermission -> startListening()

                    else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
        ) {
            Icon(
                imageVector = lucide(
                    if (isListening) Lucide.drawable.lucide_ic_mic_off else Lucide.drawable.lucide_ic_mic,
                ),
                contentDescription = stringResource(
                    if (isListening) R.string.voice_search_stop else R.string.voice_search,
                ),
                tint = if (isListening) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }

    if (showPermissionDialog) {
        PermissionDeniedDialog(R.string.permission_mic_message) { showPermissionDialog = false }
    }
}

@StringRes
private fun voiceErrorMessage(error: Int): Int = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_error_no_match

    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
        R.string.voice_error_network

    SpeechRecognizer.ERROR_AUDIO -> R.string.voice_error_audio

    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.permission_mic_message

    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.voice_error_busy

    else -> R.string.voice_error_generic
}

/** What `onRmsChanged` reports runs from about −2 dB in silence to about 10 dB for speech. */
private const val RMS_FLOOR_DB = -2f
private const val RMS_CEILING_DB = 10f
private const val HALO_GROWTH = 0.45f
private const val HALO_ALPHA = 0.18f
