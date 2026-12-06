package dev.loklifay.kitsu.ui.screens.lyrics

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.domain.service.LyricsSearchResult
import dev.loklifay.kitsu.ui.DarkBackdropSystemBars
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.MiniSeekBar
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.components.common.rememberUnsavedChangesGuard
import dev.loklifay.kitsu.ui.screens.player.components.PlayerBackground
import dev.loklifay.kitsu.ui.screens.player.components.ambientBackgroundStill
import dev.loklifay.kitsu.ui.screens.player.components.drawsAmbientBackground
import dev.loklifay.kitsu.ui.screens.player.components.hazeStyle
import dev.loklifay.kitsu.ui.screens.player.components.playerAccent
import dev.loklifay.kitsu.ui.screens.player.components.rememberBassLevel
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.LocalDarkColorScheme
import dev.loklifay.kitsu.ui.viewmodels.LyricsEditState
import dev.loklifay.kitsu.ui.viewmodels.LyricsViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.durationDeltaSeconds
import dev.loklifay.kitsu.ui.viewmodels.sharedLyricsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlin.math.abs

/** Lyrics editing (typed, tap-synced, picked from LRCLIB); returns to the player's panel on save or cancel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsScreen(
    onNavigateBack: () -> Unit = {},
    lyricsViewModel: LyricsViewModel = sharedLyricsViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val appearance by settingsViewModel.appearancePreferences.collectAsStateWithLifecycle()
    val effectivePerformance by settingsViewModel.effectivePerformance.collectAsStateWithLifecycle()
    val artworkColors by playerViewModel.artworkColors.collectAsStateWithLifecycle()
    val lyricsLines by lyricsViewModel.lyricsLines.collectAsStateWithLifecycle()
    val editState by lyricsViewModel.editState.collectAsStateWithLifecycle()
    val shownTrack by lyricsViewModel.shownTrack.collectAsStateWithLifecycle()
    // The editor stays on the track it was opened for when playback moves on.
    val editedTrack = shownTrack ?: uiState.currentTrack
    val ambient = appearance.drawsAmbientBackground
    val accentColor = artworkColors.playerAccent(MaterialTheme.colorScheme.primary)
    val leave by rememberUpdatedState(onNavigateBack)

    LyricsEvents(events = lyricsViewModel.events, onUndo = lyricsViewModel::restore)

    // Every way out (save, cancel, last sync tap, picked result) ends the editor's mode;
    // this is the only place that then leaves, so the route is popped once.
    LaunchedEffect(editState.isOpen) {
        if (!editState.isOpen) leave()
    }

    BackHandler(onBack = lyricsViewModel::closeEditor)
    val requestBack = rememberUnsavedChangesGuard(
        hasChanges = lyricsViewModel.hasUnsavedChanges,
        onLeave = lyricsViewModel::closeEditor,
        onSave = if (editState.isEditing) lyricsViewModel::saveEditedLyrics else null,
    )

    LyricsBackdrop(
        ambient = ambient,
        artworkUri = editedTrack?.artworkUri,
        artworkColors = artworkColors,
        isPlaying = uiState.isPlaying,
        appearance = appearance,
        energySaving = effectivePerformance.isEnergySaving,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Sideways, the camera cutout and a three-button bar sit at the ends of the screen.
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
        ) {
            TopAppBar(
                colors = if (ambient) {
                    TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                } else {
                    TopAppBarDefaults.topAppBarColors()
                },
                title = {
                    AppBarTitle(
                        title = stringResource(editorTitle(editState)),
                        subtitle = editedTrack?.title ?: "—",
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestBack) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    editState.isSearchOpen -> {
                        val results by lyricsViewModel.searchResults.collectAsStateWithLifecycle()
                        val isSearching by lyricsViewModel.isSearching.collectAsStateWithLifecycle()
                        val searchFailed by lyricsViewModel.searchFailed.collectAsStateWithLifecycle()
                        val applying by lyricsViewModel.isLoading.collectAsStateWithLifecycle()
                        LyricsSearchPanel(
                            query = lyricsViewModel.searchQuery,
                            onQueryChange = { lyricsViewModel.searchQuery = it },
                            onSearch = lyricsViewModel::performSearch,
                            results = results,
                            busy = isSearching || applying,
                            searchFailed = searchFailed,
                            trackDurationMs = lyricsViewModel.trackDurationMs,
                            previewLines = lyricsViewModel::previewLines,
                            onApply = lyricsViewModel::selectSearchResult,
                            accentColor = accentColor,
                        )
                    }

                    editState.isEditing -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .imePadding()
                            .padding(16.dp),
                    ) {
                        KitsuTextField(
                            value = lyricsViewModel.editText,
                            onValueChange = { lyricsViewModel.editText = it },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            label = stringResource(R.string.lyrics_input_hint),
                            singleLine = false,
                            minLines = 10,
                        )
                        Text(
                            text = stringResource(R.string.lyrics_translation_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        DialogActionRow(
                            confirm = DialogAction(
                                label = stringResource(R.string.action_save),
                                icon = Lucide.drawable.lucide_ic_save,
                                onClick = lyricsViewModel::saveEditedLyrics,
                            ),
                            dismiss = DialogAction(
                                label = stringResource(R.string.action_cancel),
                                onClick = requestBack,
                            ),
                        )
                    }

                    editState.isSyncing -> {
                        val progress by lyricsViewModel.sync.progress.collectAsStateWithLifecycle()
                        val syncedTrackQueueIndex by lyricsViewModel.syncedTrackQueueIndex
                            .collectAsStateWithLifecycle()
                        val canReturn = syncedTrackQueueIndex != null
                        LyricsSyncDisplay(
                            lines = lyricsLines,
                            progress = progress,
                            frozen = uiState.currentTrack?.id != editedTrack?.id,
                            accentColor = accentColor,
                            onReturn = if (canReturn) lyricsViewModel::returnToSyncedTrack else null,
                            onTap = lyricsViewModel.sync::tap,
                            onPick = lyricsViewModel.sync::pick,
                            onLineBack = lyricsViewModel.sync::lineBack,
                            onRewind = lyricsViewModel.sync::rewind,
                            onFinish = lyricsViewModel.sync::finishEarly,
                        )
                    }
                }
            }

            if (!editState.isEditing) {
                LyricsBottomControls(
                    positionMs = playerViewModel.positionMs,
                    durationMs = uiState.durationMs,
                    isPlaying = uiState.isPlaying,
                    accentColor = accentColor,
                    onSeek = playerViewModel::seekTo,
                    onPlayPause = playerViewModel::playPause,
                    onPrevious = playerViewModel::seekToPrevious,
                    onNext = playerViewModel::seekToNext,
                )
            }
        }
    }
}

private fun editorTitle(state: LyricsEditState): Int = when {
    state.isSyncing -> R.string.lyrics_sync
    state.isSearchOpen -> R.string.lyrics_search_online
    else -> R.string.lyrics_edit
}

/** With the ambient background on, the dark scheme sits on the player's haze. */
@Composable
private fun LyricsBackdrop(
    ambient: Boolean,
    artworkUri: String?,
    artworkColors: ArtworkColors,
    isPlaying: Boolean,
    appearance: AppearancePreferences,
    energySaving: Boolean,
    content: @Composable () -> Unit,
) {
    if (!ambient) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
        return
    }
    DarkBackdropSystemBars()
    val darkScheme = LocalDarkColorScheme.current
    Box(modifier = Modifier.fillMaxSize()) {
        PlayerBackground(
            artworkUri = artworkUri,
            artworkColors = artworkColors,
            brightness = appearance.playerBrightness,
            haze = appearance.hazeStyle,
            isPlaying = isPlaying,
            stillAmbient = ambientBackgroundStill(energySaving),
            bassLevel = rememberBassLevel(appearance.playerBackgroundReactive),
            ambientPace = appearance.playerBackgroundSpeed / 100f,
        )
        MaterialTheme(colorScheme = darkScheme) {
            CompositionLocalProvider(LocalContentColor provides darkScheme.onSurface, content = content)
        }
    }
}

