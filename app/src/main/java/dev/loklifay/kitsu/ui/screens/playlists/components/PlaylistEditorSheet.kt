package dev.loklifay.kitsu.ui.screens.playlists.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** Create/edit sheet for a regular playlist; [onOpenCoverPicker] matters only while editing. */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistEditorSheet(
    title: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String?, coverSource: Uri?, icon: String) -> Unit,
    existing: Playlist? = null,
    onOpenCoverPicker: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var showDescription by remember { mutableStateOf(!existing?.description.isNullOrBlank()) }
    var pickedCover by remember { mutableStateOf<Uri?>(null) }
    var icon by remember { mutableStateOf(CollectionIcon.forPlaylist(existing?.icon.orEmpty(), isSmart = false)) }
    val focusRequester = remember { FocusRequester() }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedCover = uri
    }

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            SheetTitle(title)

            Spacer(modifier = Modifier.height(20.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverTile(
                    coverUri = pickedCover?.toString() ?: existing?.coverUri,
                    seed = name.ifBlank { existing?.name.orEmpty() },
                    onClick = {
                        if (onOpenCoverPicker != null) {
                            onOpenCoverPicker()
                        } else {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                    },
                )

                Spacer(modifier = Modifier.size(16.dp))

                KitsuTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.playlist_name),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                )
                // Inside the sheet's own composition: the field is attached by the time this runs.
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedVisibility(visible = showDescription) {
                KitsuTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.playlist_description),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!showDescription) {
                TextButton(onClick = { showDescription = true }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_notebook_text),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.playlist_add_description))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            PlaylistIconPicker(selected = icon, onSelect = { icon = it })

            Spacer(modifier = Modifier.height(20.dp))

            DialogActionRow(
                confirm = DialogAction(label = confirmText, enabled = name.isNotBlank()) {
                    onConfirm(name.trim(), description.trim().ifEmpty { null }, pickedCover, icon.key)
                },
                dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = onDismiss),
            )
        }
    }
}

@Composable
private fun CoverTile(coverUri: String?, seed: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(88.dp)
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(playlistGradient(seed))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUri != null) {
            AsyncImage(
                model = coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_image_plus),
            contentDescription = stringResource(R.string.cover_picker_title),
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(if (coverUri != null) 24.dp else 32.dp),
        )
    }
}
