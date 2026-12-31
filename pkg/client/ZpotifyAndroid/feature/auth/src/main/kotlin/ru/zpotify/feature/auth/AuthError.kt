package ru.zpotify.feature.auth

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import ru.zpotify.core.data.SessionRejectedException

enum class AuthError {
    InvalidCredentials,
    TelegramRejected,
    Unavailable,
    Configuration,
    Cancelled,
    SessionExpired,
    Unknown,
}

fun Throwable.toAuthError(): AuthError =
    when (this) {
        is SessionRejectedException -> AuthError.SessionExpired

        is StatusException -> status.code.toAuthError()

        is StatusRuntimeException -> status.code.toAuthError()

        is java.net.UnknownHostException,
        is java.net.SocketTimeoutException,
        is java.io.IOException,
        -> AuthError.Unavailable

        else -> AuthError.Unknown
    }

fun Throwable.toTelegramAuthError(): AuthError {
    val error = toAuthError()
    return if (error == AuthError.InvalidCredentials) AuthError.TelegramRejected else error
}

internal fun Throwable.authDiagnostic(): String =
    when (this) {
        is StatusException -> "gRPC ${status.code}: ${status.description.orEmpty()}"
        is StatusRuntimeException -> "gRPC ${status.code}: ${status.description.orEmpty()}"
        else -> this::class.java.simpleName
    }

private fun Status.Code.toAuthError(): AuthError =
    when (this) {
        Status.Code.UNAUTHENTICATED,
        Status.Code.PERMISSION_DENIED,
        -> AuthError.InvalidCredentials

        Status.Code.UNAVAILABLE,
        Status.Code.DEADLINE_EXCEEDED,
        Status.Code.RESOURCE_EXHAUSTED,
        -> AuthError.Unavailable

        Status.Code.CANCELLED -> AuthError.Cancelled

        else -> AuthError.Unknown
    }
