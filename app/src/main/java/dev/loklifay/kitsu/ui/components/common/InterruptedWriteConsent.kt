package dev.loklifay.kitsu.ui.components.common

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.viewmodels.InterruptedWriteViewModel

/**
 * Asks once per launch for the write access needed to restore a file:
 * Android 11+ forgets a consent, and only an Activity can ask.
 */
@Composable
fun InterruptedWriteConsent(viewModel: InterruptedWriteViewModel = hiltViewModel()) {
    val uris by viewModel.awaitingConsent.collectAsStateWithLifecycle()
    val explanation = stringResource(R.string.interrupted_write_consent)
    val declined = stringResource(R.string.interrupted_write_declined)
    LaunchedEffect(uris) {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@LaunchedEffect
        if (viewModel.ask(uris)) ToastManager.show(explanation, ToastType.WARNING)
    }
    LaunchedEffect(viewModel) {
        viewModel.declined.collect { ToastManager.show(declined, ToastType.WARNING) }
    }
}
