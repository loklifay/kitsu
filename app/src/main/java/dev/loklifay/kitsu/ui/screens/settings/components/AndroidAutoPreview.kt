package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** Laid out as a head unit this wide and scaled down to the card, so the car's proportions hold. */
private val CAR_DESIGN_WIDTH = 720.dp
private const val CAR_ASPECT = 2.4f
private const val GRID_COLUMNS = 3
private const val SAMPLE_TRACKS = 3

// A head unit draws its own dark theme whatever the phone uses.
private val CAR_BACKGROUND = Color(0xFF0E0F12)
private val CAR_SURFACE = Color(0xFF24262C)
private val CAR_TEXT = Color.White
private val CAR_MUTED = Color(0x99FFFFFF)
private val CAR_FAINT = Color(0x33FFFFFF)

/** Widths of the stand-in title and artist lines of each sample track, as shares of the row. */
private val SAMPLE_LINE_SHARES = listOf(0.8f to 0.5f, 0.6f to 0.7f, 0.9f to 0.4f)

private data class RootTile(@param:DrawableRes val icon: Int, val label: String)

/** An illustrative picture of Kitsu on an Android Auto screen; nothing talks to a car. */
@Composable
fun AndroidAutoPreview(enabled: Boolean, showCovers: Boolean, modifier: Modifier = Modifier) {
    // The same sections, in the same order, as MediaBrowseTree's root.
    val tiles = listOf(
        RootTile(Lucide.drawable.lucide_ic_history, stringResource(R.string.playlist_recently_played)),
        RootTile(Lucide.drawable.lucide_ic_heart, stringResource(R.string.playlist_favorites)),
        RootTile(Lucide.drawable.lucide_ic_music, stringResource(R.string.tab_tracks)),
        RootTile(Lucide.drawable.lucide_ic_disc_3, stringResource(R.string.tab_albums)),
        RootTile(Lucide.drawable.lucide_ic_users, stringResource(R.string.tab_artists)),
        RootTile(Lucide.drawable.lucide_ic_list_music, stringResource(R.string.nav_playlists)),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(CAR_ASPECT)
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(CAR_BACKGROUND)
            .clearAndSetSemantics {},
    ) {
        Miniature(designWidth = CAR_DESIGN_WIDTH, modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                CarRail()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 8.dp, top = 20.dp, end = 24.dp, bottom = 20.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = CAR_TEXT,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AnimatedContent(
                        targetState = enabled,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        modifier = Modifier.weight(1f),
                        label = "car_library",
                    ) { shown ->
                        if (shown) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                RootGrid(tiles = tiles, modifier = Modifier.weight(1f))
                                TrackList(showCovers = showCovers, modifier = Modifier.width(240.dp))
                            }
                        } else {
                            HiddenLibrary(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CarRail() {
    Column(
        modifier = Modifier
            .width(80.dp)
            .fillMaxHeight()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf(
            Lucide.drawable.lucide_ic_navigation,
            Lucide.drawable.lucide_ic_music,
            Lucide.drawable.lucide_ic_phone,
        ).forEach { icon ->
            val active = icon == Lucide.drawable.lucide_ic_music
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = lucide(icon),
                    contentDescription = null,
                    tint = if (active) MaterialTheme.colorScheme.onPrimary else CAR_MUTED,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun RootGrid(tiles: List<RootTile>, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        tiles.chunked(GRID_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { tile ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(RoundedCornerShape(KitsuRadius.TILE))
                                .background(CAR_SURFACE),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = lucide(tile.icon),
                                contentDescription = null,
                                tint = CAR_TEXT,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tile.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CAR_TEXT,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackList(showCovers: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(SAMPLE_TRACKS) { index ->
            val (titleShare, artistShare) = SAMPLE_LINE_SHARES[index]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(KitsuRadius.M))
                    .background(CAR_SURFACE)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedVisibility(
                    visible = showCovers,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut(),
                ) {
                    Image(
                        painter = painterResource(R.drawable.preview_cover),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(44.dp)
                            .clip(RoundedCornerShape(KitsuRadius.S)),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(share = titleShare, color = CAR_MUTED)
                    SkeletonLine(share = artistShare, color = CAR_FAINT)
                }
            }
        }
    }
}

@Composable
private fun SkeletonLine(share: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth(share)
            .height(10.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun HiddenLibrary(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_eye_off),
            contentDescription = null,
            tint = CAR_MUTED,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.integrations_auto_preview_hidden),
            style = MaterialTheme.typography.titleMedium,
            color = CAR_MUTED,
            textAlign = TextAlign.Center,
        )
    }
}
