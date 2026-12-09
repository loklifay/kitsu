package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.LyricsPreferences
import dev.loklifay.kitsu.data.datastore.LyricsPrefetch
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.scanner.LyricsFetchWorker
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.ScrobblerService
import dev.loklifay.kitsu.domain.service.TokenValidation
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class IntegrationsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val scrobblerService: ScrobblerService,
    libraryFetchProgress: LibraryPassProgress,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    val preferences: StateFlow<IntegrationPreferences> =
        preferencesRepository.integrationPreferences
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IntegrationPreferences())

    val lyricsPreferences: StateFlow<LyricsPreferences> =
        preferencesRepository.lyricsPreferences
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LyricsPreferences())

    /** Progress of the library-wide lyrics download (see [LyricsFetchWorker]). */
    val lyricsFetchState: StateFlow<LibraryPassProgress.State> =
        libraryFetchProgress.state(LibraryPassProgress.Kind.LYRICS)

    /** Listens held back by a token the server refused; null while the token is not refused. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val listenBrainzRejectedQueue: StateFlow<Int?> =
        scrobblerService.tokenRejected
            .flatMapLatest { rejected -> if (rejected) scrobblerService.queuedListens() else flowOf(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _listenBrainzCheck = MutableStateFlow<TokenCheck>(TokenCheck.Idle)
    val listenBrainzCheck: StateFlow<TokenCheck> = _listenBrainzCheck.asStateFlow()

    fun <T> updatePreference(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(key, value)
        }
    }

    /** The check in flight; a newer one, an edit of the field or the dialog closing ends it. */
    private var tokenCheck: Job? = null

    /**
     * Stores the token only once ListenBrainz has confirmed it; a bad token would fail silently.
     * Only the latest check may store or report, since an older answer belongs to a token no longer typed.
     */
    fun saveListenBrainzToken(token: String) {
        tokenCheck?.cancel()
        tokenCheck = viewModelScope.launch {
            _listenBrainzCheck.value = TokenCheck.Checking
            when (val outcome = scrobblerService.validateListenBrainzToken(token)) {
                is TokenValidation.Valid -> {
                    preferencesRepository.updatePreference(PreferenceKeys.LISTENBRAINZ_TOKEN, token)
                    _listenBrainzCheck.value = TokenCheck.Valid(outcome.userName)
                }

                TokenValidation.Rejected -> _listenBrainzCheck.value = TokenCheck.Invalid

                TokenValidation.Unreachable -> _listenBrainzCheck.value = TokenCheck.Unreachable
            }
        }
    }

    fun toggleLyricsFetch() {
        if (lyricsFetchState.value.running) {
            LyricsFetchWorker.cancel(appContext)
        } else {
            val unmeteredOnly = lyricsPreferences.value.prefetch != LyricsPrefetch.ALWAYS
            LyricsFetchWorker.enqueue(appContext, unmeteredOnly)
        }
    }

    fun resetListenBrainzCheck() {
        tokenCheck?.cancel()
        _listenBrainzCheck.value = TokenCheck.Idle
    }
}

/** Outcome of checking a scrobbling token against the service that issued it. */
sealed interface TokenCheck {
    data object Idle : TokenCheck
    data object Checking : TokenCheck
    data class Valid(val userName: String) : TokenCheck
    data object Invalid : TokenCheck

    /** The token was never judged: the service could not be reached. */
    data object Unreachable : TokenCheck
}
