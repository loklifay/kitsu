package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.ui.components.common.lucide

/** A library-wide background pass: a tap starts it, a second tap while it runs stops it. */
@Composable
fun BackgroundPassTile(
    title: String,
    icon: ImageVector,
    subtitle: String,
    pass: LibraryPassProgress.State,
    onToggle: () -> Unit,
    canStart: Boolean = true,
) {
    val active = pass.running || canStart
    Column {
        SettingsTile(
            title = title,
            icon = icon,
            subtitle = subtitle,
            onClick = onToggle.takeIf { active },
            trailing = {
                if (active) {
                    Icon(
                        imageVector = lucide(
                            if (pass.running) Lucide.drawable.lucide_ic_x else Lucide.drawable.lucide_ic_play,
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
        AnimatedVisibility(visible = pass.running) {
            val progress by animateFloatAsState(
                targetValue = if (pass.total > 0) pass.done.toFloat() / pass.total else 0f,
                label = "background_pass",
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 56.dp, end = 16.dp, bottom = 12.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
            )
        }
    }
}
