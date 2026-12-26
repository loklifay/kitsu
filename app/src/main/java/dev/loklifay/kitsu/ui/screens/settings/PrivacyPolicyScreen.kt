package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.theme.KitsuRadius

private data class PolicyPoint(@DrawableRes val icon: Int, @StringRes val title: Int, @StringRes val body: Int)

private val ON_DEVICE = listOf(
    PolicyPoint(
        Lucide.drawable.lucide_ic_library,
        R.string.privacy_point_library_title,
        R.string.privacy_point_library_body,
    ),
    PolicyPoint(
        Lucide.drawable.lucide_ic_archive,
        R.string.privacy_point_backup_title,
        R.string.privacy_point_backup_body,
    ),
)

private val ONLINE = listOf(
    PolicyPoint(
        Lucide.drawable.lucide_ic_image,
        R.string.privacy_point_artwork_title,
        R.string.privacy_point_artwork_body,
    ),
    PolicyPoint(
        Lucide.drawable.lucide_ic_mic_vocal,
        R.string.privacy_point_lyrics_title,
        R.string.privacy_point_lyrics_body,
    ),
    PolicyPoint(
        Lucide.drawable.lucide_ic_audio_lines,
        R.string.integrations_listenbrainz,
        R.string.privacy_point_listenbrainz_body,
    ),
    PolicyPoint(
        Lucide.drawable.lucide_ic_wifi,
        R.string.privacy_point_wifi_title,
        R.string.privacy_point_wifi_body,
    ),
    PolicyPoint(
        Lucide.drawable.lucide_ic_download,
        R.string.update_section,
        R.string.privacy_point_updates_body,
    ),
)

@Composable
fun PrivacyPolicyScreen(onNavigateBack: () -> Unit) {
    SettingsScaffold(
        title = stringResource(R.string.about_privacy_policy),
        onNavigateBack = onNavigateBack,
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_shield_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.privacy_hero_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.privacy_hero_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item { PolicySection(stringResource(R.string.privacy_section_device), ON_DEVICE) }
        item { PolicySection(stringResource(R.string.privacy_section_network), ONLINE) }
    }
}

@Composable
private fun PolicySection(title: String, points: List<PolicyPoint>) {
    SettingsSection(title = title) {
        Surface(
            shape = RoundedCornerShape(KitsuRadius.XL),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                points.forEach { PolicyRow(it) }
            }
        }
    }
}

@Composable
private fun PolicyRow(point: PolicyPoint) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(KitsuRadius.M))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(point.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(point.title), style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(point.body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
