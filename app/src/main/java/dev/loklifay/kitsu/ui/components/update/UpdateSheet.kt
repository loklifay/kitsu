package dev.loklifay.kitsu.ui.components.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.update.UpdateStage
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.viewmodels.AppUpdateViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(onDismiss: () -> Unit, viewModel: AppUpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val release = state.release
    if (release == null) {
        val close by rememberUpdatedState(onDismiss)
        LaunchedEffect(Unit) { close() }
        return
    }
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SheetTitle(stringResource(R.string.update_sheet_title, release.versionName))
                Text(
                    text = stringResource(
                        R.string.update_sheet_subtitle,
                        BuildConfig.VERSION_NAME,
                        rememberFileFacts().fileSize(release.sizeBytes),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            ReleaseNotesList(release.notes, Modifier.weight(1f, fill = false))
            val stage = state.stage
            if (stage is UpdateStage.Downloading) {
                UpdatePlate(release, stage, onClick = null, onClose = viewModel::cancelDownload)
            } else {
                val downloaded = stage == UpdateStage.Downloaded
                DialogActionRow(
                    confirm = DialogAction(
                        stringResource(if (downloaded) R.string.update_install else R.string.update_download),
                        onClick = if (downloaded) viewModel::install else viewModel::download,
                    ),
                    dismiss = DialogAction(
                        stringResource(R.string.action_later),
                        onClick = {
                            viewModel.dismiss()
                            onDismiss()
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun ReleaseNotesList(markdown: String, modifier: Modifier = Modifier) {
    val notes = remember(markdown) { releaseNotes(markdown) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        notes.forEach { note ->
            when (note.style) {
                NoteStyle.HEADING -> Text(
                    text = note.text,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp),
                )

                NoteStyle.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoteText(AnnotatedString("•"))
                    NoteText(note.text)
                }

                NoteStyle.TEXT -> NoteText(note.text)
            }
        }
    }
}

@Composable
private fun NoteText(text: AnnotatedString) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
