package dev.loklifay.kitsu.ui.screens.tageditor

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.TagEditFailure
import dev.loklifay.kitsu.domain.service.TagEditResult
import dev.loklifay.kitsu.domain.service.TrackMetadata
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.EmptyStateAction
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.ToastAction
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.components.common.rememberUnsavedChangesGuard
import dev.loklifay.kitsu.ui.screens.settings.components.InfoNote
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.ArtworkEdit
import dev.loklifay.kitsu.ui.viewmodels.IntegrationsViewModel
import dev.loklifay.kitsu.ui.viewmodels.SuggestedField
import dev.loklifay.kitsu.ui.viewmodels.TagEditorEvent
import dev.loklifay.kitsu.ui.viewmodels.TagEditorViewModel
import dev.loklifay.kitsu.ui.viewmodels.TagFields
import dev.loklifay.kitsu.ui.viewmodels.fieldCount
import dev.loklifay.kitsu.ui.viewmodels.updateFrom
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: TagEditorViewModel = hiltViewModel(),
    integrationsViewModel: IntegrationsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val artworkEdit by viewModel.artworkEdit.collectAsStateWithLifecycle()
    val integrations by integrationsViewModel.preferences.collectAsStateWithLifecycle()
    val fields = viewModel.fields
    val context = LocalContext.current
    val resources = LocalResources.current
    val fileFacts = rememberFileFacts()
    var showCoverMenu by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let { viewModel.setArtwork(ArtworkEdit.Replace(it)) }
    }

    // On Android 11+ MediaStore refuses a write to a file the app does not own until the user
    // consents; the refusal carries the IntentSender that asks, and the save is replayed after it.
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) viewModel.save() else viewModel.clearSaveResult()
    }

    val initial = state.initial
    val idsPending = state.musicBrainz != null
    val changeCount by remember(initial, artworkEdit, idsPending) {
        derivedStateOf {
            fields.values().updateFrom(initial).fieldCount +
                (if (artworkEdit == ArtworkEdit.Keep) 0 else 1) +
                (if (idsPending) 1 else 0)
        }
    }
    val leave = rememberUnsavedChangesGuard(
        hasChanges = changeCount > 0 && !state.isSaving && !state.isLoading,
        onLeave = onNavigateBack,
        onSave = viewModel::save,
    )
    // The write already took its snapshot: nothing typed or left behind now could reach the file.
    BackHandler(enabled = state.isSaving) {}

    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    LaunchedEffect(state.saveResult) {
        when (val result = state.saveResult) {
            is TagEditResult.Success -> {
                ToastManager.show(resources.getString(R.string.tag_editor_saved), ToastType.SUCCESS)
                currentOnNavigateBack()
            }
            is TagEditResult.Error -> {
                ToastManager.show(
                    message = resources.getString(result.failure.messageRes),
                    type = ToastType.ERROR,
                    action = when (result.failure) {
                        TagEditFailure.NOT_INDEXED -> ToastAction(
                            icon = Lucide.drawable.lucide_ic_scan_search,
                            contentDescription = resources.getString(R.string.tag_editor_index_file),
                            label = resources.getString(R.string.tag_editor_index_file),
                            onClick = viewModel::indexFile,
                        )
                        // A retry would meet the same file again.
                        TagEditFailure.CHANGED -> null
                        else -> ToastAction(
                            icon = Lucide.drawable.lucide_ic_refresh_cw,
                            contentDescription = resources.getString(R.string.action_retry),
                            label = resources.getString(R.string.action_retry),
                            onClick = viewModel::save,
                        )
                    },
                )
                viewModel.clearSaveResult()
            }
            is TagEditResult.NeedsPermission -> {
                consentLauncher.launch(IntentSenderRequest.Builder(result.intentSender).build())
            }
            null -> {}
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TagEditorEvent.Filled -> ToastManager.undoable(
                    message = context.resources.getQuantityString(
                        R.plurals.tag_editor_fields_filled,
                        event.fields,
                        event.fields,
                    ),
                    undoDescription = resources.getString(R.string.action_undo),
                ) { viewModel.restore(event.previous) }
                TagEditorEvent.NothingFound -> ToastManager.info(resources.getString(R.string.search_no_results))
                TagEditorEvent.CoverNotFound ->
                    ToastManager.info(resources.getString(R.string.tag_editor_cover_not_found))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tag_editor_title)) },
                navigationIcon = {
                    IconButton(onClick = leave, enabled = !state.isSaving) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (!state.isLoading && !state.isMissing) {
                SaveButton(
                    changes = changeCount,
                    saving = state.isSaving,
                    waiting = state.isFillPending,
                    onClick = viewModel::save,
                )
            }
        },
    ) { paddingValues ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .consumeWindowInsets(paddingValues)
        when {
            state.isMissing -> EmptyState(
                icon = lucide(Lucide.drawable.lucide_ic_file_x),
                message = stringResource(R.string.tag_editor_track_missing),
                modifier = contentModifier,
            ) {
                EmptyStateAction(
                    label = stringResource(R.string.action_back),
                    onClick = onNavigateBack,
                    icon = Lucide.drawable.lucide_ic_arrow_left,
                )
            }
            state.isLoading -> Box(modifier = contentModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                val editable = !state.isSaving
                val header: @Composable ColumnScope.() -> Unit = {
                    FileHeader(
                        artwork = when (val edit = artworkEdit) {
                            ArtworkEdit.Keep -> state.artworkUri
                            is ArtworkEdit.Replace -> edit.uri
                            ArtworkEdit.Remove -> null
                        },
                        fileName = state.fileName,
                        facts = listOfNotNull(
                            state.fileName.substringAfterLast('.', "").uppercase().ifEmpty { null },
                            state.bitrate?.let(fileFacts::bitrate),
                            state.fileSize.takeIf { it > 0 }?.let(fileFacts::fileSize),
                        ),
                        busy = state.isFetchingCover,
                        enabled = editable,
                        onChangeArtwork = { showCoverMenu = true }.takeUnless { state.isCueTrack },
                    )
                    if (state.isCueTrack) {
                        InfoNote(text = stringResource(R.string.tag_editor_cue_sheet_note), inset = 0.dp)
                    } else if (AudioTags.isHiddenFromPlatform(state.fileName.substringAfterLast('.', ""))) {
                        InfoNote(text = stringResource(R.string.tag_editor_hidden_tags_note), inset = 0.dp)
                    }
                    Tools(
                        lookingUp = state.isLookingUp,
                        enabled = editable,
                        musicBrainzEnabled = integrations.musicbrainzEnabled,
                        onAutoTag = viewModel::autoTag,
                        onFromFileName = viewModel::parseFromFilename.takeUnless { state.isCueTrack },
                    )
                    state.musicBrainz?.let { ids ->
                        MusicBrainzIdsNote(ids, enabled = editable, onDrop = viewModel::dropMusicBrainz)
                    }
                }
                val form: @Composable ColumnScope.() -> Unit = {
                    TagForm(
                        fields = fields,
                        suggest = viewModel::suggestions,
                        trackNumberEditable = !state.isCueTrack,
                        enabled = editable,
                    )
                    ExtendedTagForm(
                        fields = fields,
                        suggest = viewModel::suggestions,
                        composerOnly = state.isCueTrack,
                        initiallyOpen = state.initial.extended.isNotEmpty(),
                        enabled = editable,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (LocalWideLayout.current) {
                    Row(
                        modifier = contentModifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        EditorColumn(Modifier.weight(WIDE_HEADER_SHARE), content = header)
                        EditorColumn(Modifier.weight(1f - WIDE_HEADER_SHARE), content = form)
                    }
                } else {
                    EditorColumn(contentModifier.padding(horizontal = 16.dp)) {
                        header()
                        form()
                    }
                }
            }
        }
    }

    if (state.choices.isNotEmpty()) {
        MusicBrainzChoicesSheet(
            options = state.choices,
            onPick = viewModel::pickChoice,
            onDismiss = viewModel::dismissChoices,
        )
    }

    if (showCoverMenu) {
        CoverMenu(
            hasCover = when (artworkEdit) {
                ArtworkEdit.Keep -> state.artworkUri != null
                is ArtworkEdit.Replace -> true
                ArtworkEdit.Remove -> false
            },
            changed = artworkEdit != ArtworkEdit.Keep,
            canSearch = fields.album.text.isNotBlank(),
            onGallery = {
                imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onSearch = viewModel::findCoverOnline,
            onRemove = { viewModel.setArtwork(ArtworkEdit.Remove) },
            onRevert = { viewModel.setArtwork(ArtworkEdit.Keep) },
            onDismiss = { showCoverMenu = false },
        )
    }
}

@Composable
private fun EditorColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** "Save (N)": enabled only once something changed, and N says how many tags will be written. */
@Composable
private fun SaveButton(changes: Int, saving: Boolean, waiting: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !saving && !waiting && changes > 0,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .heightIn(min = 52.dp),
    ) {
        if (saving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = LocalContentColor.current,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(lucide(Lucide.drawable.lucide_ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (changes > 0) {
                    stringResource(R.string.tag_editor_save_count, changes)
                } else {
                    stringResource(R.string.action_save)
                },
            )
        }
    }
}

@Composable
private fun FileHeader(
    artwork: Any?,
    fileName: String,
    facts: List<String>,
    busy: Boolean,
    enabled: Boolean,
    onChangeArtwork: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(KitsuRadius.L))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(
                        if (onChangeArtwork == null) {
                            Modifier
                        } else {
                            Modifier.clickable(
                                enabled = enabled,
                                onClickLabel = stringResource(R.string.tag_editor_change_cover),
                                onClick = onChangeArtwork,
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (artwork == null) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_music),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                } else {
                    AsyncImage(
                        model = artwork,
                        contentDescription = stringResource(R.string.tag_editor_album_art),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (busy) CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                if (onChangeArtwork != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = BADGE_ALPHA)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_pencil),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 3,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    facts.forEach { fact -> FactPill(fact) }
                }
            }
        }
    }
}

