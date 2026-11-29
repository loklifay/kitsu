package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.ui.components.common.lucide

/** Playlist artwork: the custom cover, else a mosaic of track artworks, else the icon on a name-derived gradient. */
@Composable
fun PlaylistCoverArt(
    playlist: Playlist,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    artworkUris: List<String> = emptyList(),
) {
    CoverBox(
        playlist = playlist,
        cornerRadius = cornerRadius,
        iconSize = size / 2.4f,
        artworkUris = artworkUris,
        modifier = modifier.size(size),
    )
}

/** Square cover that grows to the available width; used by the playlist grid. */
@Composable
fun PlaylistCoverArtFill(
    playlist: Playlist,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    artworkUris: List<String> = emptyList(),
) {
    CoverBox(
        playlist = playlist,
        cornerRadius = cornerRadius,
        iconSize = 56.dp,
        artworkUris = artworkUris,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
    )
}

@Composable
private fun CoverBox(
    playlist: Playlist,
    cornerRadius: Dp,
    iconSize: Dp,
    artworkUris: List<String>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(playlistGradient(playlist.name)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            playlist.coverUri != null -> AsyncImage(
                model = playlist.coverUri,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            artworkUris.isNotEmpty() -> ArtworkMosaic(artworkUris)

            else -> Icon(
                imageVector = lucide(CollectionIcon.forPlaylist(playlist.icon, playlist.isSmart).drawable),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/** 1 image fills the tile, 2 split it vertically, 3–4 form a quadrant grid. */
@Composable
private fun ArtworkMosaic(artworkUris: List<String>) {
    val tiles = artworkUris.take(MOSAIC_TILES)
    when (tiles.size) {
        1 -> MosaicTile(tiles[0], Modifier.fillMaxSize())

        2 -> Row(modifier = Modifier.fillMaxSize()) {
            tiles.forEach { uri -> MosaicTile(uri, Modifier.weight(1f).fillMaxHeight()) }
        }

        else -> Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Row(modifier = Modifier.weight(1f)) {
                MosaicTile(tiles.first(), Modifier.weight(1f).fillMaxHeight())
                MosaicTile(tiles[1], Modifier.weight(1f).fillMaxHeight())
            }
            Row(modifier = Modifier.weight(1f)) {
                MosaicTile(tiles[2], Modifier.weight(1f).fillMaxHeight())
                // Three artworks: the last cell stays translucent.
                val fourth = tiles.getOrNull(MOSAIC_TILES - 1)
                if (fourth != null) {
                    MosaicTile(fourth, Modifier.weight(1f).fillMaxHeight())
                } else {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun MosaicTile(uri: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
fun playlistGradient(seed: String): Brush {
    val scheme = MaterialTheme.colorScheme
    val palette = listOf(
        scheme.primary to scheme.tertiary,
        scheme.tertiary to scheme.secondary,
        scheme.secondary to scheme.primary,
        scheme.primary to scheme.secondary,
    )
    val (start, end) = palette[(seed.hashCode().mod(palette.size))]
    return Brush.linearGradient(listOf(start.copy(alpha = 0.85f), end.copy(alpha = 0.55f)))
}

private const val MOSAIC_TILES = 4
