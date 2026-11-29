package dev.loklifay.kitsu.domain.service

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Finds a nonce whose SHA-256 of `prefix + nonce` is at most [targetHex] as a big-endian number, as LRCLIB
 * checks before a publish. About 2^24 hashes at base difficulty, so workers stride over the nonces.
 */
internal suspend fun solveLrclibChallenge(
    prefix: String,
    targetHex: String,
    workers: Int = Runtime.getRuntime().availableProcessors(),
): String = withContext(Dispatchers.Default) {
    val target = parseHex(targetHex)
    val prefixBytes = prefix.toByteArray(Charsets.US_ASCII)
    val found = AtomicReference<String>()
    coroutineScope {
        repeat(workers) { worker ->
            launch {
                val digest = MessageDigest.getInstance("SHA-256")
                val digits = ByteArray(MAX_DIGITS)
                var nonce = worker.toLong()
                var sinceCheck = 0
                while (found.get() == null) {
                    val start = writeDecimal(nonce, digits)
                    digest.update(prefixBytes)
                    digest.update(digits, start, MAX_DIGITS - start)
                    if (meetsTarget(digest.digest(), target)) {
                        found.compareAndSet(null, nonce.toString())
                    }
                    nonce += workers
                    if (++sinceCheck == CANCEL_CHECK_EVERY) {
                        sinceCheck = 0
                        ensureActive()
                    }
                }
            }
        }
    }
    found.get()
}

/** Unsigned, most significant byte first; a hash equal to the target passes. */
internal fun meetsTarget(hash: ByteArray, target: ByteArray): Boolean {
    if (hash.size != target.size) return false
    for (index in hash.indices) {
        val hashed = hash[index].toInt() and BYTE_MASK
        val limit = target[index].toInt() and BYTE_MASK
        if (hashed != limit) return hashed < limit
    }
    return true
}

private fun parseHex(hex: String): ByteArray =
    ByteArray(hex.length / 2) { index -> hex.substring(index * 2, index * 2 + 2).toInt(HEX_RADIX).toByte() }

/** Writes [value] right-aligned into [buffer] and returns where it starts: no string per attempt. */
private fun writeDecimal(value: Long, buffer: ByteArray): Int {
    var remaining = value
    var position = buffer.size
    do {
        buffer[--position] = ('0'.code + (remaining % DECIMAL_RADIX).toInt()).toByte()
        remaining /= DECIMAL_RADIX
    } while (remaining > 0)
    return position
}

private const val MAX_DIGITS = 19
private const val CANCEL_CHECK_EVERY = 65_536
private const val BYTE_MASK = 0xFF
private const val HEX_RADIX = 16
private const val DECIMAL_RADIX = 10L
