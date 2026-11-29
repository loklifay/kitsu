package dev.loklifay.kitsu.util

/**
 * The format as a listener names it: "MP3", "FLAC", "M4A". A known extension wins over the MIME subtype
 * ("audio/mpeg" is MP3, "audio/mp4" is M4A).
 */
fun audioFormatName(fileName: String, mimeType: String?): String? {
    val extension = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    if (extension in KNOWN_EXTENSIONS) return extension.uppercase()
    val subtype = mimeType?.substringAfter('/', missingDelimiterValue = "")?.lowercase()?.takeIf { it.isNotBlank() }
        ?: return extension.takeIf { it.isNotBlank() }?.uppercase()
    return MIME_FORMATS[subtype] ?: subtype.removePrefix("x-").uppercase()
}

private val KNOWN_EXTENSIONS = setOf(
    "mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "aiff", "aif", "wma", "alac", "ape", "wv", "mka", "amr",
)

private val MIME_FORMATS = mapOf(
    "mpeg" to "MP3",
    "mp3" to "MP3",
    "flac" to "FLAC",
    "x-flac" to "FLAC",
    "mp4" to "M4A",
    "m4a" to "M4A",
    "x-m4a" to "M4A",
    "aac" to "AAC",
    "ogg" to "OGG",
    "opus" to "OPUS",
    "wav" to "WAV",
    "x-wav" to "WAV",
    "vnd.wave" to "WAV",
    "aiff" to "AIFF",
    "x-aiff" to "AIFF",
    "x-ms-wma" to "WMA",
)
