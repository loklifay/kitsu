package dev.loklifay.kitsu.ui.components.update

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.update.UpdateEvent
import dev.loklifay.kitsu.ui.components.common.ToastAction
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.viewmodels.AppUpdateViewModel

@Composable
fun UpdateToasts(viewModel: AppUpdateViewModel = hiltViewModel()) {
    val resources = LocalResources.current
    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            when (event) {
                is UpdateEvent.Found -> ToastManager.show(
                    message = resources.getString(R.string.update_found, event.release.versionName),
                    icon = Lucide.drawable.lucide_ic_download,
                    durationMs = ACTION_TOAST_MS,
                    action = labeledAction(
                        icon = Lucide.drawable.lucide_ic_download,
                        label = resources.getString(R.string.update_download),
                        onClick = viewModel::download,
                    ),
                )

                UpdateEvent.Downloaded -> ToastManager.show(
                    message = resources.getString(R.string.update_downloaded),
                    type = ToastType.SUCCESS,
                    durationMs = ACTION_TOAST_MS,
                    action = labeledAction(
                        icon = Lucide.drawable.lucide_ic_package_check,
                        label = resources.getString(R.string.update_install),
                        onClick = viewModel::install,
                    ),
                )

                UpdateEvent.DownloadFailed ->
                    ToastManager.error(resources.getString(R.string.update_download_failed))

                UpdateEvent.InstallFailed ->
                    ToastManager.error(resources.getString(R.string.update_install_failed))
            }
        }
    }
}

private fun labeledAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) =
    ToastAction(icon = icon, contentDescription = label, label = label, onClick = onClick)

private const val ACTION_TOAST_MS = 8000L
