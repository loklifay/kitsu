package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel

/** Audio analysis costs audio-thread time, so it runs only while the window is started. */
@Composable
fun VisualizerHost(
    style: VisualizerStyle,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 72.dp,
    sensitivity: Int = 70,
    smoothness: Int = 70,
    compact: Boolean = false,
    viewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    if (style == VisualizerStyle.OFF) return

    LifecycleStartEffect(viewModel) {
        viewModel.acquireVisualizer()
        onStopOrDispose { viewModel.releaseVisualizer() }
    }

    if (compact) {
        MiniVisualizer(
            fftData = viewModel.visualizerFft,
            accentColor = accentColor,
            modifier = modifier,
            sensitivity = sensitivity,
        )
    } else {
        // Only the wave draws it; the other styles need not follow it at all.
        val waveform: () -> FloatArray = if (style == VisualizerStyle.WAVE) {
            val capture = viewModel.visualizerWaveform.collectAsStateWithLifecycle()
            val read: () -> FloatArray = { capture.value }
            read
        } else {
            NO_WAVEFORM
        }
        AudioVisualizer(
            fftData = viewModel.visualizerFft,
            waveformData = waveform,
            style = style,
            accentColor = accentColor,
            modifier = modifier,
            height = height,
            sensitivity = sensitivity,
            smoothness = smoothness,
        )
    }
}

private val EMPTY_WAVEFORM = FloatArray(0)
private val NO_WAVEFORM: () -> FloatArray = { EMPTY_WAVEFORM }

@Composable
fun rememberBassLevel(enabled: Boolean, viewModel: PlayerViewModel = sharedPlayerViewModel()): (() -> Float)? {
    if (!enabled) return null

    LifecycleStartEffect(viewModel) {
        viewModel.acquireVisualizer()
        onStopOrDispose { viewModel.releaseVisualizer() }
    }
    return remember(viewModel) { { viewModel.visualizerBass.value } }
}
