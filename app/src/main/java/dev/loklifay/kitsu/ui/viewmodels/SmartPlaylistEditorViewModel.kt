package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.CollectionIcon
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleNode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.ui.screens.playlists.components.RulePath
import dev.loklifay.kitsu.ui.screens.playlists.components.insertAt
import dev.loklifay.kitsu.ui.screens.playlists.components.removeAt
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Live preview of what a rule set currently matches. */
data class SmartPreview(val loading: Boolean = false, val totalCount: Int = 0, val sample: List<Track> = emptyList())

/** What the editor holds; compared with the loaded one to know whether leaving loses anything. */
private data class SmartDraft(val name: String, val icon: String, val rules: SmartPlaylistRuleGroup)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SmartPlaylistEditorViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val hapticService: HapticService,
    private val trackRepository: TrackRepository,
) : ViewModel() {

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _icon = MutableStateFlow(CollectionIcon.forPlaylist("", isSmart = true))
    val icon: StateFlow<CollectionIcon> = _icon.asStateFlow()

    private val _ruleGroup = MutableStateFlow(SmartPlaylistRuleGroup())
    val ruleGroup: StateFlow<SmartPlaylistRuleGroup> = _ruleGroup.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** The stored rules could not be read; saving would replace them with the empty default. */
    private val _rulesUnreadable = MutableStateFlow(false)
    val rulesUnreadable: StateFlow<Boolean> = _rulesUnreadable.asStateFlow()

    private val loadedDraft = MutableStateFlow<SmartDraft?>(null)

    /** Anything differs from what was opened; a new playlist counts once it has a name or a rule. */
    val hasChanges: StateFlow<Boolean> =
        combine(_name, _icon, _ruleGroup, loadedDraft) { name, icon, rules, loaded ->
            loaded != null && SmartDraft(name.trim(), icon.key, rules) != loaded
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val preview: StateFlow<SmartPreview> = _ruleGroup
        .debounce(PREVIEW_DEBOUNCE_MS)
        .mapLatest { group ->
            // Counted by id; a rule matching the whole library must not read its rows.
            val ids = playlistRepository.evaluateSmartPlaylistIds(group)
            val head = ids.take(PREVIEW_SAMPLE)
            val sample = trackRepository.getByIds(head).inIdOrder(head)
            SmartPreview(loading = false, totalCount = ids.size, sample = sample)
        }
        .onStart { emit(SmartPreview(loading = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmartPreview(loading = true))

    val genreSuggestions: StateFlow<List<String>> =
        trackRepository.getGenresWithCount().map { genres -> genres.map { it.genre } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun load(playlistId: Long) {
        if (_loaded.value) return
        viewModelScope.launch {
            if (playlistId > 0) {
                val playlist = playlistRepository.getById(playlistId).first()
                if (playlist != null) {
                    _name.value = playlist.name
                    _icon.value = CollectionIcon.forPlaylist(playlist.icon, isSmart = true)
                    playlist.smartRules?.let { _ruleGroup.value = it }
                    _rulesUnreadable.value = playlist.hasUnreadableRules
                }
            }
            loadedDraft.value = currentDraft()
            _loaded.value = true
        }
    }

    fun setName(value: String) {
        _name.value = value
    }

    fun setIcon(value: CollectionIcon) {
        _icon.value = value
    }

    fun updateRules(group: SmartPlaylistRuleGroup) {
        _ruleGroup.value = group
    }

    /** Takes the rule or bracket at [path] out and returns it, for the undo to put back. */
    fun removeNode(path: RulePath): SmartRuleNode? {
        val group = _ruleGroup.value
        val removal = group.tree.removeAt(path) ?: return null
        _ruleGroup.value = group.withTree(removal.group)
        return removal.removed
    }

    fun restoreNode(path: RulePath, node: SmartRuleNode) {
        val group = _ruleGroup.value
        _ruleGroup.value = group.withTree(group.tree.insertAt(path, node))
    }

    /** The limit ruler's detent; through [HapticService], so the haptics setting still applies. */
    fun tick() {
        hapticService.selection()
    }

    private val submission = SingleSubmission()
    val saving: StateFlow<Boolean> = submission.busy

    /** A new playlist once its first save created it, so a later save updates that one. */
    private var createdId = 0L

    /** Writes the draft as it was at the tap; edits made while it is written keep the editor open. */
    fun save(playlistId: Long, onSaved: (Long) -> Unit) {
        if (_rulesUnreadable.value) return
        val draft = currentDraft()
        submission.launchIn(viewModelScope) {
            val existing = if (playlistId > 0) playlistId else createdId
            val id = if (existing > 0) {
                playlistRepository.updatePlaylistInfo(existing, draft.name, null)
                playlistRepository.updateSmartPlaylistRules(existing, draft.rules)
                existing
            } else {
                playlistRepository.createSmartPlaylist(draft.name, draft.rules).also { createdId = it }
            }
            playlistRepository.setIcon(id, draft.icon)
            loadedDraft.value = draft
            if (currentDraft() == draft) onSaved(id)
        }
    }

    private fun currentDraft() = SmartDraft(_name.value.trim(), _icon.value.key, _ruleGroup.value)

    private companion object {
        const val PREVIEW_DEBOUNCE_MS = 300L
        const val PREVIEW_SAMPLE = 5
    }
}
