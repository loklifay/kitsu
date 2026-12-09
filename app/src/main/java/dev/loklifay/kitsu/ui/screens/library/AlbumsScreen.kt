package dev.loklifay.kitsu.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import dev.loklifay.kitsu.domain.model.ComposerSortMode
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.GenreSortMode
import dev.loklifay.kitsu.ui.components.common.CountPill
import dev.loklifay.kitsu.ui.components.common.FieldButton
import dev.loklifay.kitsu.ui.components.common.FloatingSearchField
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.rememberHideOnScroll
import dev.loklifay.kitsu.ui.components.navigation.FloatingTabBar
import dev.loklifay.kitsu.ui.components.navigation.NavTabHighlight
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.ComposerContextMenu
import dev.loklifay.kitsu.ui.screens.library.components.FolderContextMenu
import dev.loklifay.kitsu.ui.screens.library.components.LibraryCollectionMenu
import dev.loklifay.kitsu.ui.screens.settings.components.LibraryScopeConfirmation
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.LibraryScopeViewModel
import dev.loklifay.kitsu.ui.viewmodels.LibraryViewModel
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.ScopeChange
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import kotlinx.coroutines.launch

/** The floating tab bar and search row the lists scroll under. */
private val TAB_TOP_PADDING = 112.dp

/** What is left above the rail once the floating header has slid away. */
private val COLLAPSED_RAIL_TOP = 8.dp

/** How far a list must be pulled past its side before the neighbouring library category opens. */
private val CATEGORY_SWIPE_THRESHOLD = 96.dp

/** The composers tab comes last and only while some track names a composer. */
private val TAB_TITLE_RES = listOf(
    R.string.tab_albums,
    R.string.tab_artists,
    R.string.tab_folders,
    R.string.tab_genres,
    R.string.tab_composers,
)

/** The search field filters the open tab, in [TAB_TITLE_RES] order. */
private val SEARCH_HINT_RES = listOf(
    R.string.library_search_albums,
    R.string.library_search_artists,
    R.string.library_search_folders,
    R.string.library_search_genres,
    R.string.library_search_composers,
)

