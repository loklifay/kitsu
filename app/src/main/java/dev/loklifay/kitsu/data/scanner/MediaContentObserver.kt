package dev.loklifay.kitsu.data.scanner

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queues a debounced quick rescan when MediaStore reports audio changes, and a cue sheet check when
 * it reports any file: a `.cue` is not audio, and MediaProvider announces it only on the files URI.
 */
@Singleton
class MediaContentObserver @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val observers = mutableListOf<ContentObserver>()

    private val rescan = Runnable {
        KitsuLog.d(TAG, "Triggering quick rescan after MediaStore change")
        MediaScanWorker.enqueueQuickRescan(context)
    }

    private val cueCheck = Runnable { CueSheetCheckWorker.enqueue(context) }

    fun register() {
        if (observers.isNotEmpty()) return
        observe(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rescan)
        observe(MediaStore.Files.getContentUri(EXTERNAL_VOLUME), cueCheck)
        KitsuLog.d(TAG, "ContentObserver registered")
    }

    fun unregister() {
        observers.forEach(context.contentResolver::unregisterContentObserver)
        observers.clear()
        handler.removeCallbacks(rescan)
        handler.removeCallbacks(cueCheck)
        KitsuLog.d(TAG, "ContentObserver unregistered")
    }

    private fun observe(uri: Uri, action: Runnable) {
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, changed: Uri?) {
                handler.removeCallbacks(action)
                handler.postDelayed(action, DEBOUNCE_MS)
            }
        }
        context.contentResolver.registerContentObserver(uri, true, observer)
        observers += observer
    }

    companion object {
        private const val TAG = "MediaContentObserver"
        private const val DEBOUNCE_MS = 5_000L

        /** `MediaStore.VOLUME_EXTERNAL`, which only Android 10 named. */
        private const val EXTERNAL_VOLUME = "external"
    }
}
