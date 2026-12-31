package ru.zpotify.core.network

import io.grpc.Metadata
import io.grpc.kotlin.AbstractCoroutineStub
import kotlinx.coroutines.withTimeout
import ru.zpotify.core.data.SessionRepository
import java.util.concurrent.TimeUnit

internal val authorizationKey: Metadata.Key<String> =
    Metadata.Key.of(
        "authorization",
        Metadata.ASCII_STRING_MARSHALLER,
    )

internal const val RPC_DEADLINE_SECONDS = 15L
internal val RPC_TIMEOUT_MILLIS = TimeUnit.SECONDS.toMillis(RPC_DEADLINE_SECONDS)

internal fun attachAuthorization(
    headers: Metadata,
    token: String,
) {
    headers.put(authorizationKey, token)
}

class AuthenticatedCall(
    private val sessions: SessionRepository,
    private val timeoutMillis: Long = RPC_TIMEOUT_MILLIS,
) {
    suspend fun <Stub : AbstractCoroutineStub<Stub>, Request, Response> execute(
        stub: Stub,
        request: Request,
        call: suspend (Stub, Request, Metadata) -> Response,
    ): Response =
        withTimeout(timeoutMillis) {
            val headers = Metadata()
            attachAuthorization(headers, sessions.accessToken())
            val deadlineStub = stub.withDeadlineAfter(RPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
            call(deadlineStub, request, headers)
        }
}
