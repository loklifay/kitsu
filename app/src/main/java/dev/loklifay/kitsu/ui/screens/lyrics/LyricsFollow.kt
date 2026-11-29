package dev.loklifay.kitsu.ui.screens.lyrics

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class ListActivity(val dragged: Boolean, val scrolling: Boolean)

/** Only a drag hands the list to the user; following resumes [resumeAfterMs] after the fling stops, or via [resume]. */
@Stable
internal class LyricsFollow(private val resumeAfterMs: Long) {
    var following by mutableStateOf(true)
        private set

    fun resume() {
        following = true
    }

    suspend fun watch(activity: Flow<ListActivity>) {
        var handsOn = false
        activity.distinctUntilChanged().collectLatest { (dragged, scrolling) ->
            if (dragged) {
                handsOn = true
                following = false
            } else if (handsOn && !scrolling) {
                handsOn = false
                delay(resumeAfterMs)
                following = true
            }
        }
    }
}
