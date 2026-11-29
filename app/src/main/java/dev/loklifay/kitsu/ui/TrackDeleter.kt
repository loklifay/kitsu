package dev.loklifay.kitsu.ui

import android.provider.MediaStore
import androidx.compose.runtime.staticCompositionLocalOf
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.FileVersion

/**
 * Deletes tracks' files with one consent dialog for all of them; supplied by MainActivity, which can show
 * it. [unchanged] are files whose state the delete depends on, as `TrackDeletion.delete` takes them.
 */
fun interface TrackDeleter {
    fun delete(tracks: List<Track>, unchanged: Map<String, FileVersion>)
}

fun TrackDeleter.delete(tracks: List<Track>) = delete(tracks, emptyMap())

operator fun TrackDeleter.invoke(track: Track) = delete(listOf(track))

val LocalTrackDeleter = staticCompositionLocalOf { TrackDeleter { _, _ -> } }

/** Android 11+ shows its own consent dialog ([MediaStore.createDeleteRequest]), so the app asks only below API 30. */
val deleteNeedsInAppConfirm: Boolean
    get() = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R
