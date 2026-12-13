package dev.loklifay.kitsu.util

import android.util.Log
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ErrorSeverity

/**
 * A direct [Log] call never reaches the log screen. `ErrorLoggingService` installs the sink at
 * startup; without it (unit tests) calls go to Logcat only.
 */
object KitsuLog {

    /** Receives anything worth keeping: never debug or [i], but the info of [audit]. */
    fun interface Sink {
        fun write(severity: ErrorSeverity, category: ErrorCategory, tag: String, message: String, error: Throwable?)
    }

    @Volatile
    private var sink: Sink? = null

    fun installSink(sink: Sink) {
        this.sink = sink
    }

    /** Logcat only: too noisy to keep. */
    fun d(tag: String, message: String) = Log.d(tag, message).let {}

    fun i(tag: String, message: String) = Log.i(tag, message).let {}

    /** A change made from outside the app, kept on the log screen as info so the user can see who did what. */
    fun audit(tag: String, message: String) {
        Log.i(tag, message)
        sink?.write(ErrorSeverity.INFO, ErrorCategory.API, tag, message, null)
    }

    fun w(tag: String, message: String, error: Throwable? = null, category: ErrorCategory = ErrorCategory.GENERAL) {
        Log.w(tag, message, error)
        sink?.write(ErrorSeverity.WARNING, category, tag, message, error)
    }

    fun e(tag: String, message: String, error: Throwable? = null, category: ErrorCategory = ErrorCategory.GENERAL) {
        Log.e(tag, message, error)
        sink?.write(ErrorSeverity.ERROR, category, tag, message, error)
    }
}
