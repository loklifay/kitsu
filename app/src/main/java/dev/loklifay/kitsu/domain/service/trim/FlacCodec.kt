package dev.loklifay.kitsu.domain.service.trim

/** The two checksums of a FLAC frame and the UTF-8-like coding of its frame or sample number. */
internal object FlacCodec {

    /** Bytes the UTF-8-like coded number takes, judged by its first byte. */
    @Suppress("MagicNumber")
    fun utf8Length(first: Int): Int? = when {
        first and 0x80 == 0 -> 1
        first and 0xE0 == 0xC0 -> 2
        first and 0xF0 == 0xE0 -> 3
        first and 0xF8 == 0xF0 -> 4
        first and 0xFC == 0xF8 -> 5
        first and 0xFE == 0xFC -> 6
        first == 0xFE -> 7
        else -> null
    }

    /** FLAC's extension of UTF-8 to 36-bit numbers. */
    @Suppress("MagicNumber")
    fun utf8Number(value: Long): ByteArray {
        if (value < 0x80) return byteArrayOf(value.toByte())
        val continuation = when {
            value < 0x800 -> 1
            value < 0x10000 -> 2
            value < 0x200000 -> 3
            value < 0x4000000 -> 4
            value < 0x80000000L -> 5
            else -> 6
        }
        val bytes = ByteArray(continuation + 1)
        var rest = value
        for (index in continuation downTo 1) {
            bytes[index] = (0x80 or (rest and 0x3F).toInt()).toByte()
            rest = rest ushr 6
        }
        val lead = (0xFF00 shr (continuation + 1)) and 0xFF
        bytes[0] = (lead or rest.toInt()).toByte()
        return bytes
    }

    @Suppress("MagicNumber")
    fun crc8Step(crc: Int, byte: Int): Int {
        var value = crc xor byte
        repeat(8) { value = if (value and 0x80 != 0) (value shl 1) xor 0x07 else value shl 1 }
        return value and 0xFF
    }

    @Suppress("MagicNumber")
    fun crc16Step(crc: Int, byte: Int): Int {
        var value = crc xor (byte shl 8)
        repeat(8) { value = if (value and 0x8000 != 0) (value shl 1) xor 0x8005 else value shl 1 }
        return value and 0xFFFF
    }
}
