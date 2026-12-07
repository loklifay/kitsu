package dev.loklifay.kitsu.domain.service

import io.ktor.server.application.ApplicationCall
import kotlinx.serialization.Serializable

/** The Wi-Fi server's access checks for route tables kept outside it; a refusal answers the call itself. */
internal interface WifiCallGuard {
    suspend fun authed(call: ApplicationCall): Boolean

    suspend fun authedWithCsrf(call: ApplicationCall): Boolean
}

@Serializable
internal data class OkDto(val ok: Boolean = true)

@Serializable
internal data class ErrorDto(val code: String)

/**
 * Errors are returned as codes; the web client owns the wording and the language.
 */
internal object ApiErrorCode {
    const val TOO_MANY_ATTEMPTS = "too_many_attempts"
    const val INVALID_PIN = "invalid_pin"
    const val NEEDS_ALL_FILES_ACCESS = "needs_all_files_access"
    const val BAD_REQUEST = "bad_request"
    const val BAD_NAME = "bad_name"
    const val MKDIR_FAILED = "mkdir_failed"
    const val RENAME_FAILED = "rename_failed"
    const val UPLOAD_REJECTED = "upload_rejected"
    const val UPLOAD_TOO_LARGE = "upload_too_large"
    const val FOLDER_EDIT_FAILED = "folder_edit_failed"
    const val SCAN_RUNNING = "scan_running"
    const val APP_FOLDER = "app_folder"
    const val NEEDS_CONSENT = "needs_consent"
    const val NOT_FOUND = "not_found"
}
