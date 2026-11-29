package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.LocalTrackCoverSize
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/**
 * A grey track row: a page that has not loaded yet, or a screen whose subject is still on its way.
 * As tall as a [TrackListItem], so a row arriving in its place moves nothing below it.
 */
@Composable
fun TrackRowPlaceholder(modifier: Modifier = Modifier) {
    val coverSize = LocalTrackCoverSize.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = ROW_CONTENT_MIN_HEIGHT)
            .clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(coverSize)
                .clip(RoundedCornerShape(KitsuRadius.S))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PlaceholderLine(TITLE_SHARE, 14.dp)
            PlaceholderLine(SUBTITLE_SHARE, 10.dp)
        }
    }
}

@Composable
private fun PlaceholderLine(share: Float, height: Dp) {
    Box(
        Modifier
            .fillMaxWidth(share)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

private const val TITLE_SHARE = 0.6f
private const val SUBTITLE_SHARE = 0.4f

/** The row's "more" button, which sets its height whenever the cover is smaller. */
private val ROW_CONTENT_MIN_HEIGHT = 48.dp
