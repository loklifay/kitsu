package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.service.cast.CastConnection
import dev.loklifay.kitsu.service.cast.CastDiscovery
import dev.loklifay.kitsu.service.cast.CastRoutes
import dev.loklifay.kitsu.service.cast.CastRoutesState
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CastViewModel @Inject constructor(private val castRoutes: CastRoutes) : ViewModel() {

    /** The button needs no discovery; it shows wherever Cast works. */
    val routes: StateFlow<CastRoutesState> = castRoutes.state(CastDiscovery.NONE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CastRoutesState())

    /** The device playback is on; volume steps do not re-emit it. */
    val castingDevice: StateFlow<String?> = routes
        .map { (it.connection as? CastConnection.Connected)?.device?.name }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** An active scan, running only while the picker collects it. */
    val pickerRoutes: StateFlow<CastRoutesState> = castRoutes.state(CastDiscovery.ACTIVE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), CastRoutesState())

    fun connect(deviceId: String) = castRoutes.connect(deviceId)

    fun disconnect() = castRoutes.disconnect()

    fun setVolume(volume: Int) = castRoutes.setVolume(volume)
}
