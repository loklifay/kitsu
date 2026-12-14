package dev.loklifay.kitsu.service.cast

import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** [positionMs] is the start position in the start item; null when the caller sets it. */
data class CastWindow(val items: List<MediaItem>, val startIndex: Int, val positionMs: Long? = null)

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

    /** A sent step and the item count the receiver reports once it has landed. */
    private class Flight(val step: Step, var landsAt: Int)

    private val steps = ArrayDeque<Step>()

    private val inFlight = ArrayDeque<Flight>()

    /** The window being loaded; the receiver's timeline is empty until it answers. */
    private var loading: CastWindow? = null

    private var lastCount = 0

    /** A new queue: the window goes now, everything after it and then everything before it follows. */
    fun window(items: List<MediaItem>, startIndex: Int, positionMs: Long? = null): CastWindow {
        clear()
        if (items.size <= WINDOW_SIZE) return CastWindow(items, startIndex, positionMs).also { loading = it }
        val from = (startIndex - WINDOW_BEFORE).coerceIn(0, items.size - WINDOW_SIZE)
        val to = from + WINDOW_SIZE
        items.subList(to, items.size).chunked(CHUNK_SIZE).forEach { steps.addLast(Step.AtEnd(it)) }
        items.subList(0, from).chunked(CHUNK_SIZE).reversed().forEach { steps.addLast(Step.AtHead(it)) }
        return CastWindow(items.subList(from, to), startIndex - from, positionMs).also { loading = it }
    }

    /** The queue the receiver should end up with: [received] plus the chunks in flight or waiting. */
    fun whole(received: List<MediaItem>, currentIndex: Int): CastWindow {
        val base = loading?.takeIf { received.isEmpty() } ?: CastWindow(received, currentIndex)
        val items = base.items.toMutableList()
        var current = base.startIndex
        for (step in inFlight.filter { it.landsAt > received.size }.map { it.step } + steps) {
            val at = when (step) {
                is Step.AtEnd -> items.size
                is Step.AtHead -> 0
                is Step.After -> endOfRun(step.anchor, items.map { it.mediaId }) ?: items.size
            }
            items.addAll(at, step.items)
            if (at <= current) current += step.items.size
        }
        return CastWindow(items, current, base.positionMs)
    }

    /** Returns the first chunk for the caller to add now; each later chunk goes right behind the one before. */
    fun addition(items: List<MediaItem>): List<MediaItem> {
        if (items.size <= CHUNK_SIZE) return items
        val chunks = items.chunked(CHUNK_SIZE)
        chunks.zipWithNext { anchor, next -> steps.addLast(Step.After(anchor.map { it.mediaId }, next)) }
        lastCount = remote.mediaItemCount
        // The caller's place is unknown here; the end is used if the receiver leaves before the chunk lands.
        send(Step.AtEnd(chunks.first()))
        return chunks.first()
    }

    fun clear() {
        steps.clear()
        inFlight.clear()
        loading = null
        lastCount = 0
    }

    private fun send(step: Step) {
        inFlight.addLast(
            Flight(step, landsAt = maxOf(inFlight.lastOrNull()?.landsAt ?: 0, lastCount) + step.items.size),
        )
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val count = remote.mediaItemCount
        if (count == 0 && lastCount > 0) return clear()
        // Removed items lower the count a chunk in flight is awaited at.
        val removed = (lastCount - count).coerceAtLeast(0)
        inFlight.forEach { it.landsAt -= removed }
        lastCount = count
        val answered = remote.playbackState != Player.STATE_IDLE && count > 0
        if (!answered) return
        loading = null
        inFlight.removeAll { it.landsAt <= count }
        if (inFlight.isNotEmpty()) return
        val step = steps.removeFirstOrNull() ?: return
        send(step)
        when (step) {
            is Step.AtEnd -> remote.addMediaItems(step.items)

            is Step.AtHead -> remote.addMediaItems(0, step.items)

            is Step.After -> {
                val at = endOfRun(step.anchor, List(count) { remote.getMediaItemAt(it).mediaId })
                if (at == null) remote.addMediaItems(step.items) else remote.addMediaItems(at, step.items)
            }
        }
    }

    /** The index just past the last run of [anchor] in [ids]; null when there is none. */
    private fun endOfRun(anchor: List<String>, ids: List<String>): Int? {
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
