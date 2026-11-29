package dev.loklifay.kitsu.util

import android.net.Uri
import java.io.File
import java.util.concurrent.TimeUnit

/** The app's duration format: "m:ss", or "h:mm:ss" from one hour. */
fun Long.formatDuration(): String {
    if (this <= 0) return "0:00"
    val hours = TimeUnit.MILLISECONDS.toHours(this)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(this) % MINUTES_PER_HOUR
    val seconds = TimeUnit.MILLISECONDS.toSeconds(this) % SECONDS_PER_MINUTE
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}

private const val MINUTES_PER_HOUR = 60
private const val SECONDS_PER_MINUTE = 60

/** `"file://$absolutePath"` breaks on a space or `#`: `Uri.parse` truncates at the fragment. */
fun File.toArtworkUri(): String = Uri.fromFile(this).toString()
