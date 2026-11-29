package dev.loklifay.kitsu.ui.screens.library.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.BatchTagEditResult
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.viewmodels.BatchTagEditorViewModel
import dev.loklifay.kitsu.ui.viewmodels.ComposerSortViewModel
import kotlinx.coroutines.delay

/**
 * Sets [composer]'s COMPOSERSORT in every file whose tag names them alone. Picking a sort name another
 * composer already carries ties the two spellings into one composer. Blank removes the tag.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerSortDialog(
    composer: String,
    onDismiss: () -> Unit,
    viewModel: ComposerSortViewModel = hiltViewModel(),
    writer: BatchTagEditorViewModel = hiltViewModel(key = COMPOSER_SORT_KEY),
) {
    val resources = LocalResources.current
    var value by remember { mutableStateOf("") }
    var current by remember { mutableStateOf<String?>(null) }
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    var offered by remember { mutableStateOf(emptyList<String>()) }
    val running by writer.running.collectAsStateWithLifecycle()
    val result by writer.result.collectAsStateWithLifecycle()

    LaunchedEffect(composer) {
        current = viewModel.currentSort(composer)
        value = current.orEmpty()
        tracks = viewModel.tracksToTag(composer)
    }
    LaunchedEffect(value) {
        delay(SUGGEST_DELAY_MS)
        offered = viewModel.suggestions(value)
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        writer.onConsent(it.resultCode == Activity.RESULT_OK)
    }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(result) {
        when (val outcome = result) {
            is BatchTagEditResult.NeedsPermission ->
                consent.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
            is BatchTagEditResult.Applied -> {
                ToastManager.show(
                    resources.getString(R.string.batch_edit_done, outcome.succeeded, outcome.total),
                    if (outcome.succeeded == outcome.total) ToastType.SUCCESS else ToastType.ERROR,
                )
                dismiss()
            }
            null -> Unit
        }
        if (result != null) writer.consumeResult()
    }

    val targets = tracks.orEmpty()
    val changed = value.trim() != current.orEmpty()
    KitsuDialog(
        onDismiss = { if (!running) onDismiss() },
        title = stringResource(R.string.composer_sort_title, composer),
        icon = lucide(Lucide.drawable.lucide_ic_arrow_down_a_z),
        dismissOnClickOutside = false,
        confirm = DialogAction(
            label = stringResource(R.string.composer_sort_write),
            enabled = changed && targets.isNotEmpty() && !running,
            busy = running,
        ) {
            writer.apply(targets, TrackMetadataUpdate(extended = mapOf(ExtendedTag.COMPOSER_SORT to value.trim())))
        },
    ) {
        KitsuTextField(
            value = value,
            onValueChange = { value = it },
            label = stringResource(R.string.tag_composer_sort),
            placeholder = stringResource(R.string.composer_sort_placeholder),
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
        )
        if (offered.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                offered.forEach { sort -> KitsuChip(label = sort, selected = false, onClick = { value = sort }) }
            }
        }
        Text(
            text = stringResource(R.string.composer_sort_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        tracks?.let { found ->
            Text(
                text = if (found.isEmpty()) {
                    stringResource(R.string.composer_sort_nothing)
                } else {
                    pluralStringResource(R.plurals.composer_sort_tracks, found.size, found.size)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

private const val COMPOSER_SORT_KEY = "composer-sort"
private const val SUGGEST_DELAY_MS = 150L
