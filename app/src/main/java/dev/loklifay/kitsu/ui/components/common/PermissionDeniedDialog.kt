package dev.loklifay.kitsu.ui.components.common

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R

/** After "don't ask again" the system prompt does nothing, so this points to the app's settings page. */
@Composable
fun PermissionDeniedDialog(
    @StringRes messageRes: Int,
    @DrawableRes icon: Int = Lucide.drawable.lucide_ic_shield_alert,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    KitsuDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.permission_required_title),
        icon = lucide(icon),
        confirm = DialogAction(
            label = stringResource(R.string.permission_open_settings),
            icon = Lucide.drawable.lucide_ic_settings,
            onClick = {
                onDismiss()
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    },
                )
            },
        ),
    ) {
        DialogMessage(stringResource(messageRes))
    }
}
