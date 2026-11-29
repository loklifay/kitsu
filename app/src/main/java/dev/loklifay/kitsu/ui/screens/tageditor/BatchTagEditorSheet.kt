package dev.loklifay.kitsu.ui.screens.tageditor

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.service.BatchTagEditResult
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.components.common.rememberUnsavedChangesGuard
import dev.loklifay.kitsu.ui.screens.settings.components.InfoNote
import dev.loklifay.kitsu.ui.viewmodels.BatchFieldEdit
import dev.loklifay.kitsu.ui.viewmodels.BatchTagEditorViewModel
import dev.loklifay.kitsu.ui.viewmodels.BatchTagField
import dev.loklifay.kitsu.ui.viewmodels.batchRewriteWorthWarning
import dev.loklifay.kitsu.ui.viewmodels.batchUpdateOf
import dev.loklifay.kitsu.ui.viewmodels.batchYearValid
import dev.loklifay.kitsu.ui.viewmodels.decodeBatchEdits
import dev.loklifay.kitsu.ui.viewmodels.encodeBatchEdits
import dev.loklifay.kitsu.ui.viewmodels.fieldCount

/** One value for many tracks; a field is left alone until typed into, and the eraser empties an optional tag. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchTagEditorSheet(
    tracks: List<Track>,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
    viewModel: BatchTagEditorViewModel = hiltViewModel(key = BATCH_TAGS_KEY),
) {
    val resources = LocalResources.current
    var edits by rememberSaveable(stateSaver = BatchEditsSaver) {
        mutableStateOf(emptyMap<BatchTagField, BatchFieldEdit>())
    }
    val running by viewModel.running.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val updates = batchUpdateOf(edits)
    val yearValid = batchYearValid(edits[BatchTagField.YEAR] ?: BatchFieldEdit.Keep)
    val hasChanges = updates.fieldCount > 0

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.onConsent(it.resultCode == Activity.RESULT_OK)
    }
    val applied by rememberUpdatedState(onDone)
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(result) {
        when (val outcome = result) {
            is BatchTagEditResult.NeedsPermission ->
                consent.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
            is BatchTagEditResult.Applied -> {
                val allSucceeded = outcome.succeeded == outcome.total
                ToastManager.show(
                    resources.getString(R.string.batch_edit_done, outcome.succeeded, outcome.total),
                    if (allSucceeded) ToastType.SUCCESS else ToastType.ERROR,
                )
                applied()
                dismiss()
            }
            null -> Unit
        }
        if (result != null) viewModel.consumeResult()
    }

    val askToLeave = rememberUnsavedChangesGuard(hasChanges = hasChanges && !running, onLeave = onDismiss)
    val keepOpen by rememberUpdatedState(running || hasChanges)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            // A swipe or a tap on the scrim with edits in the fields asks first, and a running edit stays.
            if (target == SheetValue.Hidden && keepOpen) {
                if (!running) askToLeave()
                false
            } else {
                true
            }
        },
    )

    KitsuBottomSheet(onDismiss = { if (!keepOpen) onDismiss() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetTitle(pluralStringResource(R.plurals.batch_edit_title, tracks.size, tracks.size))
            Text(
                text = stringResource(R.string.batch_edit_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (tracks.any { !it.ownsFile }) InfoNote(text = stringResource(R.string.batch_edit_cue_note), inset = 0.dp)
            val rewritten = remember(tracks) { batchRewriteWorthWarning(tracks) }
            if (rewritten != null) {
                val size = rememberFileFacts().fileSize(rewritten)
                InfoNote(text = stringResource(R.string.batch_edit_rewrite_note, size), inset = 0.dp)
            }
            Spacer(modifier = Modifier.height(8.dp))

            val field = @Composable { tag: BatchTagField, label: Int, icon: Int, values: List<String?>, at: Modifier ->
                BatchField(
                    label = stringResource(label),
                    icon = icon,
                    placeholder = placeholderFor(values),
                    edit = edits[tag] ?: BatchFieldEdit.Keep,
                    clearable = tag.clearable,
                    numeric = tag == BatchTagField.YEAR,
                    isError = tag == BatchTagField.YEAR && !yearValid,
                    enabled = !running,
                    onEdit = { edits = edits + (tag to it) },
                    modifier = at,
                )
            }
            val artists = tracks.map { it.artist }
            field(
                BatchTagField.ARTIST,
                R.string.tag_editor_artist,
                Lucide.drawable.lucide_ic_user_round,
                artists,
                Modifier,
            )
            val albums = tracks.map { it.album }
            field(BatchTagField.ALBUM, R.string.tag_editor_album, Lucide.drawable.lucide_ic_disc_3, albums, Modifier)
            field(
                BatchTagField.ALBUM_ARTIST,
                R.string.tag_editor_album_artist,
                Lucide.drawable.lucide_ic_users_round,
                tracks.map { it.albumArtist },
                Modifier,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                field(
                    BatchTagField.GENRE,
                    R.string.tag_editor_genre,
                    Lucide.drawable.lucide_ic_guitar,
                    tracks.map { it.genre },
                    Modifier.weight(1f),
                )
                field(
                    BatchTagField.YEAR,
                    R.string.tag_editor_year,
                    Lucide.drawable.lucide_ic_calendar,
                    tracks.map { it.year?.toString() },
                    Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            GroupLabel(stringResource(R.string.tag_editor_more_tags))
            BatchTagField.entries.forEach { batchField ->
                val tag = batchField.extended ?: return@forEach
                field(batchField, tag.labelRes, tag.icon, tracks.map { it.extended[tag] }, Modifier)
            }

            Spacer(modifier = Modifier.height(12.dp))
            DialogActionRow(
                confirm = DialogAction(
                    label = stringResource(R.string.batch_edit_apply, tracks.size),
                    enabled = hasChanges && yearValid,
                    busy = running,
                    icon = Lucide.drawable.lucide_ic_check,
                ) { viewModel.apply(tracks, updates) },
                dismiss = null,
            )
        }
    }
}

/** What the tracks share, a blank string when none has the tag, or null when they differ. */
@Composable
private fun placeholderFor(values: List<String?>): String {
    val distinct = values.map { it.orEmpty() }.distinct()
    return when {
        distinct.size > 1 -> stringResource(R.string.batch_edit_various)
        distinct.singleOrNull().isNullOrBlank() -> stringResource(R.string.batch_edit_empty)
        else -> distinct.single()
    }
}

