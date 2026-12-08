package dev.loklifay.kitsu.ui

import android.app.Activity
import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.scopes.ActivityRetainedScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.util.KitsuLog
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The most URIs one `MediaStore.create*Request` takes for an app targeting Android 16; more throw. */
const val MEDIA_STORE_REQUEST_LIMIT = 2000

enum class ConsentKind { WRITE, DELETE }

/** The batches the user agreed to, in order; [refused] when a batch was turned down and the rest never asked. */
data class ConsentOutcome<T>(val granted: List<List<T>>, val refused: Boolean) {
    val allGranted: Boolean get() = !refused
}

/**
 * Asks [ask] for [items] without duplicates, one batch at a time, and stops at the first batch it turns down.
 * More than one batch is first put to [confirmBatches] with their count.
 */
suspend fun <T> askInBatches(
    items: Collection<T>,
    batchSize: Int = MEDIA_STORE_REQUEST_LIMIT,
    confirmBatches: suspend (count: Int) -> Boolean = { true },
    ask: suspend (List<T>) -> Boolean,
): ConsentOutcome<T> {
    val batches = items.distinct().chunked(batchSize)
    if (batches.size > 1 && !confirmBatches(batches.size)) return ConsentOutcome(emptyList(), refused = true)
    val granted = ArrayList<List<T>>()
    for (batch in batches) {
        if (!ask(batch)) return ConsentOutcome(granted, refused = true)
        granted += batch
    }
    return ConsentOutcome(granted, refused = false)
}

/** One system consent dialog: [MediaStoreConsentHost] shows it once [claim] succeeds and reports the answer. */
class ConsentRequest internal constructor(val kind: ConsentKind, val uris: List<Uri>) {
    internal val answer = CompletableDeferred<Boolean>()
    private val claimed = AtomicBoolean(false)

    /** False once the dialog is up or the ask is gone, so neither happens twice. */
    fun claim(): Boolean = claimed.compareAndSet(false, true)
}

/** Kitsu's own question before a consent that takes [batches] system dialogs. */
class BatchWarning internal constructor(val kind: ConsentKind, val batches: Int) {
    internal val answer = CompletableDeferred<Boolean>()
}

/**
 * The one way to Android 11+'s write and delete consent: callers suspend in [ask], the activity's
 * [MediaStoreConsentHost] shows each dialog. Retained across recreation, so an answer finds its ask.
 */
@ActivityRetainedScoped
class MediaStoreConsent @Inject constructor() {

    private val _request = MutableStateFlow<ConsentRequest?>(null)
    val request: StateFlow<ConsentRequest?> = _request.asStateFlow()

    private val _batchWarning = MutableStateFlow<BatchWarning?>(null)
    val batchWarning: StateFlow<BatchWarning?> = _batchWarning.asStateFlow()

    private val oneAtATime = Mutex()

    /** [beforeEach] runs before every dialog; false stops there, reported as a refusal. */
    suspend fun ask(
        kind: ConsentKind,
        uris: Collection<Uri>,
        beforeEach: suspend (List<Uri>) -> Boolean = { true },
    ): ConsentOutcome<Uri> = oneAtATime.withLock {
        askInBatches(uris, confirmBatches = { count -> warnOfBatches(kind, count) }) { batch ->
            beforeEach(batch) && askOnce(kind, batch)
        }
    }

    fun answer(granted: Boolean) {
        val request = _request.value ?: return
        _request.compareAndSet(request, null)
        request.answer.complete(granted)
    }

    fun answerBatchWarning(proceed: Boolean) {
        val warning = _batchWarning.value ?: return
        _batchWarning.compareAndSet(warning, null)
        warning.answer.complete(proceed)
    }

    private suspend fun warnOfBatches(kind: ConsentKind, batches: Int): Boolean {
        val warning = BatchWarning(kind, batches)
        _batchWarning.value = warning
        try {
            return warning.answer.await()
        } finally {
            _batchWarning.compareAndSet(warning, null)
        }
    }

    private suspend fun askOnce(kind: ConsentKind, uris: List<Uri>): Boolean {
        // A dialog left on screen by a cancelled ask is answered first.
        _request.first { it == null }
        val request = ConsentRequest(kind, uris)
        _request.value = request
        try {
            return request.answer.await()
        } finally {
            if (request.claim()) _request.compareAndSet(request, null)
        }
    }
}

/** Shows [consent]'s dialogs through one launcher, which gets its answer back after a recreation too. */
@Composable
fun MediaStoreConsentHost(consent: MediaStoreConsent) {
    val request by consent.request.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        consent.answer(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(request) {
        val shown = request?.takeIf { it.claim() } ?: return@LaunchedEffect
        val sender = shown.intentSender(resolver)
        if (sender == null) consent.answer(false) else launcher.launch(IntentSenderRequest.Builder(sender).build())
    }
    val warning by consent.batchWarning.collectAsStateWithLifecycle()
    warning?.let { BatchWarningDialog(it, consent::answerBatchWarning) }
}

@Composable
private fun BatchWarningDialog(warning: BatchWarning, onAnswer: (proceed: Boolean) -> Unit) {
    val deletes = warning.kind == ConsentKind.DELETE
    val message = if (deletes) R.plurals.media_store_batches_delete else R.plurals.media_store_batches_write
    KitsuDialog(
        onDismiss = { onAnswer(false) },
        title = stringResource(R.string.media_store_batches_title),
        confirm = DialogAction(stringResource(R.string.action_continue), destructive = deletes) { onAnswer(true) },
    ) {
        DialogMessage(pluralStringResource(message, warning.batches, warning.batches, MEDIA_STORE_REQUEST_LIMIT))
    }
}

private fun ConsentRequest.intentSender(resolver: ContentResolver) = try {
    when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> null
        kind == ConsentKind.WRITE -> MediaStore.createWriteRequest(resolver, uris).intentSender
        else -> MediaStore.createDeleteRequest(resolver, uris).intentSender
    }
} catch (e: IllegalArgumentException) {
    KitsuLog.w(TAG, "MediaStore refused a ${kind.name.lowercase()} request for ${uris.size} files", e)
    null
}

private const val TAG = "MediaStoreConsent"
