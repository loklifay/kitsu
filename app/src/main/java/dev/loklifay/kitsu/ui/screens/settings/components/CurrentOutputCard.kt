package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.outputModeLabel
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.CurrentOutput
import dev.loklifay.kitsu.ui.viewmodels.OutputKind

/** The current output and its profile; a Bluetooth device with a hidden address needs the nearby-devices permission. */
@Composable
fun CurrentOutputCard(
    output: CurrentOutput,
    profile: DeviceProfileEntity?,
    ownButtons: Boolean,
    volumeGestures: Boolean,
    onOpenEqualizer: () -> Unit,
    onGrantAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(KitsuRadius.XXXL))
            .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerHigh)))
            .padding(20.dp),
    ) {
        AnimatedContent(
            targetState = output,
            transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
            },
            label = "current_output",
        ) { shown ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = shown.kind,
                        transitionSpec = { scaleIn() + fadeIn() togetherWith fadeOut() },
                        label = "current_output_icon",
                    ) { kind ->
                        Icon(
                            imageVector = lucide(iconOf(kind)),
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.bt_now_playing_through),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = nameOf(shown),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FactPill(stringResource(kindLabelOf(output.kind)))
            if (output.profileAddress != null) FactPill(equalizerFact(profile))
            if (ownButtons) FactPill(stringResource(R.string.bt_fact_own_buttons))
            if (volumeGestures) FactPill(stringResource(R.string.bt_volume_gestures_section))
        }

        val bluetooth = output.kind == OutputKind.BLUETOOTH || output.kind == OutputKind.LE_AUDIO
        if (bluetooth && output.profileAddress == null) {
            Text(
                text = stringResource(R.string.bt_grant_access_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
            CardButton(
                label = stringResource(R.string.bt_grant_access),
                icon = Lucide.drawable.lucide_ic_shield_check,
                onClick = onGrantAccess,
            )
        } else {
            CardButton(
                label = stringResource(R.string.eq_title),
                icon = Lucide.drawable.lucide_ic_sliders_horizontal,
                onClick = onOpenEqualizer,
            )
        }
    }
}

@Composable
private fun CardButton(label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.padding(top = 14.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(imageVector = lucide(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun nameOf(output: CurrentOutput): String = when (output.kind) {
    OutputKind.BLUETOOTH, OutputKind.LE_AUDIO -> output.name ?: stringResource(R.string.bt_output_bluetooth_unnamed)

    OutputKind.WIRED -> stringResource(R.string.bt_wired_headphones)

    OutputKind.USB -> output.name ?: stringResource(
        if (output.profileAddress == AudioEffectsService.USB_ADDRESS) {
            R.string.bt_usb_dac
        } else {
            R.string.bt_usb_headphones
        },
    )

    OutputKind.SPEAKER -> stringResource(R.string.bt_speaker)
}

@Composable
private fun equalizerFact(profile: DeviceProfileEntity?): String = when {
    profile == null || !profile.isActive -> stringResource(R.string.bt_profile_eq_off)

    !OutputMode.fromKey(profile.outputMode).processes -> outputModeLabel(OutputMode.fromKey(profile.outputMode))

    profile.eqPreset == AudioEffectsService.CUSTOM_PRESET ->
        stringResource(R.string.bt_fact_eq, stringResource(R.string.eq_preset_custom))

    else -> stringResource(R.string.bt_fact_eq, profile.eqPreset)
}

@DrawableRes
private fun iconOf(kind: OutputKind): Int = when (kind) {
    OutputKind.BLUETOOTH, OutputKind.LE_AUDIO -> Lucide.drawable.lucide_ic_bluetooth_connected
    OutputKind.WIRED -> Lucide.drawable.lucide_ic_headphones
    OutputKind.USB -> Lucide.drawable.lucide_ic_usb
    OutputKind.SPEAKER -> Lucide.drawable.lucide_ic_speaker
}

@StringRes
private fun kindLabelOf(kind: OutputKind): Int = when (kind) {
    OutputKind.BLUETOOTH -> R.string.bt_kind_bluetooth
    OutputKind.LE_AUDIO -> R.string.bt_kind_le_audio
    OutputKind.WIRED -> R.string.bt_kind_wired
    OutputKind.USB -> R.string.bt_kind_usb
    OutputKind.SPEAKER -> R.string.bt_kind_speaker
}
