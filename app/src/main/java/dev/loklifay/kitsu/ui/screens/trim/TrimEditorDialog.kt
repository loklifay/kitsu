package dev.loklifay.kitsu.ui.screens.trim

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.trim.TrimFailure
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberUnsavedChangesGuard
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.library.components.shareAudioFile
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.TrimEditorEvent
import dev.loklifay.kitsu.ui.viewmodels.TrimEditorState
import dev.loklifay.kitsu.ui.viewmodels.TrimEditorViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrimHandle
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Full screen over its opener, so no route is needed.
 * Back, close and system dismiss all ask once an edge has moved.
 */
@Composable
fun TrimEditorDialog(
    track: Track,
    onDismiss: () -> Unit,
    viewModel: TrimEditorViewModel = hiltViewModel(key = EDITOR_KEY),
) {
    val editorState = viewModel.state.collectAsStateWithLifecycle()
    val hasChanges by remember { derivedStateOf { editorState.value.edited && !editorState.value.busy } }
    val leave = rememberUnsavedChangesGuard(hasChanges = hasChanges, onLeave = onDismiss)
    Dialog(
        onDismissRequest = leave,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // A dialog window wraps its content by default; this one fills the screen.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        TrimEditor(track = track, onClose = leave, onFinish = onDismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimEditor(
    track: Track,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    viewModel: TrimEditorViewModel = hiltViewModel(key = EDITOR_KEY),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Held as State and read only in leaves and the waveform's draw phase: it ticks 25 times a second.
    val playhead = viewModel.preview.positionMs.collectAsStateWithLifecycle()
    val detailedPeaks by viewModel.detailedPeaks.collectAsStateWithLifecycle()
    val libraryMinMs by viewModel.libraryMinMs.collectAsStateWithLifecycle()
    val previewing by viewModel.preview.playing.collectAsStateWithLifecycle()
    // Only whether there is a place to put an edge at; that flips rarely, the place itself does not.
    val hasPlayhead by remember { derivedStateOf { playhead.value >= 0 } }
    val close by rememberUpdatedState(onFinish)
    var confirmReplace by remember { mutableStateOf(false) }

    // Replacing rewrites the original, which no undo brings back.
    fun requestSave() {
        if (state.mode == TrimMode.REPLACE) confirmReplace = true else viewModel.save()
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.save()
    }

    LaunchedEffect(track.id) { viewModel.open(track) }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TrimEditorEvent.NeedsPermission ->
                    consent.launch(IntentSenderRequest.Builder(event.intentSender).build())
                is TrimEditorEvent.Saved -> {
                    val message = when (event.mode) {
                        TrimMode.COPY -> resources.getString(R.string.trim_saved_copy, File(event.outputPath).name)
                        TrimMode.SPLIT ->
                            context.resources.getQuantityString(R.plurals.trim_saved_parts, event.files, event.files)
                        TrimMode.REPLACE -> resources.getString(R.string.trim_done)
                    }
                    ToastManager.show(message, ToastType.SUCCESS)
                    if (event.tagsLost) context.showToast(R.string.trim_tags_lost, ToastType.WARNING)
                    event.movedLyrics?.let { moved ->
                        ToastManager.undoable(
                            message = resources.getString(R.string.trim_lyrics_moved),
                            undoDescription = resources.getString(R.string.action_undo),
                            onUndo = { viewModel.undoLyricsMove(moved) },
                        )
                    }
                    close()
                }
                is TrimEditorEvent.ReadyToShare -> shareAudioFile(context, File(event.path))
                is TrimEditorEvent.Failed -> context.showToast(failureText(event.reason), ToastType.ERROR)
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        AppBarTitle(title = stringResource(R.string.trim_title), subtitle = track.title)
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_x),
                                contentDescription = stringResource(R.string.action_close),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = viewModel::undo, enabled = state.canUndo && !state.busy) {
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_undo_2),
                                contentDescription = stringResource(R.string.action_undo),
                            )
                        }
                    },
                )
            },
            bottomBar = { SaveBar(state = state, onSave = ::requestSave, onShare = viewModel::share) },
        ) { padding ->
            val listening: @Composable ColumnScope.() -> Unit = {
                TrimWaveform(
                    state = state,
                    peaks = detailedPeaks,
                    previewing = previewing,
                    playheadMs = { playhead.value },
                    onSelect = viewModel::select,
                    onMove = viewModel::drag,
                    onMoveEnd = viewModel::snapToQuiet,
                    onSeek = viewModel.preview::seekTo,
                    modifier = Modifier.fillMaxWidth(),
                )
                Transport(
                    previewing = previewing,
                    onTogglePreview = viewModel.preview::toggle,
                    onSeek = viewModel.preview::seekBy,
                    onSeekToEdge = viewModel.preview::seekToEdge,
                    onAddCut = viewModel::addCut,
                )
                if (state.cuts.isNotEmpty()) {
                    ToolPill(
                        icon = Lucide.drawable.lucide_ic_ear,
                        text = R.string.trim_listen_joins,
                        onClick = viewModel.preview::playJoins,
                    )
                }
                CutChips(state = state, onSelect = viewModel::select, onRemove = viewModel::removeCut)
            }
            val editing: @Composable ColumnScope.() -> Unit = {
                OutputChoice(state = state, libraryMinMs = libraryMinMs, onModeChange = viewModel::setMode)
                EdgePanel(
                    state = state,
                    hasPlayhead = hasPlayhead,
                    onSelect = viewModel::select,
                    onMove = viewModel::commit,
                    onToPlayhead = viewModel::moveToPlayhead,
                    onNudge = { handle, delta ->
                        // An open field commits first, or closing it would undo the step.
                        focusManager.clearFocus()
                        viewModel.nudge(handle, delta)
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            if (LocalWideLayout.current) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    EditorPane(Modifier.weight(WIDE_WAVE_SHARE), listening)
                    EditorPane(Modifier.weight(1f - WIDE_WAVE_SHARE), editing)
                }
            } else {
                EditorPane(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp),
                ) {
                    listening()
                    editing()
                }
            }
        }
    }

    if (confirmReplace) {
        KitsuDialog(
            onDismiss = { confirmReplace = false },
            title = stringResource(R.string.trim_replace_confirm_title),
            icon = lucide(Lucide.drawable.lucide_ic_replace),
            confirm = DialogAction(
                label = stringResource(R.string.trim_save_replace),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_replace,
            ) {
                confirmReplace = false
                viewModel.save()
            },
        ) {
            DialogMessage(stringResource(R.string.trim_replace_confirm_message))
        }
    }
}

