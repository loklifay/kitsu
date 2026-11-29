package dev.loklifay.kitsu.util

import java.security.MessageDigest

/** Lower-case hex MD5: a cache key, not a security measure. */
fun String.md5Hex(): String = toByteArray().md5Hex()

fun ByteArray.md5Hex(): String = MessageDigest.getInstance("MD5").digest(this).toHex()

fun ByteArray.toHex(): String {
    val chars = CharArray(size * 2)
    for ((index, byte) in withIndex()) {
        val value = byte.toInt() and BYTE_MASK
        chars[index * 2] = HEX_DIGITS[value ushr NIBBLE_BITS]
        chars[index * 2 + 1] = HEX_DIGITS[value and NIBBLE_MASK]
    }
    return String(chars)
}

private const val HEX_DIGITS = "0123456789abcdef"
private const val BYTE_MASK = 0xFF
private const val NIBBLE_MASK = 0x0F
private const val NIBBLE_BITS = 4
