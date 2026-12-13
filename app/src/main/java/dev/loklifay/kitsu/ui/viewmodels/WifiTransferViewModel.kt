package dev.loklifay.kitsu.ui.viewmodels

import android.graphics.Bitmap
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.ApiScope
import dev.loklifay.kitsu.domain.service.ApiToken
import dev.loklifay.kitsu.domain.service.NetworkAddress
import dev.loklifay.kitsu.domain.service.ServerState
import dev.loklifay.kitsu.domain.service.WifiApiActivity
import dev.loklifay.kitsu.domain.service.WifiApiTokens
import dev.loklifay.kitsu.domain.service.WifiFileOperations
import dev.loklifay.kitsu.domain.service.WifiTransferService
import dev.loklifay.kitsu.domain.service.localIPv4AddressChanges
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Leaving the screen does not stop the server: its notification keeps it visible and stoppable. */
@HiltViewModel
class WifiTransferViewModel @Inject constructor(
    private val wifiTransferService: WifiTransferService,
    private val wifiFileOperations: WifiFileOperations,
    private val apiTokens: WifiApiTokens,
    apiActivity: WifiApiActivity,
    private val userPreferencesRepository: UserPreferencesRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val serverState: StateFlow<ServerState> = wifiTransferService.serverState

    private val _qrBitmap = MutableStateFlow<Bitmap?>(null)
    val qrBitmap: StateFlow<Bitmap?> = _qrBitmap.asStateFlow()

    /** Followed while the card is on screen, so enabling USB tethering enables the switch. */
    val addresses: StateFlow<List<NetworkAddress>> = localIPv4AddressChanges()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Optional PIN, persisted. Blank means an open server. */
    val pin = TextFieldState()

    /** True while the field holds a PIN too short to be worth having. Blank stays valid. */
    val pinTooShort: StateFlow<Boolean> = snapshotFlow { pin.text.toString() }
        .map { !isPinAcceptable(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    // Set when the server could not bind (no LAN address or no free port).
    private val _startError = MutableStateFlow(false)
    val startError: StateFlow<Boolean> = _startError.asStateFlow()

    // A server setting, not card state: scrolling the card off screen would reset the switch.
    private val _fullAccess = MutableStateFlow(false)
    val fullAccess: StateFlow<Boolean> = _fullAccess.asStateFlow()

    fun setFullAccess(enabled: Boolean) {
        _fullAccess.value = enabled
        viewModelScope.launch { userPreferencesRepository.updatePreference(PreferenceKeys.WIFI_FULL_ACCESS, enabled) }
    }

    // Renaming and deleting whole folders from a browser; the server honours it only with full access and a PIN.
    private val _folderEdits = MutableStateFlow(false)
    val folderEdits: StateFlow<Boolean> = _folderEdits.asStateFlow()

    fun setFolderEdits(enabled: Boolean) {
        _folderEdits.value = enabled
        viewModelScope.launch { userPreferencesRepository.updatePreference(PreferenceKeys.WIFI_FOLDER_EDITS, enabled) }
    }

    // The public API for AI agents and scripts; like the switches above, it takes effect on the next start.
    private val _api = MutableStateFlow(false)
    val api: StateFlow<Boolean> = _api.asStateFlow()

    fun setApi(enabled: Boolean) {
        _api.value = enabled
        viewModelScope.launch { userPreferencesRepository.updatePreference(PreferenceKeys.WIFI_API, enabled) }
    }

    val tokens: StateFlow<List<ApiToken>> = apiTokens.tokens

    /** When each token last called, by token id. */
    val tokensLastUsed: StateFlow<Map<String, Long>> = apiActivity.lastUsed

    fun createToken(name: String, scopes: Set<ApiScope>): ApiToken = apiTokens.create(name, scopes)

    fun revokeToken(id: String) = apiTokens.revoke(id)

    init {
        // A new primary address (Wi-Fi joined after a start over USB) gets its own code.
        viewModelScope.launch {
            wifiTransferService.serverState
                .map { it.primaryUrl }
                .distinctUntilChanged()
                .collect { url ->
                    _qrBitmap.value = url?.let { withContext(ioDispatcher) { wifiTransferService.generateQrCode(it) } }
                }
        }
        viewModelScope.launch {
            val savedPin = userPreferencesRepository.readPreference(PreferenceKeys.WIFI_TRANSFER_PIN, "")
            pin.setTextAndPlaceCursorAtEnd(savedPin)
            _fullAccess.value = userPreferencesRepository.readPreference(PreferenceKeys.WIFI_FULL_ACCESS, false)
            _folderEdits.value = userPreferencesRepository.readPreference(PreferenceKeys.WIFI_FOLDER_EDITS, false)
            _api.value = userPreferencesRepository.readPreference(PreferenceKeys.WIFI_API, false)
        }
    }

    /** A random numeric PIN of the longest length the field takes; digits type fastest on another device. */
    fun generatePin() {
        val random = SecureRandom()
        pin.setTextAndPlaceCursorAtEnd(String(CharArray(MAX_PIN_LENGTH) { '0' + random.nextInt(DECIMAL_DIGITS) }))
    }

    fun startServer() {
        val pin = pin.text.toString()
        viewModelScope.launch(ioDispatcher) {
            _startError.value = false
            val fullAccess = _fullAccess.value
            if (!isPinAcceptable(pin)) return@launch
            userPreferencesRepository.updatePreference(PreferenceKeys.WIFI_TRANSFER_PIN, pin)
            val started = wifiTransferService.startServer(
                fullAccess = fullAccess,
                pin = pin,
                folderEdits = _folderEdits.value,
                api = _api.value,
            )
            if (!started) {
                _startError.value = true
                return@launch
            }
        }
    }

    fun hasAllFilesAccess(): Boolean = wifiFileOperations.hasAllFilesAccess()

    fun stopServer() {
        viewModelScope.launch {
            wifiTransferService.stopServer()
        }
    }

    internal companion object {
        const val MAX_PIN_LENGTH = 8
        private const val MIN_PIN_LENGTH = 4
        private const val DECIMAL_DIGITS = 10
        private const val STOP_TIMEOUT_MS = 5000L

        /**
         * No PIN stays allowed; a one-character PIN only looks like protection,
         * since the login throttle backs off in seconds.
         */
        fun isPinAcceptable(pin: String): Boolean = pin.isEmpty() || pin.length >= MIN_PIN_LENGTH
    }
}
