package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.StoredReplayGain
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.local.dao.TrackReplayGainDao
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.model.ReplayGainSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.model.TrackGainInfo
import dev.loklifay.kitsu.domain.model.sameGain
import dev.loklifay.kitsu.domain.service.loudness.AlbumTrackLoudness
import dev.loklifay.kitsu.domain.service.loudness.LoudnessHistogram
import dev.loklifay.kitsu.domain.service.loudness.MeasuredLoudness
import dev.loklifay.kitsu.domain.service.loudness.albumLoudness
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Everything the audio sinks need to apply ReplayGain. Written by the service, read on the audio threads,
 * so the sets are immutable values swapped whole.
 */
@Singleton
class ReplayGainState @Inject constructor(
    private val dao: TrackReplayGainDao,
    private val loudnessDao: TrackLoudnessDao,
    private val reader: ReplayGainTagReader,
) {
    @Volatile
    var settings: ReplayGainSettings = ReplayGainSettings()

    /**
     * Window uids of the entries that a same-album neighbour puts on album gain in auto mode.
     * Keyed by uid, as a track can be queued twice with different neighbours.
     */
    @Volatile
    var albumContext: Set<Any> = emptySet()

    private val loads = ConcurrentHashMap<String, Future<ReplayGainValues>>()

    private val _revision = MutableStateFlow(0)

    /**
     * Moves whenever a measurement or a gain tag is stored, or the source changes. Any of these can change
     * the gain of any track of the same album, so a stream already playing asks again.
     */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Set from the preference by the application; the audio threads read it with every request. */
    @Volatile
    var source: LoudnessSource = LoudnessSource.TAGS
        private set

    fun useSource(source: LoudnessSource) {
        if (source == this.source) return
        this.source = source
        onMeasured()
    }

    fun onMeasured() {
        loads.clear()
        _revision.update { it + 1 }
    }

    /** One thread: reads share the same storage and gain nothing from running in parallel. */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "ReplayGain").apply { isDaemon = true }
    }

    /** Starts reading [mediaId]'s tags unless under way already; [path] serves a file outside the library. */
    fun request(mediaId: String, path: String?): Future<ReplayGainValues> = loads.computeIfAbsent(mediaId) {
        executor.submit<ReplayGainValues> {
            try {
                resolve(mediaId, path)
            } finally {
                loads.remove(mediaId)
            }
        }
    }

    /** The tags, or null when they are not read within [timeoutMs]; the read carries on regardless. */
    fun await(load: Future<ReplayGainValues>, timeoutMs: Long): ReplayGainValues? = try {
        load.get(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (_: TimeoutException) {
        null
    } catch (e: ExecutionException) {
        KitsuLog.w(TAG, "Reading ReplayGain failed", e.cause, category = ErrorCategory.PLAYBACK)
        ReplayGainValues.NONE
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    }

    private fun resolve(mediaId: String, path: String?): ReplayGainValues {
        val trackId = mediaId.toLongOrNull()?.takeIf { it > 0 }
            ?: return path?.let { reader.read(File(it)) } ?: ReplayGainValues.NONE
        return describe(trackId)?.values ?: ReplayGainValues.NONE
    }

    /** Blocking. The tags of the file as it is now, read once per version; null for a track no longer there. */
    fun tags(trackId: Long): ReplayGainValues? = dao.lookup(trackId)?.let { tagsOf(trackId, it) }

    /**
     * Blocking. Where the track's gain comes from; null when it has neither tags nor a measurement. Tags
     * without a peak (Opus's R128 has none) take the measured one of the same version of the file.
     */
    fun describe(trackId: Long, source: LoudnessSource = this.source): TrackGainInfo? {
        val row = dao.lookup(trackId) ?: return null
        val tags = tagsOf(trackId, row)
        val track = loudnessDao.track(trackId)?.let { own ->
            own.integratedLufs?.let { MeasuredLoudness(it, own.peak) }
        }
        val trackInTags = track != null && sameGain(tags.trackGainDb, track.replayGainDb)
        if (!tags.isEmpty && (source == LoudnessSource.TAGS || track == null)) {
            val peak = tags.trackPeak ?: track?.peak
            return TrackGainInfo(
                values = tags.copy(trackPeak = peak),
                source = ReplayGainSource.TAGS,
                trackLufs = track?.lufs?.takeIf { trackInTags },
                measurementInTags = trackInTags,
            )
        }
        track ?: return null
        val album = row.albumId?.let { albumOf(it, source) }
        return TrackGainInfo(
            values = ReplayGainValues(track.replayGainDb, track.peak, album?.replayGainDb, album?.peak),
            source = ReplayGainSource.MEASURED,
            trackLufs = track.lufs,
            albumLufs = album?.lufs,
            measurementInTags = trackInTags && sameGain(tags.albumGainDb, album?.replayGainDb),
        )
    }

    /** Blocking. With the measurement trusted first, the album waits for its tagged tracks too. */
    fun albumOf(albumId: Long, source: LoudnessSource = this.source): MeasuredLoudness? = albumLoudness(
        loudnessDao.albumTracks(albumId).map {
            AlbumTrackLoudness(
                tagged = it.tagged && source == LoudnessSource.TAGS,
                measured = it.measured,
                histogram = it.histogram?.let(LoudnessHistogram::decode),
                peak = it.peak,
            )
        },
    )

    /** Stored tags while they still belong to the file; otherwise the file is read and the row replaced. */
    private fun tagsOf(trackId: Long, row: StoredReplayGain): ReplayGainValues {
        row.stored?.let {
            return ReplayGainValues(it.trackGainDb, it.trackPeak, it.albumGainDb, it.albumPeak)
        }
        val tags = row.cueSheet?.takeIf { row.cueTrack > 0 }
            ?.let { sheet -> reader.readCueTrack(File(row.filePath), sheet, row.cueTrack) }
            ?: reader.read(File(row.filePath))
        dao.save(trackId, row.trackDateModified, tags.trackGainDb, tags.trackPeak, tags.albumGainDb, tags.albumPeak)
        return tags
    }

    private companion object {
        const val TAG = "ReplayGainState"
    }
}
