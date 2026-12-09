package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.search.toSearchGlob
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.MusicBrainzLookup
import dev.loklifay.kitsu.domain.service.RemoteArtworkService
import dev.loklifay.kitsu.domain.service.TagEditResult
import dev.loklifay.kitsu.domain.service.TagEditorService
import dev.loklifay.kitsu.domain.service.TrackMetadata
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.MediaStoreConsent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What happens to the cover on save. */
sealed interface ArtworkEdit {
    data object Keep : ArtworkEdit

    data class Replace(val uri: Uri) : ArtworkEdit

    data object Remove : ArtworkEdit
}

/** The fields the editor suggests values for, out of what the library already holds. */
enum class SuggestedField { ARTIST, ALBUM, ALBUM_ARTIST, GENRE, COMPOSER, LYRICIST, CONDUCTOR, ORCHESTRA, WORK }

/** The fields and the pending ids as they stood before one fill, which is what undoing that fill returns to. */
data class FillSnapshot(val values: TagValues, val musicBrainz: MusicBrainzIds?)

sealed interface TagEditorEvent {
    /** Something filled the fields in; [previous] is what undo puts back. */
    data class Filled(val fields: Int, val previous: FillSnapshot) : TagEditorEvent

    data object NothingFound : TagEditorEvent

    data object CoverNotFound : TagEditorEvent
}

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    private val tagEditorService: TagEditorService,
    private val trackDao: TrackDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
    private val remoteArtworkService: RemoteArtworkService,
    private val preferences: UserPreferencesRepository,
    private val consent: MediaStoreConsent,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val trackId: Long = savedStateHandle["trackId"] ?: 0L

    private val _state = MutableStateFlow(TagEditorState())
    val state: StateFlow<TagEditorState> = _state.asStateFlow()

    val fields = TagFields()

    private val _artworkEdit = MutableStateFlow<ArtworkEdit>(ArtworkEdit.Keep)
    val artworkEdit: StateFlow<ArtworkEdit> = _artworkEdit.asStateFlow()

    private val _events = MutableSharedFlow<TagEditorEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<TagEditorEvent> = _events.asSharedFlow()

    private var coverJob: Job? = null

    /** A choice made by hand outranks a search still in flight. */
    fun setArtwork(edit: ArtworkEdit) {
        coverJob?.cancel()
        _state.update { it.copy(isFetchingCover = false) }
        _artworkEdit.value = edit
    }

    init {
        if (trackId > 0) loadTrack() else markMissing()
    }

    /** Loading is the initial state, so every path out of it must clear it. */
    private fun markMissing() {
        _state.update { it.copy(isLoading = false, isMissing = true) }
    }

    private fun loadTrack() {
        viewModelScope.launch {
            val track = trackDao.getById(trackId).first() ?: return@launch markMissing()
            val current = withContext(ioDispatcher) { tagEditorService.currentTags(track) }
            val metadata = current.file
            val tags = current.fields
            val initial = TagValues(
                title = tags.title.orEmpty(),
                artist = tags.artist.orEmpty(),
                album = tags.album.orEmpty(),
                albumArtist = tags.albumArtist.orEmpty(),
                year = tags.year?.toString().orEmpty(),
                genre = tags.genre.orEmpty(),
                trackNumber = tags.trackNumber?.toString().orEmpty(),
                discNumber = tags.discNumber?.toString().orEmpty(),
                extended = tags.extended,
            )
            fields.restore(initial)
            _state.update {
                it.copy(
                    isLoading = false,
                    initial = initial,
                    trackId = track.id,
                    filePath = track.filePath,
                    openedVersion = current.version,
                    fileName = track.fileName,
                    bitrate = metadata?.bitrate,
                    mimeType = metadata?.mimeType ?: track.mimeType,
                    duration = track.duration,
                    fileSize = track.fileSize,
                    artworkUri = track.artworkUri,
                    isCueTrack = track.cue != null,
                )
            }
        }
    }

    fun save() {
        val current = _state.value
        // A lookup still running would fill the form after its snapshot was written.
        if (current.trackId == 0L || current.isSaving || current.isFillPending) return

        _state.update { it.copy(isSaving = true, saveResult = null) }

        val updates = fields.values().updateFrom(current.initial).copy(musicBrainz = current.musicBrainz)
        val artwork = _artworkEdit.value

        viewModelScope.launch(ioDispatcher) {
            val write = suspend {
                tagEditorService.updateMetadata(
                    trackId = current.trackId,
                    opened = current.openedVersion,
                    updates = updates,
                    newArtwork = (artwork as? ArtworkEdit.Replace)?.uri,
                    removeArtwork = artwork == ArtworkEdit.Remove,
                )
            }
            val result = when (val first = write()) {
                is TagEditResult.NeedsConsent ->
                    if (consent.ask(ConsentKind.WRITE, listOf(first.uri)).allGranted) write() else null

                else -> first
            }
            _state.update {
                it.copy(
                    isSaving = false,
                    saveResult = result,
                )
            }
        }
    }

    /** Drops a shown result, so the effect does not re-fire. */
    fun clearSaveResult() = _state.update { it.copy(saveResult = null) }

    /** A file MediaStore has never seen cannot be written through it; this asks the platform to look. */
    fun indexFile() {
        val path = _state.value.filePath.ifEmpty { return }
        tagEditorService.requestIndexing(path)
    }

    fun autoTag() {
        if (_state.value.isLookingUp) return
        _state.update { it.copy(isLookingUp = true) }
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                tagEditorService.autoTagFromMusicBrainz(
                    title = fields.title.text.toString(),
                    artist = fields.artist.text.toString(),
                    album = fields.album.text.toString(),
                )
            }
            _state.update { it.copy(isLookingUp = false) }
            when (result) {
                is MusicBrainzLookup.Matched -> fillAndReport(result.metadata)
                is MusicBrainzLookup.Choices -> _state.update { it.copy(choices = result.options) }
                null -> _events.emit(TagEditorEvent.NothingFound)
            }
        }
    }

    fun pickChoice(option: TrackMetadata) {
        _state.update { it.copy(choices = emptyList()) }
        fillAndReport(option)
    }

    fun dismissChoices() = _state.update { it.copy(choices = emptyList()) }

    private fun fillAndReport(found: TrackMetadata) {
        val before = FillSnapshot(fields.values(), _state.value.musicBrainz)
        val filled = fill(found)
        _events.tryEmit(if (filled > 0) TagEditorEvent.Filled(filled, before) else TagEditorEvent.NothingFound)
    }

    fun parseFromFilename() {
        if (_state.value.isCueTrack) return
        val parsed = tagEditorService.parseFromFilename(_state.value.fileName)
        fillAndReport(TrackMetadata(title = parsed.title, artist = parsed.artist, trackNumber = parsed.trackNumber))
    }

    /** Puts back what a fill replaced, the ids it found included. */
    fun restore(snapshot: FillSnapshot) {
        fields.restore(snapshot.values)
        _state.update { it.copy(musicBrainz = snapshot.musicBrainz) }
    }

    fun dropMusicBrainz() = _state.update { it.copy(musicBrainz = null) }

    /** Writes what [found] knows into the fields; the count is of the fields that actually changed. */
    private fun fill(found: TrackMetadata): Int {
        val before = fields.values()
        val after = before.copy(
            title = found.title ?: before.title,
            artist = found.artist ?: before.artist,
            album = found.album ?: before.album,
            year = found.year?.toString() ?: before.year,
            trackNumber = found.trackNumber?.takeUnless { _state.value.isCueTrack }?.toString() ?: before.trackNumber,
        )
        fields.restore(after)
        // A cue track's tags go into its sheet, which has no place for ids.
        val ids = found.musicBrainz?.takeUnless { _state.value.isCueTrack }
        if (ids != null) _state.update { it.copy(musicBrainz = ids) }
        return after.updateFrom(before).fieldCount + if (ids != null) 1 else 0
    }

    /** A cover for the album in the fields, from the online sources in the library's order. */
    fun findCoverOnline() {
        val album = fields.album.text.toString().ifBlank { return }
        if (_state.value.isFetchingCover) return
        _state.update { it.copy(isFetchingCover = true) }
        val artist = fields.albumArtist.text.toString().ifBlank { fields.artist.text.toString() }
        coverJob = viewModelScope.launch {
            val sources = preferences.scannerPreferences.first().albumArtSources
            val found = withContext(ioDispatcher) {
                // The file's release id names the album it held, not one typed over it.
                val release = musicBrainzDao.get(trackId)?.toDomain()?.takeIf { album == _state.value.initial.album }
                remoteArtworkService.fetchAlbumCover(album, artist.ifBlank { null }, sources, release)
            }
            _state.update { it.copy(isFetchingCover = false) }
            // Dropped when the album or artist was typed over while the search ran.
            val stillAsked = fields.album.text.toString() == album &&
                fields.albumArtist.text.toString().ifBlank { fields.artist.text.toString() } == artist
            when {
                !stillAsked -> Unit
                found == null -> _events.emit(TagEditorEvent.CoverNotFound)
                else -> _artworkEdit.value = ArtworkEdit.Replace(Uri.parse(found))
            }
        }
    }

    /** Values the library already has for [field] that start like [typed], most used first. */
    suspend fun suggestions(field: SuggestedField, typed: String): List<String> {
        val prefix = typed.trim()
        if (prefix.isEmpty()) return emptyList()
        val glob = prefix.toSearchGlob() + "*"
        return withContext(ioDispatcher) {
            when (field) {
                SuggestedField.ARTIST -> trackDao.suggestArtists(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.ALBUM -> trackDao.suggestAlbums(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.ALBUM_ARTIST -> trackDao.suggestAlbumArtists(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.GENRE -> trackDao.suggestGenres(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.COMPOSER -> trackDao.suggestComposers(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.LYRICIST -> trackDao.suggestLyricists(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.CONDUCTOR -> trackDao.suggestConductors(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.ORCHESTRA -> trackDao.suggestOrchestras(glob, SUGGESTION_LIMIT + 1)
                SuggestedField.WORK -> trackDao.suggestWorks(glob, SUGGESTION_LIMIT + 1)
            }
        }.filter { it != prefix }.take(SUGGESTION_LIMIT)
    }

    private companion object {
        const val SUGGESTION_LIMIT = 5
    }
}

/** The editable text lives in field state: echoed through a StateFlow, a field drops fast keystrokes. */
@Stable
class TagFields {
    val title = TextFieldState()
    val artist = TextFieldState()
    val album = TextFieldState()
    val albumArtist = TextFieldState()
    val year = TextFieldState()
    val genre = TextFieldState()
    val trackNumber = TextFieldState()
    val discNumber = TextFieldState()
    val extended: Map<ExtendedTag, TextFieldState> = ExtendedTag.entries.associateWith { TextFieldState() }

    /** Reads snapshot state, so a `derivedStateOf` over it follows every keystroke. */
    fun values() = TagValues(
        title = title.text.toString(),
        artist = artist.text.toString(),
        album = album.text.toString(),
        albumArtist = albumArtist.text.toString(),
        year = year.text.toString(),
        genre = genre.text.toString(),
        trackNumber = trackNumber.text.toString(),
        discNumber = discNumber.text.toString(),
        extended = extended.mapValues { (_, state) -> state.text.toString() }.filterValues { it.isNotEmpty() },
    )

    fun restore(values: TagValues) {
        title.set(values.title)
        artist.set(values.artist)
        album.set(values.album)
        albumArtist.set(values.albumArtist)
        year.set(values.year)
        genre.set(values.genre)
        trackNumber.set(values.trackNumber)
        discNumber.set(values.discNumber)
        extended.forEach { (tag, state) -> state.set(values.extended[tag].orEmpty()) }
    }
}

private fun TextFieldState.set(value: String) {
    if (text.toString() != value) setTextAndPlaceCursorAtEnd(value)
}

data class TagEditorState(
    val isLoading: Boolean = true,
    /** The track is gone: deleted, or the screen was opened without an id. */
    val isMissing: Boolean = false,
    val isSaving: Boolean = false,
    val isLookingUp: Boolean = false,
    val isFetchingCover: Boolean = false,
    /** What the file held when the editor opened: changes are counted and written against it. */
    val initial: TagValues = TagValues(),
    val trackId: Long = 0L,
    val filePath: String = "",
    /** The file as the fields were read from it; a save is refused once it differs. Null for a cue track. */
    val openedVersion: FileVersion? = null,
    val fileName: String = "",
    val bitrate: Int? = null,
    val mimeType: String? = null,
    val duration: Long = 0,
    val fileSize: Long = 0,
    val artworkUri: String? = null,
    /** Edited in its cue sheet: the cover and the file name are the whole image's, the number is the sheet's. */
    val isCueTrack: Boolean = false,
    /** What auto-tag offers to choose from when no recording matched the fields; empty otherwise. */
    val choices: List<TrackMetadata> = emptyList(),
    /** Ids a confident auto-tag match or a picked option brought, written with the next save unless dropped. */
    val musicBrainz: MusicBrainzIds? = null,
    val saveResult: TagEditResult? = null,
) {
    val isFillPending: Boolean get() = isLookingUp || isFetchingCover
}
