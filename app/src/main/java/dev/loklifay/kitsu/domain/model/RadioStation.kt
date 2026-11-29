package dev.loklifay.kitsu.domain.model

/** A saved stream: a radio station, or a podcast feed's audio URL. */
data class RadioStation(val id: Long, val name: String, val url: String, val lastPlayedAt: Long? = null)

/** Only http(s): `file://` or `content://` would let a shared station list read the device's storage. */
fun isPlayableStreamUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
        return false
    }
    val host = streamHost(trimmed)
    return host.isNotBlank() && !host.contains(' ')
}

/** What names a station saved without a name: the host its stream comes from. */
fun streamHost(url: String): String =
    url.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
