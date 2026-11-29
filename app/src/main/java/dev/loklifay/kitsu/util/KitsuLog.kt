package dev.loklifay.kitsu.util

import android.util.Log
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ErrorSeverity

/**
 * A direct [Log] call never reaches the log screen. `ErrorLoggingService` installs the sink at
 * startup; without it (unit tests) calls go to Logcat only.
 */
object KitsuLog {

    /** Receives anything worth keeping. Debug and info never reach it, see [d] and [i]. */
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

    fun w(tag: String, message: String, error: Throwable? = null, category: ErrorCategory = ErrorCategory.GENERAL) {
        Log.w(tag, message, error)
        sink?.write(ErrorSeverity.WARNING, category, tag, message, error)
    }

    fun e(tag: String, message: String, error: Throwable? = null, category: ErrorCategory = ErrorCategory.GENERAL) {
        Log.e(tag, message, error)
        sink?.write(ErrorSeverity.ERROR, category, tag, message, error)
    }
}
