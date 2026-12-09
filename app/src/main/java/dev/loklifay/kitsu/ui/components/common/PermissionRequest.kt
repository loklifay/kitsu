package dev.loklifay.kitsu.ui.components.common

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.util.isGranted

@Stable
class PermissionRequest internal constructor(private val state: State<Boolean>, private val ask: () -> Unit) {
    /** Re-read on every resume, so a grant made in system settings is picked up. */
    val granted: Boolean get() = state.value

    fun request() = ask()
}

/** A [rationale] dialog follows one refusal; the settings page follows a permanent one. */
@Composable
fun rememberPermissionRequest(
    permission: String,
    @StringRes rationale: Int,
    @DrawableRes icon: Int,
    onResult: (granted: Boolean) -> Unit = {},
): PermissionRequest {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val granted = remember(permission) { mutableStateOf(context.isGranted(permission)) }
    var dialog by remember { mutableStateOf(PermissionDialog.NONE) }
    val result by rememberUpdatedState(onResult)

    LifecycleResumeEffect(permission) {
        granted.value = context.isGranted(permission)
        onPauseOrDispose {}
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted.value = ok
        // Permanent refusal: the prompt will not appear again, only the settings page helps.
        if (!ok && activity?.shouldShowRequestPermissionRationale(permission) == false) {
            dialog = PermissionDialog.SETTINGS
        }
        result(ok)
    }

    when (dialog) {
        PermissionDialog.RATIONALE -> KitsuDialog(
            onDismiss = {
                dialog = PermissionDialog.NONE
                result(false)
            },
            title = stringResource(R.string.permission_rationale_title),
            icon = lucide(icon),
            confirm = DialogAction(stringResource(R.string.permission_allow), icon = Lucide.drawable.lucide_ic_check) {
                dialog = PermissionDialog.NONE
                launcher.launch(permission)
            },
            dismiss = DialogAction(stringResource(R.string.action_not_now)) {
                dialog = PermissionDialog.NONE
                result(false)
            },
        ) {
            DialogMessage(stringResource(rationale))
        }

        PermissionDialog.SETTINGS -> PermissionDeniedDialog(messageRes = rationale, icon = icon) {
            dialog = PermissionDialog.NONE
        }

        PermissionDialog.NONE -> Unit
    }

    return remember(permission, launcher) {
        PermissionRequest(granted) {
            when {
                context.isGranted(permission) -> {
                    granted.value = true
                    result(true)
                }

                activity?.shouldShowRequestPermissionRationale(permission) == true ->
                    dialog = PermissionDialog.RATIONALE

                else -> launcher.launch(permission)
            }
        }
    }
}

private enum class PermissionDialog { NONE, RATIONALE, SETTINGS }

/** Asks once per launch before work that reports progress in a notification; the work starts whatever the answer. */
@Composable
fun rememberNotificationPermission(): (then: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var explaining by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.invoke()
        pending = null
    }

    if (explaining) {
        val proceed = {
            explaining = false
            pending?.invoke()
            pending = null
        }
        KitsuDialog(
            onDismiss = proceed,
            title = stringResource(R.string.notification_permission_title),
            icon = lucide(Lucide.drawable.lucide_ic_bell),
            confirm = DialogAction(stringResource(R.string.permission_allow), icon = Lucide.drawable.lucide_ic_check) {
                explaining = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            dismiss = DialogAction(stringResource(R.string.action_not_now), onClick = proceed),
        ) {
            DialogMessage(stringResource(R.string.notification_permission_message))
        }
    }

    return remember(launcher) {
        { then ->
            val needed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !context.isGranted(Manifest.permission.POST_NOTIFICATIONS) &&
                !NotificationPermissionAsked.value
            if (needed) {
                NotificationPermissionAsked.value = true
                pending = then
                explaining = true
            } else {
                then()
            }
        }
    }
}

private object NotificationPermissionAsked {
    @Volatile
    var value: Boolean = false
}
