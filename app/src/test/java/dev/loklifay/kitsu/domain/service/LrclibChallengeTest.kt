package dev.loklifay.kitsu.domain.service

import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * LRCLIB accepts a publish token only when SHA-256 of `prefix + nonce`, read as a big-endian number,
 * is at most the target it handed out — byte by byte, unsigned, an equal hash passing.
 */
class LrclibChallengeTest {

    @Test
    fun `the solved nonce meets the target the way the server checks it`() = runTest {
        val nonce = solveLrclibChallenge(PREFIX, EASY_TARGET, workers = 2)

        val hash = MessageDigest.getInstance("SHA-256").digest((PREFIX + nonce).toByteArray())
        assertTrue(hash[0].toInt() and 0xFF <= 0x0F, "hash ${hash.joinToString { "%02x".format(it) }}")
    }

    @Test
    fun `bytes compare unsigned, the first difference deciding`() {
        assertTrue(meetsTarget(bytes(0x00, 0xFF), bytes(0x01, 0x00)))
        assertFalse(meetsTarget(bytes(0x80, 0x00), bytes(0x7F, 0xFF)))
        assertFalse(meetsTarget(bytes(0x01, 0x01), bytes(0x01, 0x00)))
    }

    @Test
    fun `a hash equal to the target passes`() {
        assertTrue(meetsTarget(bytes(0x12, 0x34), bytes(0x12, 0x34)))
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private companion object {
        const val PREFIX = "kitsuTestPrefix"

        /** One hash in sixteen passes, so the test solves it in microseconds. */
        const val EASY_TARGET = "0FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
    }
}
