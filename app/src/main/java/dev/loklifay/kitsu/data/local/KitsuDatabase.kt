package dev.loklifay.kitsu.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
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
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.local.entity.LyricsFtsEntity
import dev.loklifay.kitsu.data.local.entity.LyricsOffsetEntity
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.local.entity.QueueSourceEntity
import dev.loklifay.kitsu.data.local.entity.QueueStateEntity
import dev.loklifay.kitsu.data.local.entity.QueueTrackEntity
import dev.loklifay.kitsu.data.local.entity.RadioStationEntity
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.local.entity.SearchHistoryEntity
import dev.loklifay.kitsu.data.local.entity.TrackArtistEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackFtsEntity
import dev.loklifay.kitsu.data.local.entity.TrackLoudnessEntity
import dev.loklifay.kitsu.data.local.entity.TrackMusicBrainzEntity
import dev.loklifay.kitsu.data.local.entity.TrackReplayGainEntity
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity

@Database(
    entities = [
        TrackEntity::class,
        TrackFtsEntity::class,
        TrackStatsEntity::class,
        TrackSilenceEntity::class,
        TrackReplayGainEntity::class,
        TrackLoudnessEntity::class,
        TrackMusicBrainzEntity::class,
        LyricsOffsetEntity::class,
        UserLyricsEntity::class,
        AlbumEntity::class,
        ArtistEntity::class,
        // Must follow TrackEntity and ArtistEntity, whose rows its foreign keys point at.
        TrackArtistEntity::class,
        FolderEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        PlaybackHistoryEntity::class,
        SearchHistoryEntity::class,
        AudioBookmarkEntity::class,
        LyricsCacheEntity::class,
        // Must follow LyricsCacheEntity: Room emits tables in this order, and an FTS entity's
        // content-sync triggers reference the content table, so a fresh install fails if it is
        // created first.
        LyricsFtsEntity::class,
        ScrobbleQueueEntity::class,
        ErrorLogEntity::class,
        DeviceProfileEntity::class,
        QueueEntity::class,
        // Must follow QueueEntity and TrackEntity, whose rows its foreign keys point at.
        QueueTrackEntity::class,
        QueueStateEntity::class,
        QueueSourceEntity::class,
        RadioStationEntity::class,
        EqPresetEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3, spec = LyricsVersionsMigration::class),
        AutoMigration(from = 3, to = 4, spec = HistoryPlaysMigration::class),
        AutoMigration(from = 4, to = 5, spec = FileYearMigration::class),
    ],
)
abstract class KitsuDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun hiddenTrackDao(): HiddenTrackDao
    abstract fun trackStatsDao(): TrackStatsDao
    abstract fun trackSilenceDao(): TrackSilenceDao
    abstract fun trackReplayGainDao(): TrackReplayGainDao
    abstract fun trackLoudnessDao(): TrackLoudnessDao
    abstract fun trackMusicBrainzDao(): TrackMusicBrainzDao
    abstract fun albumDao(): AlbumDao
    abstract fun artistDao(): ArtistDao
    abstract fun folderDao(): FolderDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun lyricsOffsetDao(): LyricsOffsetDao
    abstract fun userLyricsDao(): UserLyricsDao
    abstract fun scrobbleQueueDao(): ScrobbleQueueDao
    abstract fun errorLogDao(): ErrorLogDao
    abstract fun deviceProfileDao(): DeviceProfileDao

    abstract fun queueDao(): QueueDao
    abstract fun queueSourceDao(): QueueSourceDao

    abstract fun radioStationDao(): RadioStationDao

    abstract fun eqPresetDao(): EqPresetDao
}