/**
 * Auto-tag and "from the file name". Auto-tag asks MusicBrainz, so with that switched off it stays in
 * its place, dimmed, and a tap says where to switch it on.
 */
@Composable
private fun Tools(
    lookingUp: Boolean,
    enabled: Boolean,
    musicBrainzEnabled: Boolean,
    onAutoTag: () -> Unit,
    onFromFileName: (() -> Unit)?,
) {
    val offHint = stringResource(R.string.tag_editor_auto_tag_off)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolButton(
            icon = lucide(Lucide.drawable.lucide_ic_sparkles),
            label = stringResource(R.string.tag_editor_auto_tag),
            busy = lookingUp,
            enabled = enabled,
            onClick = if (musicBrainzEnabled) onAutoTag else ({ ToastManager.info(offHint) }),
            modifier = Modifier
                .weight(1f)
                .alpha(if (musicBrainzEnabled) 1f else DIMMED_ALPHA),
        )
        if (onFromFileName != null) {
            ToolButton(
                icon = lucide(Lucide.drawable.lucide_ic_file_text),
                label = stringResource(R.string.tag_editor_from_filename),
                enabled = enabled,
                onClick = onFromFileName,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** What MusicBrainz answered when nothing matched the fields: each recording on each of its releases. */
@Composable
private fun MusicBrainzChoicesSheet(
    options: List<TrackMetadata>,
    onPick: (TrackMetadata) -> Unit,
    onDismiss: () -> Unit,
) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(
                title = stringResource(R.string.tag_editor_choose_title),
                subtitle = stringResource(R.string.tag_editor_choose_hint),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.M))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(lucide(Lucide.drawable.lucide_ic_sparkles), contentDescription = null)
                }
            }
        },
    ) {
        ActionGroup {
            options.forEach { option ->
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_disc_3),
                    label = listOfNotNull(option.title, option.artist).joinToString(" — "),
                    subtitle = listOfNotNull(option.album, option.year?.toString())
                        .joinToString(" · ")
                        .ifEmpty { null },
                    onClick = {
                        onDismiss()
                        onPick(option)
                    },
                )
            }
        }
    }
}

