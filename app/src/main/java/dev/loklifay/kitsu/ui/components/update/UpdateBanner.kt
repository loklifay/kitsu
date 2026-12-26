package dev.loklifay.kitsu.ui.components.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.AppRelease
import dev.loklifay.kitsu.domain.service.update.UpdateStage
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.AppUpdateViewModel
import kotlin.math.roundToInt

@Composable
fun UpdateBanner(modifier: Modifier = Modifier, viewModel: AppUpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val offered = state.release?.takeIf { viewModel.isSupported && !state.dismissed }
    // Holds the last release for the exit animation.
    var shown by remember { mutableStateOf(offered) }
    if (offered != null) shown = offered

    val motion = currentMotion()
    AnimatedVisibility(
        visible = offered != null,
        enter = motion.enter(expandVertically(tween(BANNER_MS)) + fadeIn(tween(BANNER_MS))),
        exit = motion.exit(shrinkVertically(tween(BANNER_MS)) + fadeOut(tween(BANNER_MS))),
        modifier = modifier,
    ) {
        shown?.let { release ->
            UpdatePlate(
                release = release,
                stage = state.stage,
                onClick = {
                    if (state.stage == UpdateStage.Downloaded) viewModel.install() else sheetOpen = true
                },
                onClose = {
                    if (state.stage is UpdateStage.Downloading) viewModel.cancelDownload() else viewModel.dismiss()
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
    if (sheetOpen) UpdateSheet(onDismiss = { sheetOpen = false })
}

@Composable
internal fun UpdatePlate(
    release: AppRelease,
    stage: UpdateStage,
    onClick: (() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fillColor = MaterialTheme.colorScheme.primary.copy(alpha = FILL_ALPHA)
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .drawBehind {
                    val filled = size.copy(width = size.width * stage.fraction)
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - filled.width else 0f
                    drawRect(fillColor, topLeft = Offset(left, 0f), size = filled)
                }
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .heightIn(min = 64.dp)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(
                    if (stage == UpdateStage.Downloaded) {
                        Lucide.drawable.lucide_ic_package_check
                    } else {
                        Lucide.drawable.lucide_ic_download
                    },
                ),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plateTitle(release, stage),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = plateSubtitle(release, stage),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(
                        if (stage is UpdateStage.Downloading) {
                            R.string.update_cancel_download
                        } else {
                            R.string.action_later
                        },
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun plateTitle(release: AppRelease, stage: UpdateStage): String = when (stage) {
    UpdateStage.Available -> stringResource(R.string.update_found, release.versionName)
    is UpdateStage.Downloading -> stringResource(R.string.update_downloading, (stage.fraction * PERCENT).roundToInt())
    UpdateStage.Downloaded -> stringResource(R.string.update_downloaded)
}

@Composable
private fun plateSubtitle(release: AppRelease, stage: UpdateStage): String {
    val facts = rememberFileFacts()
    return when (stage) {
        UpdateStage.Available -> stringResource(R.string.update_tap_to_view)

        is UpdateStage.Downloading -> stringResource(
            R.string.update_progress,
            facts.fileSize((release.sizeBytes * stage.fraction).toLong()),
            facts.fileSize(release.sizeBytes),
        )

        UpdateStage.Downloaded -> stringResource(R.string.update_tap_to_install)
    }
}

private val UpdateStage.fraction: Float
    get() = when (this) {
        UpdateStage.Available -> 0f
        is UpdateStage.Downloading -> fraction
        UpdateStage.Downloaded -> 1f
    }

private const val PERCENT = 100
private const val FILL_ALPHA = 0.24f
private const val BANNER_MS = 220
