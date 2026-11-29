package dev.loklifay.kitsu.ui.components.common

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.R
import kotlinx.coroutines.flow.StateFlow

/**
 * Asks once per launch for the write access needed to restore a file:
 * Android 11+ forgets a consent, and only an Activity can ask.
 */
@Composable
fun InterruptedWriteConsent(awaitingConsent: StateFlow<List<Uri>>, onConsent: () -> Unit) {
    val uris by awaitingConsent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val explanation = stringResource(R.string.interrupted_write_consent)
    val declined = stringResource(R.string.interrupted_write_declined)
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onConsent() else ToastManager.show(declined, ToastType.WARNING)
    }
    LaunchedEffect(uris) {
        if (uris.isEmpty() || asked || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@LaunchedEffect
        asked = true
        ToastManager.show(explanation, ToastType.WARNING)
        val request = MediaStore.createWriteRequest(context.contentResolver, uris)
        launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }
}
