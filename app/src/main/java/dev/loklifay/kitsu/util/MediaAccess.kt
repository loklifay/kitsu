package dev.loklifay.kitsu.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the library reads audio files with: READ_MEDIA_AUDIO from Android 13, storage before it. */
val mediaReadPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** The system reports no grant, so access is re-checked on return to the foreground and after the app's own prompt. */
@Singleton
class MediaAccess @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val _granted = MutableStateFlow(context.isGranted(mediaReadPermission))
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    fun recheck() {
        _granted.value = context.isGranted(mediaReadPermission)
    }
}
