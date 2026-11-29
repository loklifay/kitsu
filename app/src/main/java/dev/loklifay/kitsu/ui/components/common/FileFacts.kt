package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.util.FileFacts

@Composable
fun rememberFileFacts(): FileFacts {
    val kbps = stringResource(R.string.rule_unit_kbps)
    val kilohertz = stringResource(R.string.unit_kilohertz)
    val gigabytes = stringResource(R.string.unit_gigabytes)
    val megabytes = stringResource(R.string.unit_megabytes)
    val kilobytes = stringResource(R.string.unit_kilobytes)
    val bytes = stringResource(R.string.unit_bytes)
    return remember(kbps, kilohertz, gigabytes, megabytes, kilobytes, bytes) {
        FileFacts(kbps, kilohertz, gigabytes, megabytes, kilobytes, bytes)
    }
}

@Composable
fun FactPill(text: String, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
