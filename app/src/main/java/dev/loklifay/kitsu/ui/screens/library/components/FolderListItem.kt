package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.pinnedLine

/**
 * A folder row. In the flat list [subtitle] is left to say the count and the path, and [coverUris] is
 * the folder's first cover; in the tree they say what the whole branch holds and show its covers.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderListItem(
    folder: Folder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: () -> Unit = {},
    onMoreClick: (() -> Unit)? = null,
    subtitle: String? = null,
    coverUris: List<String> = emptyList(),
    titleHighlight: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = stringResource(R.string.action_open),
                onLongClickLabel = stringResource(R.string.action_more),
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 16.dp, end = if (onMoreClick != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderCover(coverUris, size = 48.dp, hidden = folder.isHidden)

        Spacer(modifier = Modifier.width(12.dp))

        val titleStyle = MaterialTheme.typography.bodyLarge
        val subtitleStyle = MaterialTheme.typography.bodySmall
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = matchedText(folder.name, titleHighlight),
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pinnedLine(titleStyle),
            )
            val tracks = pluralStringResource(R.plurals.tracks_count, folder.trackCount, folder.trackCount)
            Text(
                text = subtitle ?: "$tracks • ${folder.path}",
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pinnedLine(subtitleStyle),
            )
        }

        if (onMoreClick != null) {
            IconButton(onClick = onMoreClick) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                    contentDescription = stringResource(R.string.action_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * A folder's face: its covers as a 2×2 mosaic (one cover fills it), or the folder glyph when the
 * branch has none. [hidden] dims it, since a hidden folder stays reachable from its menu.
 */
@Composable
fun FolderCover(coverUris: List<String>, size: Dp, modifier: Modifier = Modifier, hidden: Boolean = false) {
    val shape = RoundedCornerShape(size / 6)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        when {
            coverUris.isEmpty() -> Icon(
                imageVector = lucide(
                    if (hidden) Lucide.drawable.lucide_ic_folder_x else Lucide.drawable.lucide_ic_folder,
                ),
                contentDescription = null,
                tint = if (hidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size / 2),
            )

            coverUris.size == 1 -> AsyncImage(
                model = coverUris.first(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            else -> Column {
                // Two or three covers repeat to fill the grid.
                val cells = List(MOSAIC_CELLS) { coverUris[it % coverUris.size] }
                cells.chunked(2).forEach { row ->
                    Row(modifier = Modifier.weight(1f)) {
                        row.forEach { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MOSAIC_CELLS = 4
