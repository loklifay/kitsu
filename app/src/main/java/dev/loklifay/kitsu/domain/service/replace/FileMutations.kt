package dev.loklifay.kitsu.domain.service.replace

import dev.loklifay.kitsu.util.isInsideFolder
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One rewrite of a file at a time, from reading its version to storing the row, so a second starts from the first's
 * result; reentrant. Different files never wait; a folder rename or delete holds the whole [ofTree].
 */
@Singleton
class FileMutations @Inject constructor() {

    private val locks = HashMap<String, PathLock>()
    private val trees = ArrayList<String>()

    /** Bumped on every release, so a waiter that saw the old value cannot miss its turn. */
    private val released = MutableStateFlow(0L)

    suspend fun <T> of(file: File, block: suspend () -> T): T {
        val path = file.absolutePath
        val held = currentCoroutineContext()[Held]?.takeIf { it.owner === this }
        if (held != null && held.covers(path)) return block()
        val lock = awaitTurn { if (trees.any { isInsideFolder(path, it) }) null else locks.getOrPut(path, ::PathLock) }
        try {
            return lock.mutex.withLock { withContext(held.with(path = path)) { block() } }
        } finally {
            release { if (--lock.users == 0) locks.remove(path) }
        }
    }

    /** Every one of [files] at once, taken in path order so two such holds cannot wait on each other. */
    suspend fun <T> ofAll(files: Collection<File>, block: suspend () -> T): T =
        files.sortedBy { it.absolutePath }.foldRight(block) { file, inner -> { of(file, inner) } }()

    /** Every file under [dir], once those already being rewritten are done; no new one starts until [block] ends. */
    suspend fun <T> ofTree(dir: File, block: suspend () -> T): T {
        val root = dir.absolutePath
        val held = currentCoroutineContext()[Held]?.takeIf { it.owner === this }
        if (held != null && held.trees.any { isInsideFolder(root, it) }) return block()
        awaitTurn {
            val mine = held?.paths.orEmpty()
            val busy = trees.any { isInsideFolder(root, it) || isInsideFolder(it, root) } ||
                locks.keys.any { isInsideFolder(it, root) && it !in mine }
            if (busy) null else trees.add(root)
        }
        try {
            return withContext(held.with(tree = root)) { block() }
        } finally {
            release { trees.remove(root) }
        }
    }

    /** Runs [take] under the registry lock until it answers; a [PathLock] it returns counts one more user. */
    private suspend fun <T : Any> awaitTurn(take: () -> T?): T {
        while (true) {
            val seen = released.value
            val taken = synchronized(locks) { take()?.also { if (it is PathLock) it.users++ } }
            if (taken != null) return taken
            released.first { it != seen }
        }
    }

    private fun release(update: () -> Unit) = synchronized(locks) {
        update()
        released.value += 1
    }

    private fun Held?.with(path: String? = null, tree: String? = null) = Held(
        this@FileMutations,
        this?.paths.orEmpty() + listOfNotNull(path),
        this?.trees.orEmpty() + listOfNotNull(tree),
    )

    private class PathLock {
        val mutex = Mutex()
        var users = 0
    }

    private class Held(val owner: FileMutations, val paths: Set<String>, val trees: Set<String>) :
        AbstractCoroutineContextElement(Held) {
        fun covers(path: String) = path in paths || trees.any { isInsideFolder(path, it) }

        companion object Key : CoroutineContext.Key<Held>
    }
}
