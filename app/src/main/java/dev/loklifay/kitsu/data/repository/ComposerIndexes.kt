package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.DefaultDispatcher
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/** One [ComposerIndex] of the library for every screen and search that splits composer tags. */
@Singleton
class ComposerIndexes @Inject constructor(
    trackDao: TrackDao,
    @ApplicationScope scope: CoroutineScope,
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
) {

    // Stopped, it drops its replay too: a late subscriber must not start from a library long gone.
    private val index: Flow<ComposerIndex> = trackDao.observeComposerRows()
        .distinctUntilChanged()
        .map(::ComposerIndex)
        .flowOn(defaultDispatcher)
        .shareIn(
            scope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS, replayExpirationMillis = 0),
            replay = 1,
        )

    fun composers(): Flow<List<ComposerWithCount>> = index.map { it.composersBySortName }

    /** The tags that name [composer] in any spelling, re-read as the library's composer tags change. */
    fun tagsNaming(composer: String): Flow<List<String>> = index.map { it.tagsNaming(composer) }.distinctUntilChanged()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
