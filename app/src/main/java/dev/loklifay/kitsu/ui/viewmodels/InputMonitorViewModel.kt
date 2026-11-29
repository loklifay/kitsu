package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.service.InputEvent
import dev.loklifay.kitsu.service.InputEventLog
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** The input monitor's window onto [InputEventLog], which records whether or not anyone looks. */
@HiltViewModel
class InputMonitorViewModel @Inject constructor(private val log: InputEventLog) : ViewModel() {

    val events: StateFlow<List<InputEvent>> = log.events

    fun clear() = log.clear()
}
