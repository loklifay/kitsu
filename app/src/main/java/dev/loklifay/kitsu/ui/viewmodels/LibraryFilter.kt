package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/** What a search row narrows a list by, shared by all tabs. It stays in Kotlin because SQLite folds ASCII only. */
internal fun Track.matchesFilter(query: String): Boolean = title.contains(query, ignoreCase = true) ||
    artist.contains(query, ignoreCase = true) ||
    album?.contains(query, ignoreCase = true) == true

internal fun Album.matchesFilter(query: String): Boolean =
    name.contains(query, ignoreCase = true) || artist?.contains(query, ignoreCase = true) == true

internal fun Artist.matchesFilter(query: String): Boolean = name.contains(query, ignoreCase = true)

internal fun Folder.matchesFilter(query: String): Boolean = name.contains(query, ignoreCase = true)

internal fun GenreWithCount.matchesFilter(query: String): Boolean = genre.contains(query, ignoreCase = true)

internal fun ComposerWithCount.matchesFilter(query: String): Boolean = name.contains(query, ignoreCase = true)

internal fun Playlist.matchesFilter(query: String): Boolean =
    name.contains(query, ignoreCase = true) || description?.contains(query, ignoreCase = true) == true

/** The list narrowed by [query]; a blank query returns the list itself. */
internal inline fun <T> List<T>.narrowedBy(query: String, matches: (T, String) -> Boolean): List<T> =
    if (query.isBlank()) this else filter { matches(it, query.trim()) }

/**
 * The query a list follows, as opposed to the one the field shows.
 * A rebuild waits until typing stops; an emptied field applies at once.
 */
@OptIn(FlowPreview::class)
internal fun Flow<String>.settledQuery(): Flow<String> =
    debounce { query -> if (query.isEmpty()) 0L else FILTER_DEBOUNCE_MS }.distinctUntilChanged()

private const val FILTER_DEBOUNCE_MS = 150L
