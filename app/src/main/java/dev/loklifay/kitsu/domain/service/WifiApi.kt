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

@Serializable
internal data class FailedUpload(val name: String, val reason: String)

@Serializable
internal data class UploadResultDto(val uploaded: Int, val failed: List<FailedUpload>)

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
    const val FOLDER_LEAVES_LIBRARY = "folder_leaves_library"
    const val NEEDS_CONSENT = "needs_consent"
    const val NOT_FOUND = "not_found"

    // Answered only by /api/v1.
    const val UNAUTHORIZED = "unauthorized"
    const val MISSING_SCOPE = "missing_scope"
    const val TOO_MANY_ITEMS = "too_many_items"
    const val BODY_TOO_LARGE = "body_too_large"
    const val BAD_CURSOR = "bad_cursor"
    const val UNKNOWN_FIELD = "unknown_field"
    const val BAD_VALUE = "bad_value"
    const val NOT_CLEARABLE = "not_clearable"
    const val EMPTY_TEXT = "empty_text"
    const val TEXT_TOO_LONG = "text_too_long"
}