@Composable
private fun LyricsSearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    results: List<LyricsSearchResult>,
    busy: Boolean,
    searchFailed: Boolean,
    trackDurationMs: Long,
    previewLines: (LyricsSearchResult) -> List<String>,
    onApply: (LyricsSearchResult) -> Unit,
    accentColor: Color,
) {
    var expandedId by remember { mutableStateOf<Long?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
    ) {
        KitsuTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.lyrics_search_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailingIcon = {
                IconButton(onClick = onSearch) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_search),
                        contentDescription = stringResource(R.string.action_search),
                    )
                }
            },
        )

        Spacer(modifier = Modifier.height(12.dp))

        when {
            busy -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = accentColor)
            }

            searchFailed -> Text(
                text = stringResource(R.string.lyrics_search_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
            )

            results.isEmpty() && query.isNotEmpty() -> NoResultsState(query = query)

            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.navigationBarsPadding(),
            ) {
                items(items = results, key = { it.id }) { result ->
                    LyricsSearchResultItem(
                        result = result,
                        trackDurationMs = trackDurationMs,
                        preview = remember(result.id) { previewLines(result) },
                        expanded = expandedId == result.id,
                        accentColor = accentColor,
                        onToggle = { expandedId = if (expandedId == result.id) null else result.id },
                        onApply = { onApply(result) },
                    )
                }
            }
        }
    }
}

