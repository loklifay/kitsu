package dev.loklifay.kitsu.domain.model

import java.io.FileNotFoundException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

/** Files an uncaught throwable under a log category. */
@Singleton
class ExceptionMapper @Inject constructor() {

    fun map(throwable: Throwable): AppException = when (throwable) {
        is AppException -> throwable

        is UnknownHostException, is ConnectException -> AppException.NetworkUnavailable(cause = throwable)

        is SocketTimeoutException -> AppException.NetworkTimeout(cause = throwable)

        is FileNotFoundException -> AppException.FileNotFound(throwable.message ?: "unknown", throwable)

        is SecurityException -> AppException.FileAccessDenied(throwable.message ?: "unknown", throwable)

        else -> if (throwable.javaClass.name.contains("SQL", ignoreCase = true)) {
            AppException.DatabaseError(cause = throwable)
        } else {
            AppException.Unknown(cause = throwable)
        }
    }
}
