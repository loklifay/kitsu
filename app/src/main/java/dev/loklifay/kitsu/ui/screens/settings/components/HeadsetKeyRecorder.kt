package dev.loklifay.kitsu.ui.screens.settings.components

import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.HeadsetButtonsViewModel

/** The key compatibility mode counts presses of, shown as keycaps; recording takes the next key a headset sends. */
@Composable
fun HeadsetKeyRecorder(
    title: String,
    recordedKeys: Set<Int>,
    recording: Boolean,
    onRecord: () -> Unit,
    onCancel: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsSearchTarget(title)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_keyboard),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (recording) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            } else {
                if (recordedKeys.isNotEmpty()) {
                    TextButton(onClick = onForget) { Text(stringResource(R.string.action_reset)) }
                }
                TextButton(onClick = onRecord) { Text(stringResource(R.string.bt_record_key_start)) }
            }
        }
        AnimatedContent(
            targetState = recording,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "key_recorder",
            modifier = Modifier.padding(start = 40.dp, end = 8.dp, top = 4.dp),
        ) { listening ->
            if (listening) ListeningForKey() else RecordedKeys(recordedKeys)
        }
    }
}

@Composable
private fun RecordedKeys(keys: Set<Int>) {
    if (keys.isEmpty()) {
        Text(
            text = stringResource(R.string.bt_record_key_default),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.sorted().forEach { Keycap(KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_")) }
    }
}

@Composable
private fun Keycap(name: String) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.S),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun keyPulse(): Float {
    val pulse by rememberInfiniteTransition(label = "key_pulse").animateFloat(
        initialValue = 0.7f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "key_pulse_scale",
    )
    return pulse
}

/** A pulse and the time left: a recording gives up after [HeadsetButtonsViewModel.RECORDING_TIMEOUT_MS]. */
@Composable
private fun ListeningForKey() {
    // The pulse is decoration: below full motion the dot stands still, with no transition left running.
    val pulse = if (currentMotion().decorates) keyPulse() else 1f
    val remaining = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        remaining.animateTo(
            targetValue = 0f,
            animationSpec = tween(HeadsetButtonsViewModel.RECORDING_TIMEOUT_MS.toInt(), easing = LinearEasing),
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .scale(pulse)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.bt_record_key_waiting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        LinearProgressIndicator(
            progress = { remaining.value },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(3.dp)
                .clip(CircleShape),
        )
    }
}