@Composable
private fun EditorPane(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun RowScope.ButtonContent(@DrawableRes icon: Int, @StringRes text: Int) {
    Icon(lucide(icon), contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(modifier = Modifier.width(8.dp))
    Text(stringResource(text), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SaveBar(state: TrimEditorState, onSave: () -> Unit, onShare: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val enabled = !state.busy && state.ready && state.keptMs > 0
        Button(onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f).height(BUTTON_HEIGHT)) {
            when {
                state.saving -> {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.trim_saving))
                }
                state.mode == TrimMode.REPLACE ->
                    ButtonContent(icon = Lucide.drawable.lucide_ic_replace, text = R.string.trim_save_replace)
                state.mode == TrimMode.SPLIT -> {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_split),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(pluralStringResource(R.plurals.trim_save_parts, state.pieces, state.pieces), maxLines = 1)
                }
                else -> ButtonContent(icon = Lucide.drawable.lucide_ic_copy_plus, text = R.string.trim_save_copy)
            }
        }
        FilledTonalIconButton(onClick = onShare, enabled = enabled, modifier = Modifier.size(BUTTON_HEIGHT)) {
            if (state.sharing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_share_2),
                    contentDescription = stringResource(R.string.action_share),
                )
            }
        }
    }
}

/** Stepping while paused moves where play resumes. */
@Composable
private fun Transport(
    previewing: Boolean,
    onTogglePreview: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekToEdge: (forward: Boolean) -> Unit,
    onAddCut: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledIconButton(onClick = onTogglePreview, modifier = Modifier.size(PLAY_BUTTON_SIZE)) {
            val icon = if (previewing) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play
            val label = if (previewing) R.string.trim_stop_preview else R.string.trim_preview
            Icon(imageVector = lucide(icon), contentDescription = stringResource(label))
        }
        SeekButton(
            icon = Lucide.drawable.lucide_ic_rewind,
            label = stringResource(R.string.trim_seek_back),
            holdLabel = stringResource(R.string.trim_seek_to_start),
            onClick = { onSeek(-SEEK_STEP_MS) },
            onHold = { onSeekToEdge(false) },
        )
        SeekButton(
            icon = Lucide.drawable.lucide_ic_fast_forward,
            label = stringResource(R.string.trim_seek_forward),
            holdLabel = stringResource(R.string.trim_seek_to_end),
            onClick = { onSeek(SEEK_STEP_MS) },
            onHold = { onSeekToEdge(true) },
        )
        Spacer(modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = onAddCut) {
            ButtonContent(icon = Lucide.drawable.lucide_ic_scissors, text = R.string.trim_add_cut)
        }
    }
}