/** The ids a confident auto-tag match will write, with a way to keep them out of the file. */
@Composable
private fun MusicBrainzIdsNote(ids: MusicBrainzIds, enabled: Boolean, onDrop: () -> Unit) {
    val parts = listOfNotNull(
        R.string.file_info_mb_recording.takeIf { ids.recordingId != null },
        R.string.file_info_mb_artist.takeIf { ids.artistIds.isNotEmpty() },
        R.string.file_info_mb_release.takeIf { ids.releaseId != null },
    ).map { stringResource(it).replaceFirstChar(Char::lowercaseChar) }
    Surface(
        shape = RoundedCornerShape(KitsuRadius.L),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_fingerprint_pattern),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.tag_editor_mbid_note, parts.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDrop, enabled = enabled) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.tag_editor_mbid_drop),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled && !busy,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ColumnScope.TagForm(
    fields: TagFields,
    suggest: suspend (SuggestedField, String) -> List<String>,
    trackNumberEditable: Boolean,
    enabled: Boolean,
) {
    FieldGroup {
        TagField(
            label = stringResource(R.string.tag_editor_title_label),
            state = fields.title,
            icon = Lucide.drawable.lucide_ic_type,
            enabled = enabled,
        )
        TagField(
            label = stringResource(R.string.tag_editor_artist),
            state = fields.artist,
            icon = Lucide.drawable.lucide_ic_user_round,
            suggestions = SuggestedField.ARTIST,
            suggest = suggest,
            enabled = enabled,
        )
    }

    FieldGroup {
        TagField(
            label = stringResource(R.string.tag_editor_album),
            state = fields.album,
            icon = Lucide.drawable.lucide_ic_disc_3,
            suggestions = SuggestedField.ALBUM,
            suggest = suggest,
            enabled = enabled,
        )
        TagField(
            label = stringResource(R.string.tag_editor_album_artist),
            state = fields.albumArtist,
            icon = Lucide.drawable.lucide_ic_users_round,
            suggestions = SuggestedField.ALBUM_ARTIST,
            suggest = suggest,
            enabled = enabled,
        )
        TagField(
            label = stringResource(R.string.tag_editor_genre),
            state = fields.genre,
            icon = Lucide.drawable.lucide_ic_guitar,
            suggestions = SuggestedField.GENRE,
            suggest = suggest,
            enabled = enabled,
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(
            label = stringResource(R.string.tag_editor_year),
            placeholder = stringResource(R.string.tag_editor_year_placeholder),
            state = fields.year,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        NumberField(
            label = stringResource(R.string.tag_editor_track_num),
            placeholder = stringResource(R.string.tag_editor_number_placeholder),
            state = fields.trackNumber,
            enabled = enabled && trackNumberEditable,
            modifier = Modifier.weight(1f),
        )
        NumberField(
            label = stringResource(R.string.tag_editor_disc_num),
            placeholder = stringResource(R.string.tag_editor_number_placeholder),
            state = fields.discNumber,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The extended tags, folded away under one row unless the file already holds some. A cue track gets
 * only the composer: its sheet has a line for that and for nothing else here.
 */
@Composable
private fun ExtendedTagForm(
    fields: TagFields,
    suggest: suspend (SuggestedField, String) -> List<String>,
    composerOnly: Boolean,
    initiallyOpen: Boolean,
    enabled: Boolean,
) {
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    val filled by remember { derivedStateOf { fields.extended.values.count { it.text.isNotBlank() } } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.L))
            .clickable(onClickLabel = stringResource(R.string.tag_editor_more_tags)) { open = !open }
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(lucide(Lucide.drawable.lucide_ic_tags), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = if (filled > 0) {
                stringResource(R.string.tag_editor_more_tags_filled, filled)
            } else {
                stringResource(R.string.tag_editor_more_tags)
            },
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Icon(
            lucide(if (open) Lucide.drawable.lucide_ic_chevron_up else Lucide.drawable.lucide_ic_chevron_down),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
    }
    AnimatedVisibility(visible = open) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FieldGroup {
                ExtendedField(ExtendedTag.COMPOSER, fields, enabled, SuggestedField.COMPOSER, suggest)
                if (!composerOnly) {
                    ExtendedField(ExtendedTag.LYRICIST, fields, enabled, SuggestedField.LYRICIST, suggest)
                    ExtendedField(ExtendedTag.CONDUCTOR, fields, enabled, SuggestedField.CONDUCTOR, suggest)
                    ExtendedField(ExtendedTag.ORCHESTRA, fields, enabled, SuggestedField.ORCHESTRA, suggest)
                }
            }
            if (!composerOnly) {
                FieldGroup {
                    ExtendedField(ExtendedTag.WORK, fields, enabled, SuggestedField.WORK, suggest)
                    ExtendedField(ExtendedTag.MOVEMENT, fields, enabled)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ExtendedTag.MOVEMENT_NUMBER, ExtendedTag.MOVEMENT_COUNT, ExtendedTag.BPM).forEach { tag ->
                        NumberField(
                            label = stringResource(tag.labelRes),
                            placeholder = stringResource(R.string.tag_editor_number_placeholder),
                            state = fields.extended.getValue(tag),
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                GroupLabel(stringResource(R.string.tag_editor_sort_group))
                FieldGroup {
                    SORT_TAGS.forEach { tag -> ExtendedField(tag, fields, enabled) }
                }
            }
        }
    }
}

@Composable
private fun ExtendedField(
    tag: ExtendedTag,
    fields: TagFields,
    enabled: Boolean,
    suggestions: SuggestedField? = null,
    suggest: (suspend (SuggestedField, String) -> List<String>)? = null,
) {
    TagField(
        label = stringResource(tag.labelRes),
        state = fields.extended.getValue(tag),
        icon = tag.icon,
        enabled = enabled,
        suggestions = suggestions,
        suggest = suggest,
    )
}

private val SORT_TAGS = listOf(
    ExtendedTag.TITLE_SORT,
    ExtendedTag.ARTIST_SORT,
    ExtendedTag.ALBUM_SORT,
    ExtendedTag.ALBUM_ARTIST_SORT,
    ExtendedTag.COMPOSER_SORT,
)

@Composable
private fun FieldGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * A text tag; with [suggestions] it offers, while focused, what the library already spells that way,
 * so one artist does not end up under three spellings.
 */
@Composable
private fun TagField(
    label: String,
    state: TextFieldState,
    @DrawableRes icon: Int,
    enabled: Boolean,
    suggestions: SuggestedField? = null,
    suggest: (suspend (SuggestedField, String) -> List<String>)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var offered by remember { mutableStateOf(emptyList<String>()) }
    val lookUp by rememberUpdatedState(suggest)
    if (suggestions != null) {
        LaunchedEffect(suggestions, focused) {
            if (!focused) {
                offered = emptyList()
                return@LaunchedEffect
            }
            snapshotFlow { state.text.toString() }.collectLatest { typed ->
                delay(SUGGEST_DELAY_MS)
                offered = lookUp?.invoke(suggestions, typed).orEmpty()
            }
        }
    }
    Column {
        KitsuTextField(
            state = state,
            label = label,
            leadingIcon = lucide(icon),
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
        )
        AnimatedVisibility(visible = enabled && offered.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                offered.forEach { value ->
                    KitsuChip(
                        label = value,
                        selected = false,
                        onClick = {
                            state.setTextAndPlaceCursorAtEnd(value)
                            offered = emptyList()
                        },
                    )
                }
            }
        }
    }
}

/** A third of the row is too narrow for a full-size label, which wrapped and made the field taller. */
@Composable
private fun NumberField(
    label: String,
    placeholder: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    KitsuTextField(
        state = state,
        label = label,
        placeholder = placeholder,
        alwaysMinimizeLabel = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
@Suppress("LongParameterList")
private fun CoverMenu(
    hasCover: Boolean,
    changed: Boolean,
    canSearch: Boolean,
    onGallery: () -> Unit,
    onSearch: () -> Unit,
    onRemove: () -> Unit,
    onRevert: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pick = { action: () -> Unit ->
        onDismiss()
        action()
    }
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(title = stringResource(R.string.tag_editor_cover), subtitle = null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.M))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(lucide(Lucide.drawable.lucide_ic_image), contentDescription = null)
                }
            }
        },
    ) {
        ActionGroup {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_images),
                label = stringResource(R.string.tag_editor_cover_gallery),
                onClick = { pick(onGallery) },
            )
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_globe),
                label = stringResource(R.string.tag_editor_cover_search),
                subtitle = if (canSearch) null else stringResource(R.string.tag_editor_cover_search_needs_album),
                enabled = canSearch,
                onClick = { pick(onSearch) },
            )
        }
        ActionGroup {
            if (changed) {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_undo_2),
                    label = stringResource(R.string.tag_editor_cover_revert),
                    onClick = { pick(onRevert) },
                )
            }
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_image_off),
                label = stringResource(R.string.tag_editor_cover_remove),
                destructive = true,
                enabled = hasCover,
                onClick = { pick(onRemove) },
            )
        }
    }
}

private const val BADGE_ALPHA = 0.55f
private const val DIMMED_ALPHA = 0.5f
private const val WIDE_HEADER_SHARE = 0.42f
private const val SUGGEST_DELAY_MS = 150L

private val TagEditFailure.messageRes: Int
    get() = when (this) {
        TagEditFailure.INVALID_IMAGE -> R.string.tag_editor_error_image
        TagEditFailure.NOT_INDEXED -> R.string.tag_editor_error_not_indexed
        TagEditFailure.FILE_NOT_WRITTEN -> R.string.tag_editor_error_write
        TagEditFailure.LIBRARY_NOT_UPDATED -> R.string.tag_editor_error_library
        TagEditFailure.CHANGED -> R.string.tag_editor_error_changed
    }
