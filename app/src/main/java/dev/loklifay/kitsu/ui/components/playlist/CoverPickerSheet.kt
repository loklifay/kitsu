package dev.loklifay.kitsu.ui.components.playlist

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** The cover in use leads the grid. The service centre-crops picked images. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CoverPickerSheet(
    trackArtworkUris: List<String>,
    currentCoverUri: String?,
    onSelectFromTrackArt: (String) -> Unit,
    onSelectFromGallery: (Uri) -> Unit,
    onGenerateMosaic: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onSelectFromGallery(uri)
            onDismiss()
        }
    }
    val closing: (() -> Unit) -> () -> Unit = { action ->
        {
            action()
            onDismiss()
        }
    }

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.cover_picker_title))

            ActionGroup {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_image),
                    label = stringResource(R.string.cover_from_gallery),
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_layout_grid),
                    label = stringResource(R.string.cover_auto_mosaic),
                    subtitle = stringResource(R.string.cover_auto_mosaic_desc),
                    onClick = closing(onGenerateMosaic),
                )
                if (currentCoverUri != null) {
                    ActionRow(
                        icon = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                        label = stringResource(R.string.cover_reset),
                        subtitle = stringResource(R.string.cover_reset_desc),
                        onClick = closing(onReset),
                    )
                }
            }

            val choices = trackArtworkUris.distinct().take(TRACK_ART_LIMIT)
            if (currentCoverUri != null || choices.isNotEmpty()) {
                GroupLabel(stringResource(R.string.cover_from_tracks))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                    verticalArrangement = Arrangement.spacedBy(TILE_GAP),
                    maxItemsInEachRow = TILES_PER_ROW,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    currentCoverUri?.let { uri ->
                        CoverTile(uri = uri, current = true, onClick = onDismiss, modifier = Modifier.weight(1f))
                    }
                    choices.forEach { uri ->
                        CoverTile(
                            uri = uri,
                            current = false,
                            onClick = closing { onSelectFromTrackArt(uri) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Keeps the last row's tiles the same size as the full rows.
                    val filled = choices.size + if (currentCoverUri != null) 1 else 0
                    repeat((TILES_PER_ROW - filled % TILES_PER_ROW) % TILES_PER_ROW) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverTile(uri: String, current: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(KitsuRadius.M)
    val description = stringResource(if (current) R.string.cover_current else R.string.cover_from_tracks)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(if (current) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { selected = current },
    ) {
        AsyncImage(
            model = uri,
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (current) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private const val TRACK_ART_LIMIT = 20
private const val TILES_PER_ROW = 4
private val TILE_GAP = 8.dp
