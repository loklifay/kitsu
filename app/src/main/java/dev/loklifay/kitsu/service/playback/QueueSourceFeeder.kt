package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.QueueSequence
import dev.loklifay.kitsu.domain.model.WindowEntry
import dev.loklifay.kitsu.domain.model.WindowLimits
import dev.loklifay.kitsu.domain.model.orderWithRun
import dev.loklifay.kitsu.domain.model.planTrim
import dev.loklifay.kitsu.domain.model.planWindow
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.playbackOrder
import dev.loklifay.kitsu.service.removeRuns
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds a long queue as a window around the playing item (100 000 items cost some 300 MB across session and ExoPlayer);
 * see [planWindow] and [planTrim]. A shuffled list is walked in a seeded permutation that the player's order follows.
 */
@UnstableApi
@ServiceScoped
class QueueSourceFeeder @Inject constructor(
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val trackDao: TrackDao,
    private val items: QueueItems,
    private val castCoordinator: CastCoordinator,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    /** The source lists read so far, by generation; each is read once. */
    private val walks = mutableMapOf<Long, Walk>()

    private val pendingAdds = ArrayDeque<PendingAdd>()

    private var job: Job? = null
    private var again = false

    private val playerListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) schedule()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = schedule()

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = schedule()

        override fun onRepeatModeChanged(repeatMode: Int) = schedule()

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (castCoordinator.isCasting) schedule()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        schedule()
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        job?.cancel()
        job = null
        host = null
        walks.clear()
        pendingAdds.clear()
    }

    /** The app played a new source list; the item it started is already playing. */
    fun sourceChanged() {
        walks.clear()
        schedule()
    }

    /** The app wrote the list [generation] to play right after the current item ([next]) or after everything. */
    fun addSource(generation: Long, next: Boolean) {
        pendingAdds.addLast(PendingAdd(generation, next))
        schedule()
    }

    /** One pass at a time; a change during one runs another after it, so changes are never lost. */
    private fun schedule() {
        if (job?.isActive == true) {
            again = true
            return
        }
        job = scope.launch {
            do {
                again = false
                step()
            } while (again)
        }
    }

    private suspend fun step() {
        val host = host ?: return
        val player = host.sessionPlayer
        // A receiver drops what is added before it has reported on the load (see CastQueueFeeder).
        if (castCoordinator.isCasting && player.playbackState == Player.STATE_IDLE) return
        val pending = pendingAdds.removeFirstOrNull()
        if (pending != null) {
            add(host, pending)
            again = true
        } else {
            tend(host)
        }
    }

    /** Grows the lists in the player where play nears their ends, else lets the far past go. */
    private suspend fun tend(host: PlaybackHost) {
        val player = host.sessionPlayer
        val present = walksInPlayer(player)
        val unwalked = present.firstOrNull { player.shuffleModeEnabled != (it.sequence.seed != null) }
        if (unwalked != null) return rewalk(host, unwalked)
        val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
        val current = order.indexOf(player.currentMediaItemIndex)
        if (present.isEmpty() || current < 0) return
        val marks = order.map { index ->
            player.getMediaItemAt(index).let { it.sourceGeneration() to it.sourcePosition() }
        }
        // Several lists cannot all wrap round: the first would hold back the ones after it for good.
        val cyclic = present.size == 1 && isCyclic(host)
        val plans = present.map { walk ->
            walk to planWindow(entriesOf(order, marks) { it == walk.generation }, current, walk.sequence, cyclic)
        }
        plans.forEach { (walk, plan) -> record(walk, SourceWindow(plan.remaining, plan.earlier)) }
        // One change per pass: each moves the timeline, and the next pass plans on the new one.
        val growth = plans.firstOrNull { it.second.append.isNotEmpty() }
            ?.let { (walk, plan) -> Growth(walk, plan.append, plan.appendAfter, before = false) }
            ?: plans.firstOrNull { it.second.prepend.isNotEmpty() }
                ?.let { (walk, plan) -> Growth(walk, plan.prepend, plan.prependBefore, before = true) }
        if (growth != null) {
            insert(host, growth, cyclic)
        } else {
            val known = present.mapTo(HashSet()) { it.generation }
            player.removeRuns(planTrim(entriesOf(order, marks) { it in known }, current))
        }
    }

    /** The queue in playback order, each item with its source position when [belongs] takes its generation. */
    private fun entriesOf(order: List<Int>, marks: List<Pair<Long?, Int?>>, belongs: (Long) -> Boolean) =
        order.mapIndexed { at, index ->
            val (generation, position) = marks[at]
            WindowEntry(index, position?.takeIf { generation != null && belongs(generation) })
        }

    private suspend fun record(walk: Walk, window: SourceWindow) {
        if (window == walk.window) return
        walk.window = window
        sources.setSourceListWindow(walk.queueId, walk.generation, window)
    }

    /** The stored lists the player's items come from, in playback order; a list no longer stored is none. */
    private suspend fun walksInPlayer(player: Player): List<Walk> {
        val generations = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            .mapNotNullTo(LinkedHashSet()) { player.getMediaItemAt(it).sourceGeneration() }
        return generations.mapNotNull { walkFor(it) }
    }

    private suspend fun walkFor(generation: Long): Walk? {
        walks[generation]?.let { return it }
        val queueId = queues.activeQueueId()
        val stored = sources.sourceListOf(queueId, generation) ?: return null
        val sequence = withContext(ioDispatcher) { QueueSequence(stored.trackIds, stored.seed) }
        return Walk(queueId, generation, sequence).also { walks[generation] = it }
    }

    /**
     * Puts the head of a newly written list after the playing item or at the end, in both the timeline
     * and playback order. Lists with no items left in the player are dropped on the way.
     */
    private suspend fun add(host: PlaybackHost, pending: PendingAdd) {
        val player = host.sessionPlayer
        val queueId = queues.activeQueueId()
        val stored = sources.sourceListOf(queueId, pending.generation) ?: return
        val seed = if (player.shuffleModeEnabled) Random.nextLong() else null
        if (seed != null) sources.setSourceListSeed(queueId, pending.generation, seed)
        val sequence = withContext(ioDispatcher) { QueueSequence(stored.trackIds, seed) }
        val walk = Walk(queueId, pending.generation, sequence).also { walks[it.generation] = it }
        val head = (0 until minOf(sequence.size, HEAD_STEPS)).toList()
        val loaded = loadStretch(walk, head, before = false, cyclic = false)
        if (loaded.isNotEmpty()) {
            val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            val count = player.mediaItemCount
            val after = if (pending.next) {
                player.currentMediaItemIndex.takeIf { count > 0 }
            } else {
                order.lastOrNull()
            }
            val at = if (pending.next && count > 0) player.currentMediaItemIndex + 1 else count
            player.addMediaItems(at, loaded)
            if (after != null && player.shuffleModeEnabled && !castCoordinator.isCasting) {
                val runOrder = orderWithRun(order, at, loaded.size, after, before = false)
                host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(runOrder, Random.nextLong()))
            }
        }
        dropAbsentLists(player, queueId)
    }

    private suspend fun dropAbsentLists(player: Player, queueId: Long) {
        val present = (0 until player.mediaItemCount)
            .mapNotNullTo(HashSet()) { player.getMediaItemAt(it).sourceGeneration() }
        val absent = sources.sourceGenerationsOf(queueId).filterNot { it in present }
        absent.forEach(walks::remove)
        sources.deleteSourceLists(queueId, absent)
    }

    /**
     * The shuffle switch moved: the list is walked anew from its anchor (the playing item, else the
     * list's first in playback order), and what the old walk put around the anchor goes.
     */
    private suspend fun rewalk(host: PlaybackHost, old: Walk) {
        val player = host.sessionPlayer
        val seed = if (player.shuffleModeEnabled) Random.nextLong() else null
        sources.setSourceListSeed(old.queueId, old.generation, seed)
        val sequence = withContext(ioDispatcher) { QueueSequence(old.sequence.ids, seed) }
        walks[old.generation] = Walk(old.queueId, old.generation, sequence)
        val own = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            .filter { player.getMediaItemAt(it).sourceGeneration() == old.generation }
        val anchor = player.currentMediaItemIndex.takeIf { it in own } ?: own.firstOrNull()
        player.removeRuns(own.filter { it != anchor })
        if (player.shuffleModeEnabled && !castCoordinator.isCasting) {
            val count = host.exoPlayer.mediaItemCount
            host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(IntArray(count) { it }, Random.nextLong()))
        }
        again = true
    }

    /** Loads the steps of [growth] and puts them next to its anchor, in the timeline and in playback order alike. */
    private suspend fun insert(host: PlaybackHost, growth: Growth, cyclic: Boolean) {
        val anchor = growth.anchor
        val before = growth.before
        val player = host.sessionPlayer
        val anchorItem = player.getMediaItemAt(anchor)
        val loaded = loadStretch(growth.walk, growth.steps, before, cyclic)
        // The timeline may have moved while the rows were read; the next pass plans on what is there.
        if (anchor >= player.mediaItemCount || player.getMediaItemAt(anchor) != anchorItem) {
            again = true
            return
        }
        if (loaded.isEmpty()) return
        val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
        val at = if (before) anchor else anchor + 1
        player.addMediaItems(at, loaded)
        if (player.shuffleModeEnabled && !castCoordinator.isCasting) {
            val runOrder = orderWithRun(order, at, loaded.size, anchor, before)
            host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(runOrder, Random.nextLong()))
        }
    }

    /** [steps] of the walk as items; a stretch whose tracks were all deleted since is passed over for the next. */
    private suspend fun loadStretch(walk: Walk, steps: List<Int>, before: Boolean, cyclic: Boolean): List<MediaItem> {
        var stretch = steps
        var loaded = load(walk, stretch)
        repeat(MAX_EMPTY_STRETCHES) {
            if (loaded.isNotEmpty()) return loaded
            stretch = stretchBeyond(stretch, before, walk.sequence.size, cyclic) ?: return loaded
            loaded = load(walk, stretch)
        }
        return loaded
    }

    private suspend fun load(walk: Walk, steps: List<Int>): List<MediaItem> = withContext(ioDispatcher) {
        val positions = steps.map(walk.sequence::positionAt)
        val ids = positions.map { walk.sequence.ids[it] }
        val rows = ids.distinct().chunked(ID_CHUNK).flatMap { trackDao.getTracksByIds(it) }.associateBy { it.id }
        positions.zip(ids).mapNotNull { (position, id) ->
            rows[id]?.let { items.of(it).fromSource(position, walk.generation) }
        }
    }

    /** Repeat-all and endless shuffle never reach the end of the list: the walk wraps round. */
    private fun isCyclic(host: PlaybackHost): Boolean {
        val player = host.sessionPlayer
        return player.repeatMode == Player.REPEAT_MODE_ALL ||
            (player.shuffleModeEnabled && host.endlessPlayer.endlessEnabled)
    }

    private class Walk(val queueId: Long, val generation: Long, val sequence: QueueSequence) {
        var window: SourceWindow? = null
    }

    private class PendingAdd(val generation: Long, val next: Boolean)

    /** [steps] of [walk]'s list to put right after the item at timeline index [anchor], or [before] it. */
    private class Growth(val walk: Walk, val steps: List<Int>, val anchor: Int, val before: Boolean)

    private companion object {
        const val ID_CHUNK = 500

        /** How much of a list put next or queued goes in at once: the window's own growth step. */
        val HEAD_STEPS = WindowLimits().chunk

        /** How many wholly deleted stretches one pass steps over before leaving the rest to the next. */
        const val MAX_EMPTY_STRETCHES = 8
    }
}

/** The stretch of the walk past [stretch] in the direction it grows; null where a finite walk ends. */
internal fun stretchBeyond(stretch: List<Int>, before: Boolean, size: Int, cyclic: Boolean): List<Int>? {
    if (stretch.isEmpty()) return null
    val length = stretch.size
    val next = if (before) {
        val end = stretch.first() - 1
        val start = if (cyclic) end - length + 1 else maxOf(0, end - length + 1)
        (start..end).toList()
    } else {
        val start = stretch.last() + 1
        val end = if (cyclic) start + length else minOf(size, start + length)
        (start until end).toList()
    }
    return next.takeIf { it.isNotEmpty() }
}