@Composable
@Suppress("LongParameterList")
private fun BatchField(
    label: String,
    @DrawableRes icon: Int,
    placeholder: String,
    edit: BatchFieldEdit,
    clearable: Boolean,
    numeric: Boolean,
    isError: Boolean,
    enabled: Boolean,
    onEdit: (BatchFieldEdit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearing = edit == BatchFieldEdit.Clear
    KitsuTextField(
        value = (edit as? BatchFieldEdit.Set)?.value.orEmpty(),
        onValueChange = { onEdit(if (it.isEmpty()) BatchFieldEdit.Keep else BatchFieldEdit.Set(it)) },
        label = label,
        placeholder = if (clearing) stringResource(R.string.batch_edit_will_clear) else placeholder,
        leadingIcon = lucide(icon),
        trailingIcon = if (clearable) {
            {
                IconButton(onClick = { onEdit(if (clearing) BatchFieldEdit.Keep else BatchFieldEdit.Clear) }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_eraser),
                        contentDescription = stringResource(
                            if (clearing) R.string.batch_edit_keep_field else R.string.batch_edit_clear_field,
                        ),
                        tint = if (clearing) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    )
                }
            }
        } else {
            null
        },
        supportingText = if (isError) stringResource(R.string.batch_edit_year_invalid) else null,
        isError = isError,
        enabled = enabled && !clearing,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            imeAction = ImeAction.Next,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

private val BatchEditsSaver = Saver<Map<BatchTagField, BatchFieldEdit>, ArrayList<String>>(
    save = { encodeBatchEdits(it) },
    restore = { decodeBatchEdits(it) },
)

private const val BATCH_TAGS_KEY = "batch-tags"
