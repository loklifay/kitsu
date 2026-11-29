package dev.loklifay.kitsu.domain.model

sealed interface ScanProgress {

    data object Idle : ScanProgress

    data class Preparing(val message: String = "") : ScanProgress

    data class Scanning(val scannedCount: Int, val totalEstimate: Int, val currentFile: String = "") : ScanProgress {
        val progressFraction: Float
            get() = if (totalEstimate > 0) scannedCount.toFloat() / totalEstimate else 0f
    }

    data class Completed(val result: ScanResult) : ScanProgress

    data class Error(val message: String, val exception: Throwable? = null) : ScanProgress
}

/** A failed scan is over like a completed one: nothing runs that a new scan would have to wait for. */
val ScanProgress.isRunning: Boolean
    get() = when (this) {
        is ScanProgress.Preparing, is ScanProgress.Scanning -> true
        ScanProgress.Idle, is ScanProgress.Completed, is ScanProgress.Error -> false
    }

data class ScanResult(
    val tracksAdded: Int = 0,
    val tracksUpdated: Int = 0,
    val tracksRemoved: Int = 0,
    val durationMs: Long = 0,
)