private const val ALBUMS_PAGE = 0
private const val ARTISTS_PAGE = 1
private const val FOLDERS_PAGE = 2
private const val GENRES_PAGE = 3
private const val COMPOSERS_PAGE = 4

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun AlbumsScreen(
    onAlbumClick: (Album) -> Unit = {},
    onArtistClick: (Artist) -> Unit = {},
    onFolderClick: (Folder) -> Unit = {},
    onGenreClick: (String) -> Unit = {},
    onComposerClick: (String) -> Unit = {},
    onNavigateToArtist: (Long) -> Unit = {},
    initialPage: Int = 0,
    onSwipeToPrevCategory: () -> Unit = {},
    onSwipeToNextCategory: () -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    scopeViewModel: LibraryScopeViewModel = hiltViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
) {
    val alphabetBarMode = AlphabetBarMode.fromKey(
        settingsViewModel.appearancePreferences.collectAsStateWithLifecycle().value.alphabetBarMode,
    )

    val scopePending by scopeViewModel.pending.collectAsStateWithLifecycle()
    val scopeBackupResult by scopeViewModel.backupResult.collectAsStateWithLifecycle()
    val albumSort by viewModel.albumSort.collectAsStateWithLifecycle()
    val albumsGridView by viewModel.albumsGridView.collectAsStateWithLifecycle()
    val artistSort by viewModel.artistSort.collectAsStateWithLifecycle()
    val folderSort by viewModel.folderSort.collectAsStateWithLifecycle()
    val genreSort by viewModel.genreSort.collectAsStateWithLifecycle()
    val composerSort by viewModel.composerSort.collectAsStateWithLifecycle()
    val hasComposers = viewModel.composers.collectAsStateWithLifecycle().value.isNotEmpty()
    val tabCount = if (hasComposers) TAB_TITLE_RES.size else COMPOSERS_PAGE
    val foldersAsTree by viewModel.foldersAsTree.collectAsStateWithLifecycle()

    var menuSubject by remember { mutableStateOf<MenuSubject?>(null) }
    var menuFolder by remember { mutableStateOf<FolderMenuTarget?>(null) }
    var showSortSheet by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    // The field owns its text: a round trip through a StateFlow is asynchronous and drops fast keystrokes.
    // Seeded from the ViewModel so a rotation keeps the query.
    var searchQuery by remember { mutableStateOf(viewModel.filterQuery.value) }
    val onQueryChange: (String) -> Unit = { query ->
        searchQuery = query
        viewModel.setFilterQuery(query)
    }
    BackHandler(enabled = searchQuery.isNotEmpty()) { onQueryChange("") }

    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, tabCount - 1),
        pageCount = { tabCount },
    )
    val scope = rememberCoroutineScope()

    val searching = searchQuery.isNotBlank()
    val header = rememberHideOnScroll()
    val motion = currentMotion()

    // The rail follows the floating header and reaches the top once it has slid away.
    val animatedRailTop by animateDpAsState(
        targetValue = if (header.visible) TAB_TOP_PADDING else COLLAPSED_RAIL_TOP,
        animationSpec = motion.spec(spring(stiffness = Spring.StiffnessMedium)),
        label = "rail_top_padding",
    )
    val swipeThresholdPx = with(LocalDensity.current) { CATEGORY_SWIPE_THRESHOLD.toPx() }
    val currentOnPrev by rememberUpdatedState(onSwipeToPrevCategory)
    val currentOnNext by rememberUpdatedState(onSwipeToNextCategory)
    val boundaryScrollConnection = remember(swipeThresholdPx) {
        object : NestedScrollConnection {
            var accumulatedX = 0f
            var triggered = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || triggered) return Offset.Zero
                accumulatedX += available.x
                if (accumulatedX > swipeThresholdPx) {
                    triggered = true
                    currentOnPrev()
                }
                if (accumulatedX < -swipeThresholdPx) {
                    triggered = true
                    currentOnNext()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                accumulatedX = 0f
                triggered = false
                return Velocity.Zero
            }
        }
    }

    val tabTitles = TAB_TITLE_RES.take(tabCount).map { stringResource(it) }

    // The sheet belongs to the tab it was opened from; swiping away has to take it along.
    LaunchedEffect(pagerState.currentPage) { showSortSheet = false }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(header.connection)
            .nestedScroll(boundaryScrollConnection),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                ALBUMS_PAGE -> AlbumsTab(
                    albums = viewModel.displayAlbums.collectAsStateWithLifecycle().value,
                    onAlbumClick = onAlbumClick,
                    onAlbumLongClick = { menuSubject = MenuSubject.OfAlbum(it) },
                    gridView = albumsGridView,
                    topPadding = TAB_TOP_PADDING,
                    railTopPadding = animatedRailTop,
                    onAtTopChange = { header.atTop = it },
                    alphabetBarMode = alphabetBarMode,
                    onLetterChange = trackActionsViewModel::selectionFeedback,
                    // The rail follows whatever the sort orders by, in either layout.
                    indexLabel = when (albumSort.mode) {
                        AlbumSortMode.NAME -> { album -> album.sortName ?: album.name }
                        AlbumSortMode.ARTIST -> { album -> album.artistSortName ?: album.artist.orEmpty() }
                        else -> null
                    },
                    searchActive = searching,
                )

                ARTISTS_PAGE -> ArtistsTab(
                    artists = viewModel.displayArtists.collectAsStateWithLifecycle().value,
                    onArtistClick = onArtistClick,
                    onArtistLongClick = { menuSubject = MenuSubject.OfArtist(it) },
                    topPadding = TAB_TOP_PADDING,
                    railTopPadding = animatedRailTop,
                    onAtTopChange = { header.atTop = it },
                    alphabetBarMode = alphabetBarMode,
                    onLetterChange = trackActionsViewModel::selectionFeedback,
                    sortedByName = artistSort.mode == ArtistSortMode.NAME,
                    searchActive = searching,
                )

                FOLDERS_PAGE -> {
                    // While searching, every matching folder is listed flat, wherever it sits in the tree.
                    val tree = foldersAsTree && !searching
                    FoldersTab(
                        folders = viewModel.displayFolders.collectAsStateWithLifecycle().value.takeUnless { tree },
                        roots = viewModel.folderRoots.collectAsStateWithLifecycle().value.takeIf { tree },
                        covers = if (tree) emptyMap() else viewModel.folderCovers.collectAsStateWithLifecycle().value,
                        onFolderClick = onFolderClick,
                        onFolderMenu = { folder, nested -> menuFolder = FolderMenuTarget(folder, nested) },
                        topPadding = TAB_TOP_PADDING,
                        railTopPadding = animatedRailTop,
                        onAtTopChange = { header.atTop = it },
                        alphabetBarMode = alphabetBarMode,
                        onLetterChange = trackActionsViewModel::selectionFeedback,
                        sortedByName = folderSort.mode == FolderSortMode.NAME,
                        searchActive = searching,
                    )
                }

                GENRES_PAGE -> GenresTab(
                    genres = viewModel.displayGenres.collectAsStateWithLifecycle().value,
                    onGenreClick = onGenreClick,
                    onGenreMenu = { menuSubject = MenuSubject.OfGenre(it.genre) },
                    searchActive = searching,
                    topPadding = TAB_TOP_PADDING,
                    railTopPadding = animatedRailTop,
                    onAtTopChange = { header.atTop = it },
                    alphabetBarMode = alphabetBarMode,
                    onLetterChange = trackActionsViewModel::selectionFeedback,
                    sortedByName = genreSort.mode == GenreSortMode.NAME,
                )

                else -> ComposersTab(
                    composers = viewModel.displayComposers.collectAsStateWithLifecycle().value,
                    onComposerClick = onComposerClick,
                    onComposerMenu = { menuSubject = MenuSubject.OfComposer(it.name) },
                    topPadding = TAB_TOP_PADDING,
                    railTopPadding = animatedRailTop,
                    onAtTopChange = { header.atTop = it },
                    alphabetBarMode = alphabetBarMode,
                    onLetterChange = trackActionsViewModel::selectionFeedback,
                    sortedByName = composerSort.mode == ComposerSortMode.NAME,
                )
            }
        }

        Column(modifier = Modifier.align(Alignment.TopCenter)) {
            AnimatedVisibility(
                visible = header.visible,
                enter = motion.enter(
                    slideInVertically(
                        initialOffsetY = { -it },
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    ) + fadeIn(),
                ),
                exit = motion.exit(
                    slideOutVertically(
                        targetOffsetY = { -it },
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    ) + fadeOut(),
                ),
            ) {
                Column {
                    FloatingTabBar(
                        tabs = tabTitles,
                        selectedIndex = pagerState.currentPage,
                        onTabSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
                        icons = TAB_ICONS.take(tabCount),
                        pagePosition = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                        highlight = NavTabHighlight.fromKey(
                            settingsViewModel.appearancePreferences.collectAsStateWithLifecycle().value.navTabHighlight,
                        ),
                    )

                    FloatingSearchField(
                        query = searchQuery,
                        onQueryChange = onQueryChange,
                        placeholder = stringResource(SEARCH_HINT_RES[pagerState.currentPage]),
                        onFocusChange = { isSearchFocused = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 4.dp),
                    ) {
                        // Only albums have two layouts; the other three tabs are lists already.
                        if (pagerState.currentPage == ALBUMS_PAGE) {
                            FieldButton(
                                icon = if (albumsGridView) {
                                    Lucide.drawable.lucide_ic_list_music
                                } else {
                                    Lucide.drawable.lucide_ic_layout_grid
                                },
                                contentDescription = stringResource(R.string.action_view_mode),
                                onClick = viewModel::toggleAlbumsGridView,
                            )
                        }
                        FieldButton(
                            icon = when (pagerState.currentPage) {
                                ALBUMS_PAGE -> sortIcon(albumSort.mode)
                                ARTISTS_PAGE -> sortIcon(artistSort.mode)
                                FOLDERS_PAGE -> sortIcon(folderSort.mode)
                                GENRES_PAGE -> sortIcon(genreSort.mode)
                                else -> sortIcon(composerSort.mode)
                            },
                            contentDescription = stringResource(R.string.action_sort),
                            active = showSortSheet,
                            onClick = { showSortSheet = true },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isSearchFocused && header.visible && !showSortSheet,
                enter = motion.enter(
                    slideInVertically(
                        initialOffsetY = { -it },
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    ) + fadeIn(),
                ),
                exit = motion.exit(
                    slideOutVertically(
                        targetOffsetY = { -it },
                        animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    ) + fadeOut(),
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    // Only the open tab's list and count are read, so the other tabs stay unsubscribed.
                    val (plural, count) = when (pagerState.currentPage) {
                        ALBUMS_PAGE -> R.plurals.albums_count to if (searching) {
                            viewModel.displayAlbums.collectAsStateWithLifecycle().value.size
                        } else {
                            viewModel.albumCount.collectAsStateWithLifecycle().value
                        }

                        ARTISTS_PAGE -> R.plurals.artists_count to if (searching) {
                            viewModel.displayArtists.collectAsStateWithLifecycle().value.size
                        } else {
                            viewModel.artistCount.collectAsStateWithLifecycle().value
                        }

                        FOLDERS_PAGE -> R.plurals.folders_count to if (searching) {
                            viewModel.displayFolders.collectAsStateWithLifecycle().value.size
                        } else {
                            viewModel.folderCount.collectAsStateWithLifecycle().value
                        }

                        GENRES_PAGE ->
                            R.plurals.genres_count to
                                viewModel.displayGenres.collectAsStateWithLifecycle().value.size

                        else ->
                            R.plurals.composers_count to
                                viewModel.displayComposers.collectAsStateWithLifecycle().value.size
                    }
                    CountPill(
                        text = pluralStringResource(plural, count, count),
                        modifier = Modifier.padding(end = 20.dp, top = 2.dp),
                    )
                }
            }
        }
    }

    if (showSortSheet) {
        val dismiss = { showSortSheet = false }
        when (pagerState.currentPage) {
            ALBUMS_PAGE -> LibrarySortSheet(albumSort, albumSortOptions(), viewModel::setAlbumSort, dismiss)

            ARTISTS_PAGE -> LibrarySortSheet(artistSort, artistSortOptions(), viewModel::setArtistSort, dismiss)

            FOLDERS_PAGE -> LibrarySortSheet(
                sort = folderSort,
                options = folderSortOptions(),
                onSort = viewModel::setFolderSort,
                onDismiss = dismiss,
                extraContent = { FolderViewChips(tree = foldersAsTree, onChange = viewModel::setFoldersAsTree) },
            )

            GENRES_PAGE -> LibrarySortSheet(genreSort, genreSortOptions(), viewModel::setGenreSort, dismiss)

            else -> LibrarySortSheet(composerSort, composerSortOptions(), viewModel::setComposerSort, dismiss)
        }
    }

    LibraryScopeConfirmation(
        pending = scopePending,
        backupResult = scopeBackupResult,
        onConfirm = scopeViewModel::confirm,
        onDismiss = scopeViewModel::dismiss,
        onBackupResultShow = scopeViewModel::clearBackupResult,
    )

    when (val subject = menuSubject) {
        null -> Unit

        is MenuSubject.OfComposer -> ComposerContextMenu(subject.composer, onDismiss = { menuSubject = null })

        else -> LibraryCollectionMenu(
            subject = subject,
            onDismiss = { menuSubject = null },
            onGoToArtist = onNavigateToArtist,
        )
    }

    menuFolder?.let { target ->
        FolderContextMenu(
            folder = target.folder,
            hasSubfolders = target.hasSubfolders,
            onDismiss = { menuFolder = null },
            onExclude = { scopeViewModel.propose(ScopeChange.ExcludeFolder(target.folder.path)) },
        )
    }
}

private class FolderMenuTarget(val folder: Folder, val hasSubfolders: Boolean)

@Composable
private fun FolderViewChips(tree: Boolean, onChange: (Boolean) -> Unit) {
    Column {
        GroupLabel(stringResource(R.string.folders_view), modifier = Modifier.padding(bottom = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            KitsuChip(
                label = stringResource(R.string.folders_view_tree),
                selected = tree,
                onClick = { onChange(true) },
                icon = Lucide.drawable.lucide_ic_folder_tree,
                role = Role.RadioButton,
            )
            KitsuChip(
                label = stringResource(R.string.folders_view_flat),
                selected = !tree,
                onClick = { onChange(false) },
                icon = Lucide.drawable.lucide_ic_list,
                role = Role.RadioButton,
            )
        }
    }
}

private val TAB_ICONS = listOf(
    Lucide.drawable.lucide_ic_disc_3,
    Lucide.drawable.lucide_ic_user_round,
    Lucide.drawable.lucide_ic_folder,
    Lucide.drawable.lucide_ic_guitar,
    Lucide.drawable.lucide_ic_feather,
)
