package dev.loklifay.kitsu.domain.model

/** A failure with a [category] for the log; the user-facing wording is chosen where it is caught. */
sealed class AppException(override val message: String, override val cause: Throwable? = null) :
    Exception(message, cause) {

    abstract val category: ErrorCategory

    data class FileNotFound(val filePath: String, override val cause: Throwable? = null) :
        AppException("File not found: $filePath", cause) {
        override val category = ErrorCategory.FILE_SYSTEM
    }

    data class FileAccessDenied(val filePath: String, override val cause: Throwable? = null) :
        AppException("Access denied: $filePath", cause) {
        override val category = ErrorCategory.FILE_SYSTEM
    }

    data class DatabaseError(override val cause: Throwable? = null) :
        AppException("Database error: ${cause?.message}", cause) {
        override val category = ErrorCategory.DATABASE
    }

    data class NetworkUnavailable(override val cause: Throwable? = null) :
        AppException("Network is unavailable", cause) {
        override val category = ErrorCategory.NETWORK
    }

    data class NetworkTimeout(override val cause: Throwable? = null) : AppException("Network timeout", cause) {
        override val category = ErrorCategory.NETWORK
    }

    data class Unknown(override val cause: Throwable? = null) :
        AppException("Unknown error: ${cause?.message}", cause) {
        override val category = ErrorCategory.GENERAL
    }
}

enum class ErrorCategory {
    PLAYBACK,
    FILE_SYSTEM,
    DATABASE,
    NETWORK,
    SCANNER,
    INTEGRATION,

    /** What an external client changed through the Wi-Fi server's public API: a record, not a fault. */
    API,
    GENERAL,
}

enum class ErrorSeverity {
    DEBUG,
    INFO,
    WARNING,
    ERROR,
    FATAL,
}
