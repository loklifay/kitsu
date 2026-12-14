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
import dev.loklifay.kitsu.domain.model.LoadFrontier
import dev.loklifay.kitsu.domain.model.QueueSequence
import dev.loklifay.kitsu.domain.model.WindowEntry
import dev.loklifay.kitsu.domain.model.WindowLimits
import dev.loklifay.kitsu.domain.model.WindowPlan
import dev.loklifay.kitsu.domain.model.orderWithRun
import dev.loklifay.kitsu.domain.model.planTrim
import dev.loklifay.kitsu.domain.model.planWindow
import dev.loklifay.kitsu.domain.model.withinList
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.fromSource
import dev.loklifay.kitsu.service.playbackOrder
import dev.loklifay.kitsu.service.removeRuns
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.sourcePosition
import dev.loklifay.kitsu.service.toQueueRow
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
    private val persistence: QueuePersistence,
    private val trackDao: TrackDao,
    private val items: QueueItems,
    private val castCoordinator: CastCoordinator,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    /** The queue the cached walks and [seen] belong to; a switch starts them over. */
    private var queueId = 0L

    /** The source lists read so far, by generation; each is read once. */
    private val walks = mutableMapOf<Long, Walk>()

    /**
     * The lists this service has had in the player. Only these can have left it: one the app has written
     * but not sent yet is absent as well, and so is an orphan of an earlier service.
     */
    private val seen = HashSet<Long>()

    private val pendingAdds = ArrayDeque<PendingAdd>()

    /** The add a pass is working on, out of [pendingAdds] until it is done. */
    private var adding: PendingAdd? = null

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
        queueId = 0L
        walks.clear()
        seen.clear()
        pendingAdds.clear()
    }

    /** The app played a new source list; the item it started is already playing. */
    fun sourceChanged() {
        walks.clear()
        schedule()
    }

    /** The app wrote list [generation] into [queueId], to play after the current item ([next]) or at the end. */
    fun addSource(generation: Long, queueId: Long, next: Boolean) {
        pendingAdds.addLast(PendingAdd(generation, queueId, next))
        schedule()
    }

    /**
     * The queue was dismissed: lists still to be added go, and so do those whose items were in the player.
     * Only generations known here are deleted, so a list the app writes for its next play is left alone.
     */
    fun dismiss() {
        val owned = HashSet(seen)
        owned += walks.keys
        host?.sessionPlayer?.let { player ->
            (0 until player.mediaItemCount).mapNotNullTo(owned) { player.getMediaItemAt(it).sourceGeneration() }
        }
        val pending = listOfNotNull(adding) + pendingAdds
        val walked = queueId
        job?.cancel()
        job = null
        adding = null
        pendingAdds.clear()
        walks.clear()
        seen.clear()
        scope.launch {
            val active = queues.activeQueueId()
            sources.deleteSourceLists(walked.takeIf { it != 0L } ?: active, owned.toList())
            pending.forEach { add ->
                sources.deleteSourceLists(add.queueId.takeIf { it != 0L } ?: active, listOf(add.generation))
            }
        }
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
        followQueue(queues.activeQueueId())
        // Taken after a read: a wrapper over ExoPlayer learns of a shuffle order set on it a message later.
        val mark = PlayerMark(player)
        (0 until player.mediaItemCount).mapNotNullTo(seen) { player.getMediaItemAt(it).sourceGeneration() }
        val pending = pendingAdds.removeFirstOrNull()
        if (pending != null) {
            adding = pending
            try {
                add(host, pending, mark)
            } finally {
                adding = null
            }
            again = true
        } else {
            tend(host, mark)
        }
    }

    private fun followQueue(active: Long) {
        if (active == queueId) return
        queueId = active
        walks.clear()
        seen.clear()
    }

    /** Grows the lists in the player where play nears their ends, else lets the far past go. */
    private suspend fun tend(host: PlaybackHost, mark: PlayerMark) {
        val player = host.sessionPlayer
        val present = walksInPlayer(player)
        if (!mark.isCurrent) return replan()
        val unwalked = present.firstOrNull { player.shuffleModeEnabled != (it.sequence.seed != null) }
        if (unwalked != null) return rewalk(host, unwalked, mark)
        val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
        val current = order.indexOf(player.currentMediaItemIndex)
        if (present.isEmpty() || current < 0) return
        val marks = order.map { index ->
            player.getMediaItemAt(index).let { it.sourceGeneration() to it.sourcePosition() }
        }
        // Several lists cannot all wrap round: the first would hold back the ones after it for good.
        val cyclic = present.size == 1 && isCyclic(host)
        val plans = present.map { walk ->
            walk to plan(walk, entriesOf(order, marks) { it == walk.generation }, current, cyclic)
        }
        if (!plans.all { (walk, plan) -> record(walk, SourceWindow(plan.remaining, plan.earlier), mark) }) {
            return replan()
        }
        // One change per pass: each moves the timeline, and the next pass plans on the new one.
        val growth = plans.firstOrNull { it.second.append.isNotEmpty() }
            ?.let { (walk, plan) -> Growth(walk, plan.append, plan.appendAfter, before = false) }
            ?: plans.firstOrNull { it.second.prepend.isNotEmpty() }
                ?.let { (walk, plan) -> Growth(walk, plan.prepend, plan.prependBefore, before = true) }
        if (growth != null) {
            insert(host, growth, cyclic, mark)
        } else {
            val known = present.mapTo(HashSet()) { it.generation }
            letGo(player, planTrim(entriesOf(order, marks) { it in known }, current), present)
        }
    }

    /** Walking back regrows what went from the items left, so a removal or move among those that went is lost. */
    private fun letGo(player: Player, indices: List<Int>, present: List<Walk>) {
        val trimmed = indices.mapNotNullTo(HashSet()) { player.getMediaItemAt(it).sourceGeneration() }
        player.removeRuns(indices)
        present.filter { it.generation in trimmed }.forEach { it.frontier = it.frontier.copy(from = null) }
    }

    /** [walk]'s window plan; its frontier is from then on the one the plan grows from. */
    private fun plan(walk: Walk, entries: List<WindowEntry>, current: Int, cyclic: Boolean): WindowPlan {
        if (walk.cyclic && !cyclic) walk.frontier = walk.frontier.withinList(walk.sequence.size)
        walk.cyclic = cyclic
        return planWindow(entries, current, walk.sequence, cyclic, walk.frontier).also { walk.frontier = it.frontier }
    }

    /** The player changed while a pass read: what it planned is dropped, and the next pass plans anew. */
    private fun replan() {
        again = true
    }

    /** The queue in playback order, each item with its source position when [belongs] takes its generation. */
    private fun entriesOf(order: List<Int>, marks: List<Pair<Long?, Int?>>, belongs: (Long) -> Boolean) =
        order.mapIndexed { at, index ->
            val (generation, position) = marks[at]
            WindowEntry(index, position?.takeIf { generation != null && belongs(generation) })
        }

    /** False when the player changed before or during the write: the window it describes is gone. */
    private suspend fun record(walk: Walk, window: SourceWindow, mark: PlayerMark): Boolean {
        if (!mark.isCurrent) return false
        if (window != walk.window) {
            walk.window = window
            sources.setSourceListWindow(walk.queueId, walk.generation, window)
        }
        return mark.isCurrent
    }

    /** The stored lists the player's items come from, in playback order; a list no longer stored is none. */
    private suspend fun walksInPlayer(player: Player): List<Walk> {
        val generations = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            .mapNotNullTo(LinkedHashSet()) { player.getMediaItemAt(it).sourceGeneration() }
        walks.keys.retainAll(generations)
        return generations.mapNotNull { walkFor(it) }
    }

    private suspend fun walkFor(generation: Long): Walk? {
        walks[generation]?.let { return it }
        val queueId = queueId
        val stored = sources.sourceListOf(queueId, generation) ?: return null
        val sequence = withContext(ioDispatcher) { QueueSequence(stored.trackIds, stored.seed) }
        return Walk(queueId, generation, sequence).also { walks[generation] = it }
    }

    /**
     * Adds the head of a new list to its queue: in the player when it is there, else in its stored rows.
     * Runs between switches, as the active id changes before the player's queue.
     */
    private suspend fun add(host: PlaybackHost, pending: PendingAdd, mark: PlayerMark) {
        val player = host.sessionPlayer
        val queueId = pending.queueId.takeIf { it != 0L } ?: queueId
        // Gone once a newer play replaced the queue's lists.
        val stored = sources.sourceListOf(queueId, pending.generation) ?: return
        val seed = if (player.shuffleModeEnabled) Random.nextLong() else null
        if (seed != null) sources.setSourceListSeed(queueId, pending.generation, seed)
        val sequence = withContext(ioDispatcher) { QueueSequence(stored.trackIds, seed) }
        val walk = Walk(queueId, pending.generation, sequence)
        val head = (0 until minOf(sequence.size, HEAD_STEPS)).toList()
        val (stretch, loaded) = loadStretch(walk, head, before = false, cyclic = false)
        walk.frontier = LoadFrontier(from = 0)
        walk.loaded(stretch, before = false)
        persistence.betweenSwitches { active ->
            when {
                active != queueId -> appendStored(queueId, loaded, pending.next)
                mark.isCurrent -> addToPlayer(host, walk, loaded, pending.next)
                else -> pendingAdds.addFirst(pending)
            }
        }
    }

    /**
     * Adds [loaded] after the playing item or at the end, in both timeline and playback order.
     * Drops lists that left the player.
     */
    private suspend fun addToPlayer(host: PlaybackHost, walk: Walk, loaded: List<MediaItem>, next: Boolean) {
        val player = host.sessionPlayer
        walks[walk.generation] = walk
        if (loaded.isNotEmpty()) {
            val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            val count = player.mediaItemCount
            val after = if (next) {
                player.currentMediaItemIndex.takeIf { count > 0 }
            } else {
                order.lastOrNull()
            }
            val at = if (next && count > 0) player.currentMediaItemIndex + 1 else count
            player.addMediaItems(at, loaded)
            seen += walk.generation
            if (after != null && player.shuffleModeEnabled && !castCoordinator.isCasting) {
                val runOrder = orderWithRun(order, at, loaded.size, after, before = false)
                host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(runOrder, Random.nextLong()))
            }
        }
        dropAbsentLists(player, walk.queueId)
    }

    /** [loaded] into the stored rows of [queueId], a queue not playing now: after its current row or at the end. */
    private suspend fun appendStored(queueId: Long, loaded: List<MediaItem>, next: Boolean) {
        val added = loaded.mapNotNull { it.toQueueRow() }
        if (added.isEmpty()) return
        val rows = queues.rowsOf(queueId).toMutableList()
        val current = queues.stateOf(queueId)?.currentIndex ?: 0
        val at = if (next && rows.isNotEmpty()) (current + 1).coerceIn(0, rows.size) else rows.size
        rows.addAll(at, added)
        queues.saveRows(queueId, rows)
    }

    /** Only while [queueId] plays and the player holds still: another queue's items say nothing of its lists. */
    private suspend fun dropAbsentLists(player: Player, queueId: Long) {
        if (queues.activeQueueId() != queueId) return
        val mark = PlayerMark(player)
        val stored = sources.sourceGenerationsOf(queueId)
        if (!mark.isCurrent) return
        val present = (0 until player.mediaItemCount)
            .mapNotNullTo(HashSet()) { player.getMediaItemAt(it).sourceGeneration() }
        val absent = stored.filter { it in seen && it !in present }
        absent.forEach(walks::remove)
        seen.removeAll(absent.toSet())
        sources.deleteSourceLists(queueId, absent)
    }

    /**
     * The shuffle switch moved: the list is walked anew from its anchor (the playing item, else the
     * list's first in playback order), and what the old walk put around the anchor goes.
     */
    private suspend fun rewalk(host: PlaybackHost, old: Walk, mark: PlayerMark) {
        val player = host.sessionPlayer
        val seed = if (player.shuffleModeEnabled) Random.nextLong() else null
        sources.setSourceListSeed(old.queueId, old.generation, seed)
        val sequence = withContext(ioDispatcher) { QueueSequence(old.sequence.ids, seed) }
        again = true
        if (!mark.isCurrent) return
        walks[old.generation] = Walk(old.queueId, old.generation, sequence)
        val own = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
            .filter { player.getMediaItemAt(it).sourceGeneration() == old.generation }
        val anchor = player.currentMediaItemIndex.takeIf { it in own } ?: own.firstOrNull()
        player.removeRuns(own.filter { it != anchor })
        if (player.shuffleModeEnabled && !castCoordinator.isCasting) {
            val count = host.exoPlayer.mediaItemCount
            host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(IntArray(count) { it }, Random.nextLong()))
        }
    }

    /** Loads the steps of [growth] and puts them next to its anchor, in the timeline and in playback order alike. */
    private suspend fun insert(host: PlaybackHost, growth: Growth, cyclic: Boolean, mark: PlayerMark) {
        val anchor = growth.anchor
        val before = growth.before
        val player = host.sessionPlayer
        val (stretch, loaded) = loadStretch(growth.walk, growth.steps, before, cyclic)
        if (!mark.isCurrent) return replan()
        growth.walk.loaded(stretch, before)
        if (loaded.isEmpty()) return
        val order = playbackOrder(player.currentTimeline, player.shuffleModeEnabled)
        val at = if (before) anchor else anchor + 1
        player.addMediaItems(at, loaded)
        if (player.shuffleModeEnabled && !castCoordinator.isCasting) {
            val runOrder = orderWithRun(order, at, loaded.size, anchor, before)
            host.exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(runOrder, Random.nextLong()))
        }
    }

    /** [steps] as items, with the stretch they came from; a stretch whose tracks were all deleted is skipped. */
    private suspend fun loadStretch(
        walk: Walk,
        steps: List<Int>,
        before: Boolean,
        cyclic: Boolean,
    ): Pair<List<Int>, List<MediaItem>> {
        var stretch = steps
        var loaded = load(walk, stretch)
        repeat(MAX_EMPTY_STRETCHES) {
            if (loaded.isNotEmpty()) return stretch to loaded
            stretch = stretchBeyond(stretch, before, walk.sequence.size, cyclic) ?: return stretch to loaded
            loaded = load(walk, stretch)
        }
        return stretch to loaded
    }

    private suspend fun load(walk: Walk, steps: List<Int>): List<MediaItem> = withContext(ioDispatcher) {
        val positions = steps.map(walk.sequence::positionAt)
        val ids = positions.map { walk.sequence.ids[it] }
        val rows = trackDao.getTrackMap(ids)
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
        var frontier = LoadFrontier()

        /** Whether [frontier] counts past the ends of the list. */
        var cyclic = false

        /** Moves the frontier past [stretch], loaded before the window or after it. */
        fun loaded(stretch: List<Int>, before: Boolean) {
            if (stretch.isEmpty()) return
            frontier = if (before) frontier.copy(from = stretch.first()) else frontier.copy(to = stretch.last() + 1)
        }
    }

    private class PendingAdd(val generation: Long, val queueId: Long, val next: Boolean)

    /**
     * The player a pass planned on. ExoPlayer makes a new timeline for every playlist change, a set shuffle
     * order included, and the wrappers pass it on, so a pass that finds another after a read mutates nothing.
     */
    private class PlayerMark(private val player: Player) {
        private val timeline = player.currentTimeline
        private val shuffled = player.shuffleModeEnabled

        val isCurrent: Boolean
            get() = player.currentTimeline === timeline && player.shuffleModeEnabled == shuffled
    }

    /** [steps] of [walk]'s list to put right after the item at timeline index [anchor], or [before] it. */
    private class Growth(val walk: Walk, val steps: List<Int>, val anchor: Int, val before: Boolean)

    private companion object {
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
