package dev.loklifay.kitsu.service.cast

import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

data class CastWindow(val items: List<MediaItem>, val startIndex: Int)

/**
 * Feeds long lists to a Cast receiver in chunks: the SDK throws on messages past 512 KiB (about 700 tracks)
 * and drops an item added before the receiver reports on the load, so each chunk waits for the last insert.
 */
@UnstableApi
class CastQueueFeeder(private val remote: RemoteCastPlayer) : Player.Listener {

    private sealed interface Step {
        val items: List<MediaItem>

        data class AtEnd(override val items: List<MediaItem>) : Step

        data class AtHead(override val items: List<MediaItem>) : Step

        /** Right behind [anchor], wherever the receiver holds that run of items by then. */
        data class After(val anchor: List<String>, override val items: List<MediaItem>) : Step
    }

    private val steps = ArrayDeque<Step>()

    /** The count the receiver reports once the last piece sent has landed; -1 while nothing is in flight. */
    private var awaitedCount = -1

    /** A new queue: the window goes now, everything after it and then everything before it follows. */
    fun window(items: List<MediaItem>, startIndex: Int): CastWindow {
        clear()
        if (items.size <= WINDOW_SIZE) return CastWindow(items, startIndex)
        val from = (startIndex - WINDOW_BEFORE).coerceIn(0, items.size - WINDOW_SIZE)
        val to = from + WINDOW_SIZE
        items.subList(to, items.size).chunked(CHUNK_SIZE).forEach { steps.addLast(Step.AtEnd(it)) }
        items.subList(0, from).chunked(CHUNK_SIZE).reversed().forEach { steps.addLast(Step.AtHead(it)) }
        return CastWindow(items.subList(from, to), startIndex - from)
    }

    /** Returns the first chunk for the caller to add now; each later chunk goes right behind the one before. */
    fun addition(items: List<MediaItem>): List<MediaItem> {
        if (items.size <= CHUNK_SIZE) return items
        val chunks = items.chunked(CHUNK_SIZE)
        chunks.zipWithNext { anchor, next -> steps.addLast(Step.After(anchor.map { it.mediaId }, next)) }
        awaitedCount = maxOf(awaitedCount, remote.mediaItemCount) + chunks.first().size
        return chunks.first()
    }

    fun clear() {
        steps.clear()
        awaitedCount = -1
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (steps.isEmpty()) return
        val count = remote.mediaItemCount
        val answered = remote.playbackState != Player.STATE_IDLE && count > 0
        if (!answered || count < awaitedCount) return
        val step = steps.removeFirst()
        awaitedCount = if (steps.isEmpty()) -1 else count + step.items.size
        when (step) {
            is Step.AtEnd -> remote.addMediaItems(step.items)

            is Step.AtHead -> remote.addMediaItems(0, step.items)

            is Step.After -> {
                val at = endOfRun(step.anchor)
                if (at == null) remote.addMediaItems(step.items) else remote.addMediaItems(at, step.items)
            }
        }
    }

    /** The index just past the last place the receiver holds [anchor] in a row; null when it holds it nowhere. */
    private fun endOfRun(anchor: List<String>): Int? {
        val ids = Array(remote.mediaItemCount) { remote.getMediaItemAt(it).mediaId }
        val start = (ids.size - anchor.size downTo 0).firstOrNull { start ->
            anchor.indices.all { ids[start + it] == anchor[it] }
        }
        return start?.plus(anchor.size)
    }

    companion object {
        const val WINDOW_SIZE = 200
        const val WINDOW_BEFORE = 50
        const val CHUNK_SIZE = 200
    }
}
