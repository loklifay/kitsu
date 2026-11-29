package dev.loklifay.kitsu.ui.screens.home.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.streamHost
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.RadioViewModel
import dev.loklifay.kitsu.util.KitsuLog

/** A station's face where it has no artwork: its first letter on the accent container. */
@Composable
fun StationAvatar(station: RadioStation, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val letter = station.name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null) {
            Text(
                text = letter.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_radio),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(size / 2),
            )
        }
    }
}

/**
 * Three level bars for the station on air; they bounce only while it plays.
 * The motion is read in the draw phase, so a bounce repaints only this.
 */
@Composable
fun OnAirBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    // Only while it bounces: an idle infinite transition still runs on the frame clock, every frame.
    val levels = if (playing && currentMotion().decorates) {
        val transition = rememberInfiniteTransition(label = "on_air")
        BAR_PERIODS_MS.map { period ->
            transition.animateFloat(
                initialValue = BAR_MIN,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(period), RepeatMode.Reverse),
                label = "on_air_bar",
            )
        }
    } else {
        null
    }
    Canvas(modifier = modifier.size(16.dp)) {
        val gap = size.width / BAR_GAP_DIVISOR
        val barWidth = (size.width - gap * (BAR_RESTING.size - 1)) / BAR_RESTING.size
        BAR_RESTING.forEachIndexed { index, resting ->
            val fraction = levels?.get(index)?.value ?: resting
            val height = size.height * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), size.height - height),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

private val BAR_PERIODS_MS = listOf(420, 560, 360)
private val BAR_RESTING = listOf(0.45f, 0.8f, 0.6f)
private const val BAR_MIN = 0.25f
private const val BAR_GAP_DIVISOR = 6f

/** What a station's menu can do; the screen owning it supplies the dialog behind "rename". */
@Composable
fun StationMenu(
    station: RadioStation,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    fun closing(run: () -> Unit): () -> Unit = {
        run()
        onDismiss()
    }
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(title = station.name, subtitle = station.url) { StationAvatar(station, size = 56.dp) }
        },
        quickActions = listOf(
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_play),
                stringResource(R.string.action_play),
                onClick = closing(onPlay),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_copy),
                stringResource(R.string.radio_copy_url),
                onClick = closing { copyStationUrl(context, station) },
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_share_2),
                stringResource(R.string.action_share),
                onClick = closing { shareStation(context, station) },
            ),
        ),
    ) {
        ActionGroup {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_pencil),
                label = stringResource(R.string.radio_rename),
                onClick = closing(onRename),
            )
        }
        ActionGroup {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_trash_2),
                label = stringResource(R.string.radio_delete),
                destructive = true,
                onClick = closing(onDelete),
            )
        }
    }
}

private fun copyStationUrl(context: Context, station: RadioStation) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText(station.name, station.url))
    ToastManager.show(
        context.getString(R.string.file_info_copied),
        ToastType.SUCCESS,
        category = ToastCategory.CONFIRMATION,
    )
}

private fun shareStation(context: Context, station: RadioStation) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, station.name)
        putExtra(Intent.EXTRA_TEXT, "${station.name}\n${station.url}")
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
}

/**
 * Deletes a station at once; an undo toast restores it, and it is purged when the toast expires.
 */
@Composable
fun rememberStationDeleter(viewModel: RadioViewModel): (RadioStation) -> Unit {
    val context = LocalContext.current
    val resources = LocalResources.current
    val undo = stringResource(R.string.action_undo)
    return remember(viewModel, context, undo) {
        { station ->
            viewModel.deleteStation(station.id) { pending ->
                ToastManager.undoable(
                    message = resources.getString(R.string.radio_deleted, station.name),
                    undoDescription = undo,
                    onExpired = { pending.commit() },
                ) { pending.undo() }
            }
        }
    }
}

/**
 * The address is validated before the dialog closes. A blank name is saved as the address's host.
 */
@Composable
fun StationDialog(
    title: String,
    initial: RadioStation?,
    isValidUrl: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
    /** For an edit: whether another station already plays the address. A new one simply renames that station. */
    isUrlTaken: (String) -> Boolean = { false },
) {
    val context = LocalContext.current
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var url by rememberSaveable(initial?.id) { mutableStateOf(initial?.url.orEmpty()) }
    val urlTaken = isUrlTaken(url.trim())
    val urlValid = isValidUrl(url) && !urlTaken
    val urlInvalid = url.isNotBlank() && !urlValid

    KitsuDialog(
        onDismiss = onDismiss,
        title = title,
        icon = lucide(Lucide.drawable.lucide_ic_radio),
        confirm = DialogAction(
            label = stringResource(R.string.action_save),
            enabled = urlValid,
            onClick = { onConfirm(name, url) },
        ),
    ) {
        KitsuTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.radio_name),
            placeholder = if (urlValid) stringResource(R.string.radio_name_placeholder, streamHost(url)) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        KitsuTextField(
            value = url,
            onValueChange = { url = it },
            label = stringResource(R.string.radio_url),
            isError = urlInvalid,
            supportingText = when {
                urlTaken -> stringResource(R.string.radio_url_taken)
                urlInvalid -> stringResource(R.string.radio_url_invalid)
                else -> null
            },
            trailingIcon = {
                IconButton(onClick = { clipboardText(context)?.let { url = it.trim() } }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_clipboard_paste),
                        contentDescription = stringResource(R.string.radio_paste),
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
    }
}

private fun clipboardText(context: Context): String? = try {
    context.getSystemService(ClipboardManager::class.java)
        ?.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.coerceToText(context)
        ?.toString()
        ?.takeIf { it.isNotBlank() }
} catch (e: SecurityException) {
    // Android 10+ refuses the clipboard to an app without focus; the button is then a no-op.
    KitsuLog.w(TAG, "The clipboard could not be read", e)
    null
}

private const val TAG = "RadioStationParts"
