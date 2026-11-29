package dev.loklifay.kitsu.data.scanner

/**
 * Whether [scanned] is a later file date than [stored]. MediaStore truncates to whole seconds
 * (`ModernMediaScanner.lastModifiedTime`); the folder walk keeps milliseconds.
 */
internal fun isNewerFileDate(scanned: Long, stored: Long): Boolean =
    if (scanned.isWholeSecond() || stored.isWholeSecond()) {
        scanned / MILLIS_PER_SECOND > stored / MILLIS_PER_SECOND
    } else {
        scanned > stored
    }

/** The date a re-read row keeps: [stored] while the file is unchanged, since loudness and tag stamps key on it. */
internal fun rereadFileDate(scanned: Long, stored: Long): Long =
    if (isNewerFileDate(scanned, stored) || isNewerFileDate(stored, scanned)) scanned else stored

private fun Long.isWholeSecond() = this % MILLIS_PER_SECOND == 0L

private const val MILLIS_PER_SECOND = 1000L
