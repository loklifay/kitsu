package dev.loklifay.kitsu.domain.model

import kotlin.random.Random

/**
 * The walk through a long queue's source: positions as listed, or a permutation drawn from [seed] while
 * shuffled, so a restart walks the same order. A step is a place in the walk, a position one in the source.
 */
class QueueSequence(val ids: LongArray, val seed: Long?) {

    val size: Int get() = ids.size

    private val positions: IntArray? = seed?.let { permutation(ids.size, it) }

    private val steps: IntArray? = positions?.let { order ->
        IntArray(order.size).also { inverse -> order.forEachIndexed { step, position -> inverse[position] = step } }
    }

    /** [step] may run past either end; a cyclic walk wraps there. */
    fun positionAt(step: Int): Int {
        val wrapped = step.mod(size)
        return positions?.get(wrapped) ?: wrapped
    }

    fun stepOf(position: Int): Int = steps?.get(position) ?: position

    companion object {
        /** Fisher–Yates with a seeded generator: Kotlin's `Random(seed)` yields one sequence everywhere. */
        fun permutation(size: Int, seed: Long): IntArray {
            val random = Random(seed)
            val order = IntArray(size) { it }
            for (index in size - 1 downTo 1) {
                val other = random.nextInt(index + 1)
                val held = order[index]
                order[index] = order[other]
                order[other] = held
            }
            return order
        }
    }
}

/** One item of the player's queue in playback order: where it sits in the timeline, and in the source. */
data class WindowEntry(val timelineIndex: Int, val sourcePosition: Int?)

/** What the window of one source list needs: more of its walk on either side. */
data class WindowPlan(
    /** Steps to load and put right after [appendAfter] in playback order. */
    val append: List<Int> = emptyList(),
    val appendAfter: Int = -1,
    /** Steps to load and put right before [prependBefore] in playback order. */
    val prepend: List<Int> = emptyList(),
    val prependBefore: Int = -1,
    /** Steps of the walk after the window; -1 for a walk that never ends. */
    val remaining: Int = 0,
    /** Steps of the walk before the window; -1 for a walk that never ends. */
    val earlier: Int = 0,
    /** The frontier the plan grows from, before its own steps are loaded. */
    val frontier: LoadFrontier = LoadFrontier(),
) {
    val isEmpty: Boolean get() = append.isEmpty() && prepend.isEmpty()
}

/**
 * The stretch of the walk loaded so far: steps [from] until [to], whatever has been removed or moved since.
 * A cyclic walk counts past either end. Null where it is unknown and read off the items present.
 */
data class LoadFrontier(val from: Int? = null, val to: Int? = null)

/**
 * Keeps about `lowAhead + chunk` items between the playing one and this list's last sourced item, and grows
 * backwards near its first. Distances run to the list's own items, so items queued after it do not stop growth;
 * new steps come from [frontier], so an item removed or moved after it loaded is not loaded again.
 */
fun planWindow(
    entries: List<WindowEntry>,
    current: Int,
    sequence: QueueSequence,
    cyclic: Boolean,
    frontier: LoadFrontier = LoadFrontier(),
    limits: WindowLimits = WindowLimits(),
): WindowPlan {
    val firstAt = entries.indexOfFirst { it.sourcePosition != null }
    if (firstAt < 0 || sequence.size == 0) return WindowPlan()
    val lastAt = entries.indexOfLast { it.sourcePosition != null }
    val first = entries[firstAt]
    val last = entries[lastAt]
    val (loadedFrom, loadedTo) = frontier.orSeed(entries.subList(firstAt, lastAt + 1), sequence, cyclic)
    val nextStep = loadedTo
    val previousStep = loadedFrom - 1

    val append = if (lastAt < current || lastAt - current >= limits.lowAhead) {
        emptyList()
    } else {
        val end = if (cyclic) nextStep + limits.chunk else minOf(sequence.size, nextStep + limits.chunk)
        (nextStep until end).toList()
    }

    val prepend = if (firstAt > current || current - firstAt >= limits.lowBehind) {
        emptyList()
    } else {
        val start = if (cyclic) previousStep - limits.chunk + 1 else maxOf(0, previousStep - limits.chunk + 1)
        (start..previousStep).toList()
    }

    val grownTo = append.lastOrNull()?.plus(1) ?: nextStep
    val grownFrom = prepend.firstOrNull() ?: loadedFrom
    return WindowPlan(
        append = append,
        appendAfter = last.timelineIndex,
        prepend = prepend,
        prependBefore = first.timelineIndex,
        remaining = if (cyclic) -1 else (sequence.size - grownTo).coerceAtLeast(0),
        earlier = if (cyclic) -1 else grownFrom.coerceAtLeast(0),
        frontier = LoadFrontier(loadedFrom, loadedTo),
    )
}

/**
 * (from, to), each side read off the items where it is unknown: a finite walk spans its outermost steps,
 * a cyclic one its edge items in playback order, since its steps may have wrapped round.
 */
private fun LoadFrontier.orSeed(entries: List<WindowEntry>, sequence: QueueSequence, cyclic: Boolean): Pair<Int, Int> {
    if (from != null && to != null) return Pair(from, to)
    val steps = entries.mapNotNull { entry -> entry.sourcePosition?.let(sequence::stepOf) }
    val seed = if (cyclic) steps.first() to steps.last() + 1 else steps.min() to steps.max() + 1
    return (from ?: seed.first) to (to ?: seed.second)
}

/** A frontier carried from a cyclic walk into a finite one: the same places, counted within the list. */
fun LoadFrontier.withinList(size: Int): LoadFrontier = LoadFrontier(from?.mod(size), to?.let { (it - 1).mod(size) + 1 })

/**
 * Timeline indices of the source items far enough behind the playing one to drop, oldest first.
 * Items added by hand stay. Source items within [WindowLimits.keepBehind] stay, or they would be loaded back at once.
 */
fun planTrim(entries: List<WindowEntry>, current: Int, limits: WindowLimits = WindowLimits()): List<Int> {
    val far = entries.subList(0, (current - limits.keepBehind).coerceAtLeast(0)).filter { it.sourcePosition != null }
    return if (far.size > limits.maxBehind - limits.keepBehind) far.map { it.timelineIndex } else emptyList()
}

data class WindowLimits(
    val lowAhead: Int = 50,
    val lowBehind: Int = 20,
    val chunk: Int = 150,
    val keepBehind: Int = 100,
    val maxBehind: Int = 250,
)

/**
 * [order] after [count] items went into the timeline at [at] and are to play right after (or, with [before],
 * before) the old timeline's item [after]. Everything else keeps its order, so a hand-made one survives growth.
 */
fun orderWithRun(order: List<Int>, at: Int, count: Int, anchor: Int, before: Boolean): IntArray {
    val shifted = order.map { if (it >= at) it + count else it }
    val anchorIndex = shifted.indexOf(if (anchor >= at) anchor + count else anchor)
    val insertAt = if (before) anchorIndex.coerceAtLeast(0) else anchorIndex + 1
    val run = (at until at + count).toList()
    return (shifted.subList(0, insertAt) + run + shifted.subList(insertAt, shifted.size)).toIntArray()
}
