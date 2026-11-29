package dev.loklifay.kitsu.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps this activity's window out of screenshots and recents while "Secure mode" is on.
 * Every activity needs it, the floating "open with" player included.
 */
fun ComponentActivity.followSecureMode(preferences: UserPreferencesRepository) {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.CREATED) {
            preferences.privacyPreferences.map { it.secureMode }.distinctUntilChanged().collect { secure ->
                if (secure) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }
}
