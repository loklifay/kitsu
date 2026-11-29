package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/**
 * The head of an album, artist, folder or genre screen; [tint], the artwork's colour, fades into the screen.
 */
@Composable
fun CollectionHeader(
    title: String,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    playEnabled: Boolean,
    artwork: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onSubtitleClick: (() -> Unit)? = null,
    subtitleClickLabel: String? = null,
    facts: List<String> = emptyList(),
    tint: Color? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
    /** One more button beside play and shuffle: a playlist's "add tracks". */
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val wash = tint?.let {
        Modifier.background(Brush.verticalGradient(listOf(it.copy(alpha = TINT_ALPHA), Color.Transparent)))
    } ?: Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(wash)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        artwork()
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            val clickable = onSubtitleClick?.let {
                Modifier
                    .clip(RoundedCornerShape(KitsuRadius.S))
                    .clickable(onClickLabel = subtitleClickLabel, role = Role.Button, onClick = it)
            } ?: Modifier
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleSmall,
                color = if (onSubtitleClick != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = clickable.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (facts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                facts.forEach { FactPill(it) }
            }
        }
        extra()
        Spacer(modifier = Modifier.height(16.dp))
        if (trailingAction == null) {
            PlayShuffleButtons(onPlay = onPlay, onShuffle = onShuffle, enabled = playEnabled)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayShuffleButtons(onPlay = onPlay, onShuffle = onShuffle, enabled = playEnabled)
                trailingAction()
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private const val TINT_ALPHA = 0.35f

/** The picture at the head of a collection screen: an album's cover, a playlist's, a system playlist's tile. */
val COLLECTION_COVER_SIZE = 200.dp