/** A tap steps five seconds; a hold goes to the edge. Drawn by hand because an IconButton has no long press. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SeekButton(
    @DrawableRes icon: Int,
    label: String,
    holdLabel: String,
    onClick: () -> Unit,
    onHold: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(SEEK_BUTTON_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = label,
                onLongClickLabel = holdLabel,
                onLongClick = onHold,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            lucide(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Each edge is a full-width card with its own steps. A picked cut adds cards for its two sides; length only reads. */
@Composable
@Suppress("LongParameterList")
private fun EdgePanel(
    state: TrimEditorState,
    hasPlayhead: Boolean,
    onSelect: (TrimHandle) -> Unit,
    onMove: (TrimHandle, Long) -> Unit,
    onToPlayhead: (TrimHandle) -> Unit,
    onNudge: (TrimHandle, Long) -> Unit,
) {
    val cutIndex = when (val handle = state.selected) {
        is TrimHandle.CutStart -> handle.index
        is TrimHandle.CutEnd -> handle.index
        else -> null
    }
    val cut = cutIndex?.let { state.cuts.getOrNull(it) }
    val edges = buildList {
        add(Edge(TrimHandle.Start, Lucide.drawable.lucide_ic_arrow_right_to_line, state.startMs))
        add(Edge(TrimHandle.End, Lucide.drawable.lucide_ic_arrow_left_to_line, state.endMs))
        if (cutIndex != null && cut != null) {
            add(Edge(TrimHandle.CutStart(cutIndex), Lucide.drawable.lucide_ic_scissors, cut.first))
            add(Edge(TrimHandle.CutEnd(cutIndex), Lucide.drawable.lucide_ic_scissors, cut.last))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        edges.forEach { edge ->
            // Keyed by handle: the cut cards come and go, and an open time field must stay on its edge.
            key(edge.handle) {
                EdgeCard(
                    icon = edge.icon,
                    label = handleName(edge.handle),
                    valueMs = edge.valueMs,
                    selected = state.selected == edge.handle,
                    onSelect = { onSelect(edge.handle) },
                    onCommit = { onMove(edge.handle, it) },
                    onNudge = { onNudge(edge.handle, it) },
                    onToPlayhead = if (hasPlayhead) ({ onToPlayhead(edge.handle) }) else null,
                )
            }
        }
        EdgeCard(
            icon = Lucide.drawable.lucide_ic_ruler_dimension_line,
            label = stringResource(R.string.trim_length),
            valueMs = state.keptMs,
            selected = false,
            onSelect = null,
            onCommit = null,
            onNudge = null,
            onToPlayhead = null,
            showsPlayheadAction = false,
        )
    }
}

private class Edge(val handle: TrimHandle, @param:DrawableRes val icon: Int, val valueMs: Long)

@Composable
private fun handleName(handle: TrimHandle): String = when (handle) {
    TrimHandle.Start -> stringResource(R.string.trim_start)
    TrimHandle.End -> stringResource(R.string.trim_end)
    is TrimHandle.CutStart -> stringResource(R.string.trim_cut_start, handle.index + 1)
    is TrimHandle.CutEnd -> stringResource(R.string.trim_cut_end, handle.index + 1)
}

/** The open field's text lives here, not in the view model, and is applied on Done or focus loss. */
@Composable
@Suppress("LongParameterList")
private fun EdgeCard(
    @DrawableRes icon: Int,
    label: String,
    valueMs: Long,
    selected: Boolean,
    onSelect: (() -> Unit)?,
    onCommit: ((Long) -> Unit)?,
    onNudge: ((Long) -> Unit)?,
    onToPlayhead: (() -> Unit)?,
    showsPlayheadAction: Boolean = true,
) {
    var editing by remember { mutableStateOf(false) }
    val typeLabel = stringResource(R.string.trim_type_time)
    val colors = MaterialTheme.colorScheme
    val container = if (selected) colors.primaryContainer else colors.surfaceContainer
    val content = if (selected) colors.onPrimaryContainer else colors.onSurface
    val muted = content.copy(alpha = LABEL_ALPHA)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(container)
            .then(if (onSelect != null) Modifier.clickable(onClick = onSelect) else Modifier)
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(modifier = Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(lucide(icon), contentDescription = null, tint = muted, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
            Spacer(modifier = Modifier.weight(1f))
            if (showsPlayheadAction) {
                PlayheadChip(enabled = onToPlayhead != null, color = content, onClick = onToPlayhead)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(KitsuRadius.M))
                    .then(
                        if (onCommit != null) {
                            Modifier.clickable(onClickLabel = typeLabel) {
                                onSelect?.invoke()
                                editing = true
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(vertical = 4.dp),
            ) {
                if (editing && onCommit != null) {
                    TimeField(
                        initialMs = valueMs,
                        color = content,
                        onDone = { typed ->
                            typed?.let(onCommit)
                            editing = false
                        },
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            valueMs.trimTime(),
                            style = MaterialTheme.typography.titleLarge,
                            color = content,
                            maxLines = 1,
                        )
                        if (onCommit != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                lucide(Lucide.drawable.lucide_ic_pencil),
                                contentDescription = null,
                                tint = muted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            if (onNudge != null) StepButtons(selected = selected, onNudge = onNudge)
        }
    }
}

/** The edge jumps to the preview position; greyed while there is none. */
@Composable
private fun PlayheadChip(enabled: Boolean, color: Color, onClick: (() -> Unit)?) {
    val tint = if (enabled) color else color.copy(alpha = DISABLED_ALPHA)
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(enabled = enabled && onClick != null, role = Role.Button) { onClick?.invoke() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            lucide(Lucide.drawable.lucide_ic_locate_fixed),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.trim_to_playhead), style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@Composable
private fun TimeField(initialMs: Long, color: Color, onDone: (Long?) -> Unit) {
    val initial = initialMs.trimTime()
    var text by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val finish by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.titleLarge.copy(color = color),
        cursorBrush = SolidColor(color),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish(parseTrimTime(text.text)) }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { state ->
                if (focused && !state.isFocused) finish(parseTrimTime(text.text))
                focused = state.isFocused
            },
    )
}

/** The unit appears only in the screen-reader label. */
@Composable
private fun StepButtons(selected: Boolean, onNudge: (Long) -> Unit) {
    val seconds = stringResource(R.string.unit_sec)
    val colors = MaterialTheme.colorScheme
    val stepColor = if (selected) {
        colors.surface.copy(alpha = STEP_ON_SELECTED_ALPHA)
    } else {
        colors.surfaceContainerHighest
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STEPS_MS.forEach { delta ->
            val label = stepLabel(delta)
            StepButton(
                label = label,
                description = "$label $seconds",
                color = stepColor,
                textColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                onStep = { onNudge(delta) },
            )
        }
    }
}

/** A tap steps once; a hold repeats with increasing speed. The release that ends a hold is not another step. */
@Composable
private fun StepButton(label: String, description: String, color: Color, textColor: Color, onStep: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    val step by rememberUpdatedState(onStep)
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(REPEAT_DELAY_MS)
        var interval = REPEAT_START_MS
        while (true) {
            step()
            repeated = true
            delay(interval)
            interval = (interval * REPEAT_ACCELERATION).toLong().coerceAtLeast(REPEAT_FASTEST_MS)
        }
    }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(STEP_SIZE)
            .clip(CircleShape)
            .background(color)
            .clickable(interactionSource = interactions, indication = ripple(), onClickLabel = description) {
                if (!repeated) step()
                repeated = false
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun CutChips(state: TrimEditorState, onSelect: (TrimHandle) -> Unit, onRemove: (Int) -> Unit) {
    if (state.cuts.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.cuts.forEachIndexed { index, cut ->
            val selected = state.selected == TrimHandle.CutStart(index) ||
                state.selected == TrimHandle.CutEnd(index)
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) colors.primaryContainer else colors.surfaceContainer)
                    .clickable { onSelect(TrimHandle.CutStart(index)) }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_scissors),
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.trim_cut_item, cut.first.trimTime(), cut.last.trimTime()),
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(onClick = { onRemove(index) }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = stringResource(R.string.trim_remove_cut),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Pieces writes every stretch between the cuts as its own file. A format that only re-encodes cannot replace. */
@Composable
private fun OutputChoice(state: TrimEditorState, libraryMinMs: Long, onModeChange: (TrimMode) -> Unit) {
    val modes = buildList {
        if (state.lossless) add(TrimMode.REPLACE)
        add(TrimMode.COPY)
        if (state.cuts.isNotEmpty()) add(TrimMode.SPLIT)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (modes.size > 1) {
            SlidingSegmentedControl(
                options = modes.map { stringResource(it.labelRes) },
                icons = modes.map { lucide(it.iconRes) },
                selectedIndex = modes.indexOf(state.mode).coerceAtLeast(0),
                onSelect = { onModeChange(modes[it]) },
            )
        }
        // Only a re-encode needs saying: it changes the format and rules out replacing the file.
        if (!state.lossless) {
            Text(
                text = stringResource(R.string.trim_reencode_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        val shortFiles = state.filesShorterThan(libraryMinMs)
        if (shortFiles > 0) {
            val seconds = (libraryMinMs / MILLIS_PER_SECOND).toInt()
            Text(
                text = when (state.mode) {
                    TrimMode.REPLACE -> stringResource(R.string.trim_replace_below_minimum, seconds)
                    TrimMode.COPY -> stringResource(R.string.trim_copy_below_minimum, seconds)
                    TrimMode.SPLIT ->
                        pluralStringResource(R.plurals.trim_split_below_minimum, shortFiles, shortFiles, seconds)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private val TrimMode.labelRes: Int
    get() = when (this) {
        TrimMode.REPLACE -> R.string.trim_mode_replace
        TrimMode.COPY -> R.string.trim_mode_copy
        TrimMode.SPLIT -> R.string.trim_mode_split
    }

private val TrimMode.iconRes: Int
    get() = when (this) {
        TrimMode.REPLACE -> Lucide.drawable.lucide_ic_replace
        TrimMode.COPY -> Lucide.drawable.lucide_ic_copy_plus
        TrimMode.SPLIT -> Lucide.drawable.lucide_ic_split
    }

/** Plays every join in turn; joins exist only once there are cuts. */
@Composable
private fun ToolPill(@DrawableRes icon: Int, @StringRes text: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            lucide(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(text), style = MaterialTheme.typography.labelLarge)
    }
}

@StringRes
private fun failureText(reason: TrimFailure): Int = when (reason) {
    TrimFailure.NOT_FOUND -> R.string.trim_failed_not_found
    TrimFailure.NOTHING_LEFT -> R.string.trim_failed_nothing
    TrimFailure.UNSUPPORTED, TrimFailure.REPLACE_NEEDS_LOSSLESS -> R.string.trim_failed_unsupported
    TrimFailure.WRITE_FAILED -> R.string.trim_failed_write
    TrimFailure.TAGS_NOT_COPIED -> R.string.trim_failed_tags
    TrimFailure.SOURCE_CHANGED -> R.string.trim_failed_changed
}

private const val EDITOR_KEY = "trim-editor"
private const val WIDE_WAVE_SHARE = 0.58f
private val BUTTON_HEIGHT = 52.dp
private val PLAY_BUTTON_SIZE = 48.dp
private val STEP_SIZE = 42.dp
private const val STEP_ON_SELECTED_ALPHA = 0.6f
private const val SEEK_STEP_MS = 5_000L
private val SEEK_BUTTON_SIZE = 40.dp
private const val DISABLED_ALPHA = 0.38f
private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_START_MS = 160L
private const val REPEAT_FASTEST_MS = 40L
private const val REPEAT_ACCELERATION = 0.85
private const val MIN_LEVEL = 0.04f
private const val BAR_FILL = 0.6f
private const val BAR_HEIGHT_SHARE = 0.8f
private const val DIMMED_ALPHA = 0.3f
private const val CUT_FILL_ALPHA = 0.12f
private const val LABEL_ALPHA = 0.7f
private val STEPS_MS = listOf(-1_000L, -100L, 100L, 1_000L)
private const val MILLIS_PER_SECOND = 1_000.0

private fun stepLabel(deltaMs: Long): String {
    val seconds = abs(deltaMs) / MILLIS_PER_SECOND
    val number = if (seconds % 1.0 == 0.0) seconds.toLong().toString() else "%.1f".format(seconds)
    return (if (deltaMs < 0) "−" else "+") + number
}
