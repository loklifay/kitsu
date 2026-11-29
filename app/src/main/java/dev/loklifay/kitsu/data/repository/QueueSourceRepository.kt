package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.QueueSourceDao
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.entity.QueueSourceEntity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The long lists a queue holds whole while the player holds a window of each; see [QueueSourceEntity]. */
@Singleton
class QueueSourceRepository @Inject constructor(private val sourceDao: QueueSourceDao) {

    /** A long list the queue is played from; the queue's other lists go. [source] is an encoded `PlaybackSource`. */
    suspend fun replaceSourceLists(queueId: Long, generation: Long, trackIds: LongArray, source: String) =
        sourceDao.replaceSources(QueueSourceEntity(queueId, generation, trackIds.toBytes(), playbackSource = source))

    /** A long list put next or queued beside whatever the queue already holds. */
    suspend fun addSourceList(queueId: Long, generation: Long, trackIds: LongArray, source: String) =
        sourceDao.putSource(QueueSourceEntity(queueId, generation, trackIds.toBytes(), playbackSource = source))

    suspend fun sourceListOf(queueId: Long, generation: Long): SourceList? = sourceDao.sourceOf(queueId, generation)
        ?.let { SourceList(it.generation, it.trackIds.toLongs(), it.shuffleSeed) }

    suspend fun sourceGenerationsOf(queueId: Long): List<Long> = sourceDao.generationsOf(queueId)

    suspend fun storedSourceListsOf(queueId: Long): List<StoredSourceList> = sourceDao.sourcesOf(queueId).map {
        StoredSourceList(
            generation = it.generation,
            trackIds = it.trackIds.toLongs(),
            seed = it.shuffleSeed,
            window = SourceWindow(it.remaining, it.earlier),
            source = it.playbackSource,
        )
    }

    suspend fun putStoredSourceList(queueId: Long, list: StoredSourceList) = sourceDao.putSource(
        QueueSourceEntity(
            queueId = queueId,
            generation = list.generation,
            trackIds = list.trackIds.toBytes(),
            shuffleSeed = list.seed,
            remaining = list.window.remaining,
            earlier = list.window.earlier,
            playbackSource = list.source,
        ),
    )

    suspend fun clearSourceLists(queueId: Long) = sourceDao.clearSources(queueId)

    suspend fun deleteSourceLists(queueId: Long, generations: List<Long>) {
        if (generations.isNotEmpty()) sourceDao.deleteSources(queueId, generations)
    }

    suspend fun setSourceListSeed(queueId: Long, generation: Long, seed: Long?) =
        sourceDao.updateSourceSeed(queueId, generation, seed)

    suspend fun setSourceListWindow(queueId: Long, generation: Long, window: SourceWindow) =
        sourceDao.updateSourceWindow(queueId, generation, window.remaining, window.earlier)

    /** How much of each of the queue's source lists lies outside the player's window, and where it came from. */
    fun observeSourceListWindows(queueId: Long): Flow<Map<Long, SourceListWindow>> =
        sourceDao.observeSourceWindows(queueId).map { rows ->
            rows.associate { row ->
                row.generation to SourceListWindow(SourceWindow(row.remaining, row.earlier), row.playbackSource)
            }
        }
}

/** A source list's [window] outside the player, and the encoded `PlaybackSource` it came from. */
data class SourceListWindow(val window: SourceWindow, val source: String)

/** One of a queue's source lists as stored; [seed] is set while it is walked shuffled. */
class SourceList(val generation: Long, val trackIds: LongArray, val seed: Long?)

/** A [SourceList] with how far the player's window reached into it and the encoded `PlaybackSource` it came from. */
class StoredSourceList(
    val generation: Long,
    val trackIds: LongArray,
    val seed: Long?,
    val window: SourceWindow,
    val source: String,
)

private fun LongArray.toBytes(): ByteArray {
    val buffer = ByteBuffer.allocate(size * Long.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    buffer.asLongBuffer().put(this)
    return buffer.array()
}

private fun ByteArray.toLongs(): LongArray {
    val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
    return LongArray(buffer.remaining()).also(buffer::get)
}
