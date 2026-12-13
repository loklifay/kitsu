package dev.loklifay.kitsu.ui.screens.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberUnsavedChangesGuard
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistIconPicker
import dev.loklifay.kitsu.ui.screens.playlists.components.SmartRulesEditor
import dev.loklifay.kitsu.ui.screens.playlists.components.playlistGradient
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.SmartPlaylistEditorViewModel
import dev.loklifay.kitsu.util.formatDuration

/** [playlistId] is 0 when creating a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPlaylistEditorScreen(
    playlistId: Long,
    onNavigateBack: () -> Unit = {},
    onSave: (Long) -> Unit = {},
    viewModel: SmartPlaylistEditorViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }

    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val rulesUnreadable by viewModel.rulesUnreadable.collectAsStateWithLifecycle()
    // Typed text stays local: a round trip through the ViewModel's flow drops fast keystrokes.
    var name by rememberSaveable(loaded) { mutableStateOf(viewModel.name.value) }
    val ruleGroup by viewModel.ruleGroup.collectAsStateWithLifecycle()
    val icon by viewModel.icon.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val genres by viewModel.genreSuggestions.collectAsStateWithLifecycle()
    val hasChanges by viewModel.hasChanges.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()

    val canSave = !rulesUnreadable && name.isNotBlank() && ruleGroup.tree.children.isNotEmpty()
    val save = { viewModel.save(playlistId, onSave) }
    val leave = rememberUnsavedChangesGuard(
        hasChanges = hasChanges,
        onLeave = onNavigateBack,
        onSave = save.takeIf { canSave },
    )

    val removedMessage = stringResource(R.string.smart_rule_removed)
    val undoLabel = stringResource(R.string.action_undo)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (playlistId > 0) {
                            stringResource(R.string.smart_edit)
                        } else {
                            stringResource(R.string.smart_new)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = save, enabled = canSave && !saving) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "header") {
                Surface(
                    shape = RoundedCornerShape(KitsuRadius.XXL),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(KitsuRadius.L))
                                    .background(playlistGradient(name)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    lucide(icon.drawable),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = ICON_ALPHA),
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            KitsuTextField(
                                value = name,
                                onValueChange = {
                                    name = it
                                    viewModel.setName(it)
                                },
                                label = stringResource(R.string.playlist_name),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        PlaylistIconPicker(selected = icon, onSelect = viewModel::setIcon)
                    }
                }
            }

            if (rulesUnreadable) {
                item(key = "unreadable") {
                    Text(
                        text = stringResource(R.string.smart_rules_unreadable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            item(key = "rules") {
                SmartRulesEditor(
                    ruleGroup = ruleGroup,
                    onRuleGroupChange = viewModel::updateRules,
                    genreSuggestions = genres,
                    onRemove = { path ->
                        viewModel.removeNode(path)?.let { node ->
                            ToastManager.undoable(removedMessage, undoLabel) { viewModel.restoreNode(path, node) }
                        }
                    },
                    onTick = viewModel::tick,
                )
            }

            item(key = "preview") {
                PreviewSection(
                    loading = preview.loading,
                    hasRules = ruleGroup.tree.children.isNotEmpty(),
                    totalCount = preview.totalCount,
                    sample = preview.sample,
                )
            }
        }
    }
}

@Composable
private fun PreviewSection(loading: Boolean, hasRules: Boolean, totalCount: Int, sample: List<Track>) {
    Column {
        Row(
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (hasRules) {
                    pluralStringResource(R.plurals.smart_preview_found, totalCount, totalCount)
                } else {
                    stringResource(R.string.smart_preview_no_rules)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            }
        }
        if (hasRules && sample.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(KitsuRadius.XXL),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    sample.forEach { track -> PreviewTrackRow(track) }
                }
            }
        }
    }
}

@Composable
private fun PreviewTrackRow(track: Track) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(KitsuRadius.S))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (track.artworkUri != null) {
                AsyncImage(
                    model = track.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_music),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artistLabel(track.artist),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = track.duration.formatDuration(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val ICON_ALPHA = 0.9f
