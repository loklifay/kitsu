package dev.loklifay.kitsu.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.MIGRATIONS
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.BookmarkDao
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.dao.EqPresetDao
import dev.loklifay.kitsu.data.local.dao.ErrorLogDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.HiddenTrackDao
import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.QueueDao
import dev.loklifay.kitsu.data.local.dao.QueueSourceDao
import dev.loklifay.kitsu.data.local.dao.RadioStationDao
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.SearchHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.dao.TrackReplayGainDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.util.Constants
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KitsuDatabase =
        Room.databaseBuilder(context, KitsuDatabase::class.java, Constants.DATABASE_NAME)
            .addMigrations(*MIGRATIONS)
            // Destructive only on downgrade; every upgrade path has a migration.
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()

    @Provides fun provideTransactionRunner(db: KitsuDatabase): TransactionRunner = RoomTransactionRunner(db)

    @Provides fun provideTrackDao(db: KitsuDatabase): TrackDao = db.trackDao()

    @Provides fun provideHiddenTrackDao(db: KitsuDatabase): HiddenTrackDao = db.hiddenTrackDao()

    @Provides fun provideTrackStatsDao(db: KitsuDatabase): TrackStatsDao = db.trackStatsDao()

    @Provides fun provideTrackSilenceDao(db: KitsuDatabase): TrackSilenceDao = db.trackSilenceDao()

    @Provides fun provideTrackReplayGainDao(db: KitsuDatabase): TrackReplayGainDao = db.trackReplayGainDao()

    @Provides fun provideTrackLoudnessDao(db: KitsuDatabase): TrackLoudnessDao = db.trackLoudnessDao()

    @Provides fun provideTrackMusicBrainzDao(db: KitsuDatabase): TrackMusicBrainzDao = db.trackMusicBrainzDao()

    @Provides fun provideAlbumDao(db: KitsuDatabase): AlbumDao = db.albumDao()

    @Provides fun provideArtistDao(db: KitsuDatabase): ArtistDao = db.artistDao()

    @Provides fun provideFolderDao(db: KitsuDatabase): FolderDao = db.folderDao()

    @Provides fun providePlaylistDao(db: KitsuDatabase): PlaylistDao = db.playlistDao()

    @Provides fun providePlaybackHistoryDao(db: KitsuDatabase): PlaybackHistoryDao = db.playbackHistoryDao()

    @Provides fun provideSearchHistoryDao(db: KitsuDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides fun provideBookmarkDao(db: KitsuDatabase): BookmarkDao = db.bookmarkDao()

    @Provides fun provideLyricsCacheDao(db: KitsuDatabase): LyricsCacheDao = db.lyricsCacheDao()

    @Provides fun provideLyricsOffsetDao(db: KitsuDatabase): LyricsOffsetDao = db.lyricsOffsetDao()

    @Provides fun provideUserLyricsDao(db: KitsuDatabase): UserLyricsDao = db.userLyricsDao()

    @Provides fun provideScrobbleQueueDao(db: KitsuDatabase): ScrobbleQueueDao = db.scrobbleQueueDao()

    @Provides fun provideErrorLogDao(db: KitsuDatabase): ErrorLogDao = db.errorLogDao()

    @Provides fun provideDeviceProfileDao(db: KitsuDatabase): DeviceProfileDao = db.deviceProfileDao()

    @Provides fun provideQueueDao(db: KitsuDatabase): QueueDao = db.queueDao()

    @Provides fun provideQueueSourceDao(db: KitsuDatabase): QueueSourceDao = db.queueSourceDao()

    @Provides fun provideRadioStationDao(db: KitsuDatabase): RadioStationDao = db.radioStationDao()

    @Provides fun provideEqPresetDao(db: KitsuDatabase): EqPresetDao = db.eqPresetDao()
}
