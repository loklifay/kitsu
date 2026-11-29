package dev.loklifay.kitsu.domain.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * "Reset artwork": references cleared, downloaded files deleted, then a forced rescan.
 * Runs on the application scope so leaving the settings screen does not cancel it half-done.
 */
@Singleton
class ArtworkReset @Inject constructor(
    private val playlistCovers: PlaylistCoverService,
    private val trackDao: TrackDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val remoteArtwork: RemoteArtworkService,
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun start() = scope.launch(ioDispatcher) {
        // Rows are cleared before clearDownloaded() deletes the files they point at.
        playlistCovers.adoptBorrowedCovers()
        trackDao.clearAllArtwork()
        albumDao.clearAllArtwork()
        artistDao.clearAllArtwork()
        remoteArtwork.clearDownloaded()
        // The cleared artworkUri keeps the scanner's `existingTrack.artworkUri ?: artworkUri` fallback empty.
        MediaScanWorker.enqueueUserScan(context, forceUpdateMetadata = true)
    }
}