/** A tap opens the upload's preview: its length against the file's, and its first lines. */
@Composable
private fun LyricsSearchResultItem(
    result: LyricsSearchResult,
    trackDurationMs: Long,
    preview: List<String>,
    expanded: Boolean,
    accentColor: Color,
    onToggle: () -> Unit,
    onApply: () -> Unit,
) {
    val synced = result.syncedLyrics != null
    val delta = durationDeltaSeconds(result.duration, trackDurationMs)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.L))
            .background(if (expanded) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = lucide(
                    if (synced) Lucide.drawable.lucide_ic_timer else Lucide.drawable.lucide_ic_scroll_text,
                ),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (synced) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.trackName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = result.artistName + (result.albumName?.let { " — $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (synced) {
                Text(
                    text = stringResource(R.string.lyrics_synced),
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                delta?.let { DurationDelta(it, synced) }
                preview.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                DialogActionRow(
                    confirm = DialogAction(
                        label = stringResource(R.string.lyrics_apply),
                        icon = Lucide.drawable.lucide_ic_check,
                        onClick = onApply,
                    ),
                    dismiss = null,
                )
            }
        }
    }
}

@Composable
private fun DurationDelta(deltaSeconds: Int, synced: Boolean) {
    val close = abs(deltaSeconds) <= SYNCED_MATCH_SECONDS
    Text(
        text = when {
            deltaSeconds == 0 -> stringResource(R.string.lyrics_length_matches)
            deltaSeconds > 0 -> stringResource(R.string.lyrics_length_longer, deltaSeconds)
            else -> stringResource(R.string.lyrics_length_shorter, -deltaSeconds)
        },
        style = MaterialTheme.typography.labelMedium,
        color = if (close || !synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun LyricsBottomControls(
    positionMs: kotlinx.coroutines.flow.StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val position = positionMs.collectAsStateWithLifecycle()
    // The route is edge-to-edge, so the controls add the bottom inset.
    Column(modifier = Modifier.navigationBarsPadding()) {
        MiniSeekBar(
            positionMs = { position.value },
            durationMs = durationMs,
            onSeek = onSeek,
            activeColor = accentColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(onClick = onPrevious, size = SKIP_SIZE) {
                Icon(
                    imageVector = lucideFilled(Lucide.drawable.lucide_ic_skip_back),
                    contentDescription = stringResource(R.string.player_previous),
                    modifier = Modifier.size(SKIP_SIZE),
                )
            }
            ControlButton(onClick = onPlayPause, size = PLAY_SIZE) {
                Icon(
                    imageVector = lucideFilled(
                        if (isPlaying) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play,
                    ),
                    contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    modifier = Modifier.size(PLAY_SIZE),
                )
            }
            ControlButton(onClick = onNext, size = SKIP_SIZE) {
                Icon(
                    imageVector = lucideFilled(Lucide.drawable.lucide_ic_skip_forward),
                    contentDescription = stringResource(R.string.player_next),
                    modifier = Modifier.size(SKIP_SIZE),
                )
            }
        }
    }
}

/** An upload's timing fits only within this many seconds of the file's length, as LRCLIB's own matching does. */
private const val SYNCED_MATCH_SECONDS = 3
private val SKIP_SIZE = 28.dp
private val PLAY_SIZE = 40.dp
