package dev.loklifay.kitsu.ui.screens.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.service.SearchFilter
import dev.loklifay.kitsu.ui.components.common.ReleaseFocusWithKeyboard
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberQueryState
import dev.loklifay.kitsu.ui.navigation.SearchQueryRequest
import dev.loklifay.kitsu.ui.screens.library.components.ComposerContextMenu
import dev.loklifay.kitsu.ui.screens.search.components.ActiveFilterPills
import dev.loklifay.kitsu.ui.screens.search.components.AdvancedSearchFilterSheet
import dev.loklifay.kitsu.ui.screens.search.components.SearchFilterChips
import dev.loklifay.kitsu.ui.screens.search.components.SearchHistoryList
import dev.loklifay.kitsu.ui.screens.search.components.SearchResultsList
import dev.loklifay.kitsu.ui.screens.search.components.VoiceSearchButton
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.SearchViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    onNavigateBack: () -> Unit = {},
    onAlbumClick: (Album) -> Unit = {},
    onArtistClick: (Artist) -> Unit = {},
    onPlaylistClick: (Playlist) -> Unit = {},
    onFolderClick: (Folder) -> Unit = {},
    onComposerClick: (String) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
) {
    val scope = rememberCoroutineScope()
    val query = rememberQueryState(viewModel.query.value, viewModel::updateQuery)
    // Told at once as well: a history tap submits right after setting the text.
    val setQuery: (String) -> Unit = { text ->
        query.setTextAndPlaceCursorAtEnd(text)
        viewModel.updateQuery(text)
    }
    val queryRequest by SearchQueryRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(queryRequest) {
        val request = queryRequest?.takeIf { it.target == SearchQueryRequest.Target.SEARCH } ?: return@LaunchedEffect
        setQuery(request.query)
        SearchQueryRequest.consume()
    }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val advancedFilters by viewModel.advancedFilters.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()

    val focusRequester = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current

    var showAllTracks by rememberSaveable { mutableStateOf(false) }
    var showAllAlbums by rememberSaveable { mutableStateOf(false) }
    var showAllArtists by rememberSaveable { mutableStateOf(false) }
    var showAllPlaylists by rememberSaveable { mutableStateOf(false) }
    var showAllFolders by rememberSaveable { mutableStateOf(false) }
    var showAllLyrics by rememberSaveable { mutableStateOf(false) }
    var showAdvancedFilters by rememberSaveable { mutableStateOf(false) }
    var menuComposer by remember { mutableStateOf<String?>(null) }

    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focusedOnce) {
            focusedOnce = true
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(filter) {
        showAllTracks = filter == SearchFilter.TRACKS
        showAllAlbums = filter == SearchFilter.ALBUMS
        showAllArtists = filter == SearchFilter.ARTISTS
        showAllPlaylists = filter == SearchFilter.PLAYLISTS
        showAllFolders = filter == SearchFilter.FOLDERS
        showAllLyrics = filter == SearchFilter.LYRICS
    }

    val hasQuery = query.text.isNotBlank()
    val searching = query.text.trim() != searchState.query
    val historyCleared = stringResource(R.string.search_history_cleared)
    val undoLabel = stringResource(R.string.action_undo)

    // The screen is drawn edge to edge, so the field has to clear the status bar itself.
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(KitsuRadius.XXL),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    viewModel.deactivateSearch()
                    onNavigateBack()
                }) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_arrow_left),
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                    BasicTextField(
                        state = query,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = {
                            viewModel.updateQuery(query.text.toString())
                            viewModel.submitSearch()
                            keyboardController?.hide()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { fieldFocused = it.isFocused },
                    )
                    ReleaseFocusWithKeyboard(fieldFocused)
                }

                // Kept while listening: leaving composition destroys the recogniser mid-sentence.
                if (hasQuery && !isListening) {
                    IconButton(onClick = { setQuery("") }) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_x),
                            contentDescription = stringResource(R.string.action_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    VoiceSearchButton(
                        isListening = isListening,
                        onStartListening = { viewModel.setListening(true) },
                        onStopListening = { viewModel.setListening(false) },
                        onPartialResult = setQuery,
                        onResult = { text ->
                            query.setTextAndPlaceCursorAtEnd(text)
                            viewModel.onVoiceResult(text)
                        },
                        onError = { viewModel.setListening(false) },
                    )
                }

                BadgedBox(
                    badge = {
                        if (advancedFilters.isActive) {
                            Badge { Text("${advancedFilters.activeCount}") }
                        }
                    },
                ) {
                    IconButton(onClick = { showAdvancedFilters = true }) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_list_filter),
                            contentDescription = stringResource(R.string.search_filter_advanced),
                            tint = if (advancedFilters.isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = hasQuery) {
            SearchFilterChips(
                selectedFilter = filter,
                onFilterSelect = viewModel::setFilter,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        AnimatedVisibility(visible = advancedFilters.isActive) {
            ActiveFilterPills(
                filters = advancedFilters,
                onChange = viewModel::updateAdvancedFilters,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        if (showAdvancedFilters) {
            // Facets, history and popular names are collected only where they are shown.
            val facets by viewModel.filterFacets.collectAsStateWithLifecycle()
            facets?.let { (genres, years) ->
                AdvancedSearchFilterSheet(
                    currentFilters = advancedFilters,
                    genres = genres,
                    yearBounds = years,
                    onApply = viewModel::updateAdvancedFilters,
                    onDismiss = { showAdvancedFilters = false },
                    countMatches = if (hasQuery) viewModel::countMatches else null,
                )
            }
        }
        menuComposer?.let { composer ->
            ComposerContextMenu(composer = composer, onDismiss = { menuComposer = null })
        }

        if (hasQuery) {
            val results = searchState.results
            SearchResultsList(
                results = results,
                query = searchState.query,
                searching = searching,
                onTrackClick = { index ->
                    viewModel.submitSearch()
                    val tracks = results.tracks.map { it.track }
                    playerViewModel.playTracks(tracks, index, PlaybackSource.search(searchState.query))
                },
                onLyricsHitClick = { hit ->
                    viewModel.submitSearch()
                    scope.launch { viewModel.trackById(hit.trackId)?.let(playerViewModel::playTrack) }
                },
                onAlbumClick = { album ->
                    viewModel.submitSearch()
                    onAlbumClick(album)
                },
                onArtistClick = { artist ->
                    viewModel.submitSearch()
                    onArtistClick(artist)
                },
                onPlaylistClick = { playlist ->
                    viewModel.submitSearch()
                    onPlaylistClick(playlist)
                },
                onFolderClick = { folder ->
                    viewModel.submitSearch()
                    onFolderClick(folder)
                },
                onComposerClick = { composer ->
                    viewModel.submitSearch()
                    onComposerClick(composer)
                },
                onComposerMenu = { menuComposer = it },
                onComposerPlay = { composer ->
                    viewModel.submitSearch()
                    scope.launch {
                        val ids = viewModel.composerIds(composer)
                        if (ids.isNotEmpty()) playerViewModel.playOrder(ids, 0, PlaybackSource.composer(composer))
                    }
                },
                showAllTracks = showAllTracks,
                showAllAlbums = showAllAlbums,
                showAllArtists = showAllArtists,
                showAllPlaylists = showAllPlaylists,
                showAllFolders = showAllFolders,
                showAllLyrics = showAllLyrics,
                onShowAllTracks = { showAllTracks = true },
                onShowAllAlbums = { showAllAlbums = true },
                onShowAllArtists = { showAllArtists = true },
                onShowAllPlaylists = { showAllPlaylists = true },
                onShowAllFolders = { showAllFolders = true },
                onShowAllLyrics = { showAllLyrics = true },
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
            val popularArtists by viewModel.popularArtists.collectAsStateWithLifecycle()
            val popularComposers by viewModel.popularComposers.collectAsStateWithLifecycle()
            SearchHistoryList(
                recentSearches = recentSearches,
                popularArtists = popularArtists,
                popularComposers = popularComposers,
                onHistoryItemClick = { item ->
                    setQuery(item)
                    viewModel.submitSearch()
                },
                onHistoryItemDelete = viewModel::deleteHistoryItem,
                onClearHistory = {
                    val (commit, undo) = viewModel.clearHistory()
                    ToastManager.undoable(historyCleared, undoLabel, onExpired = commit, onUndo = undo)
                },
                onInsertQuery = setQuery,
                onArtistClick = onArtistClick,
                onComposerClick = onComposerClick,
                onComposerMenu = { menuComposer = it },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}
