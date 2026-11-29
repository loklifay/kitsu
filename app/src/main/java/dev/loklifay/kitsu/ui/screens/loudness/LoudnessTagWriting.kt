package dev.loklifay.kitsu.ui.screens.loudness

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.components.common.rememberNotificationPermission
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.settings.components.InfoNote
import dev.loklifay.kitsu.ui.viewmodels.LoudnessTagEvent
import dev.loklifay.kitsu.ui.viewmodels.LoudnessTagRequest
import dev.loklifay.kitsu.ui.viewmodels.LoudnessTagViewModel

/** Writes Kitsu's loudness measurement into tracks' tags, from the selection, the file info or settings. */
@Stable
class LoudnessTagWriting internal constructor(private val open: (List<Long>?) -> Unit) {
    fun write(trackIds: List<Long>) {
        if (trackIds.isNotEmpty()) open(trackIds)
    }

    fun writeAll() = open(null)
}

/**
 * Null outside [LoudnessTagWritingHost]. Provided once around the app: the system consent request goes
 * through an activity result launcher that no single screen owns.
 */
val LocalLoudnessTagWriting = staticCompositionLocalOf<LoudnessTagWriting?> { null }

@Composable
fun LoudnessTagWritingHost(viewModel: LoudnessTagViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val writing = remember(viewModel) { LoudnessTagWriting(viewModel::prepare) }
    val request by viewModel.request.collectAsStateWithLifecycle()
    val askNotifications = rememberNotificationPermission()
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onConsent(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LoudnessTagEvent.NeedsPermission ->
                    consent.launch(IntentSenderRequest.Builder(event.intentSender).build())
                LoudnessTagEvent.Started -> context.showToast(R.string.loudness_tags_started, ToastType.SUCCESS)
                LoudnessTagEvent.NotStarted ->
                    context.showToast(R.string.background_task_not_started, ToastType.ERROR)
            }
        }
    }

    CompositionLocalProvider(LocalLoudnessTagWriting provides writing, content = content)

    when (val shown = request) {
        null, LoudnessTagRequest.Preparing -> Unit
        LoudnessTagRequest.Nothing -> LaunchedEffect(shown) {
            context.showToast(R.string.loudness_tags_nothing)
            viewModel.dismiss()
        }
        is LoudnessTagRequest.Ready -> ConfirmDialog(
            request = shown,
            onConfirm = { askNotifications(viewModel::confirm) },
            onDismiss = viewModel::dismiss,
        )
    }
}

@Composable
private fun ConfirmDialog(request: LoudnessTagRequest.Ready, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    KitsuDialog(
        onDismiss = onDismiss,
        title = pluralStringResource(R.plurals.loudness_tags_confirm_title, request.tracks, request.tracks),
        confirm = DialogAction(stringResource(R.string.loudness_tags_action), icon = Lucide.drawable.lucide_ic_tag) {
            onConfirm()
        },
        icon = lucide(Lucide.drawable.lucide_ic_gauge),
    ) {
        DialogMessage(stringResource(R.string.loudness_tags_message))
        if (request.replacing > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            InfoNote(
                text = pluralStringResource(R.plurals.loudness_tags_replacing, request.replacing, request.replacing),
                inset = 0.dp,
            )
        }
        request.rewriteBytes?.let { bytes ->
            val size = rememberFileFacts().fileSize(bytes)
            Spacer(modifier = Modifier.height(8.dp))
            InfoNote(text = stringResource(R.string.batch_edit_rewrite_note, size), inset = 0.dp)
        }
    }
}
