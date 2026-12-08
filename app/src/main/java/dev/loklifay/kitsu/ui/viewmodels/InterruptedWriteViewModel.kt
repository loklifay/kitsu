package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.replace.InterruptedWrites
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** The activity's one ask for restoring interrupted writes; it outlives a recreation, so the answer is not lost. */
@HiltViewModel
class InterruptedWriteViewModel @Inject constructor(
    private val interruptedWrites: InterruptedWrites,
    private val consent: MediaStoreConsent,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val awaitingConsent: StateFlow<List<Uri>> get() = interruptedWrites.awaitingConsent

    private val _declined = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val declined: SharedFlow<Unit> = _declined.asSharedFlow()

    private var asked = false

    /** False when this launch has asked already. */
    fun ask(uris: List<Uri>): Boolean {
        if (asked) return false
        asked = true
        viewModelScope.launch {
            if (consent.ask(ConsentKind.WRITE, uris).allGranted) {
                launch(ioDispatcher) { interruptedWrites.settle() }
            } else {
                _declined.emit(Unit)
            }
        }
        return true
    }
}
