package dev.loklifay.kitsu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.viewmodels.TrackDeleteEvent
import dev.loklifay.kitsu.ui.viewmodels.TrackDeleteViewModel

/**
 * Deletes tracks' files; supplied by [TrackDeleterHost]. [unchanged] are files whose state the delete
 * depends on, as `TrackDeletion.delete` takes them.
 */
interface TrackDeleter {
    /** True when no system dialog asks first, so the caller shows its own confirmation before [delete]. */
    val confirmsInApp: Boolean

    fun delete(tracks: List<Track>, unchanged: Map<String, FileVersion>)
}

fun TrackDeleter.delete(tracks: List<Track>) = delete(tracks, emptyMap())

operator fun TrackDeleter.invoke(track: Track) = delete(listOf(track))

val LocalTrackDeleter = staticCompositionLocalOf<TrackDeleter> {
    object : TrackDeleter {
        override val confirmsInApp = false
        override fun delete(tracks: List<Track>, unchanged: Map<String, FileVersion>) = Unit
    }
}

/** Provides [LocalTrackDeleter] around the app and shows what a delete reports. */
@Composable
fun TrackDeleterHost(viewModel: TrackDeleteViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val resources = LocalResources.current
    val deleter = remember(viewModel) {
        object : TrackDeleter {
            override val confirmsInApp get() = viewModel.confirmsInApp
            override fun delete(tracks: List<Track>, unchanged: Map<String, FileVersion>) =
                viewModel.delete(tracks, unchanged)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                TrackDeleteEvent.CueTracksKept ->
                    ToastManager.show(resources.getString(R.string.delete_cue_tracks_kept), ToastType.WARNING)

                is TrackDeleteEvent.Deleted -> ToastManager.show(
                    resources.getQuantityString(R.plurals.delete_tracks_success, event.count, event.count),
                    ToastType.SUCCESS,
                )

                TrackDeleteEvent.Failed -> ToastManager.show(
                    resources.getString(R.string.delete_track_error),
                    ToastType.ERROR,
                )

                is TrackDeleteEvent.Partly -> ToastManager.show(
                    resources.getQuantityString(
                        R.plurals.delete_tracks_partial,
                        event.total,
                        event.deleted,
                        event.total,
                    ),
                    ToastType.WARNING,
                )

                is TrackDeleteEvent.ChangedKept -> ToastManager.show(
                    resources.getQuantityString(R.plurals.duplicates_changed_kept, event.count, event.count),
                    ToastType.WARNING,
                )
            }
        }
    }

    CompositionLocalProvider(LocalTrackDeleter provides deleter, content = content)

    val pending by viewModel.confirming.collectAsStateWithLifecycle()
    pending?.let { doomed ->
        val count = doomed.tracks.size
        KitsuDialog(
            onDismiss = viewModel::dismissConfirmation,
            title = pluralStringResource(R.plurals.delete_tracks_title, count, count),
            confirm = DialogAction(
                stringResource(R.string.action_delete),
                destructive = true,
                icon = Lucide.drawable.lucide_ic_trash_2,
                onClick = viewModel::confirm,
            ),
            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
        ) {
            DialogMessage(stringResource(R.string.delete_tracks_message))
        }
    }
}
