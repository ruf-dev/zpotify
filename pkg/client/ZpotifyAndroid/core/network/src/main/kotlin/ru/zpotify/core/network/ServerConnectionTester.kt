package ru.zpotify.core.network

import io.grpc.ManagedChannelBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import ru.zpotify.api.grpc.AuthAPIGrpcKt.AuthAPICoroutineStub
import ru.zpotify.api.grpc.GetAuthMethods
import ru.zpotify.core.data.ServerConfig
import java.util.concurrent.TimeUnit

class ServerConnectionTester {
    suspend fun testServer(
        server: ServerConfig,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): AuthMethodsInfo =
        withContext(Dispatchers.IO) {
            withTimeout(timeoutMs) {
                val channelBuilder = ManagedChannelBuilder.forAddress(server.host, server.port)
                if (server.useTls) channelBuilder.useTransportSecurity() else channelBuilder.usePlaintext()
                val channel = channelBuilder.build()
                try {
                    val stub = AuthAPICoroutineStub(channel).withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                    val response = stub.getAuthMethods(GetAuthMethods.Request.getDefaultInstance())
                    response.toAuthMethodsInfo()
                } finally {
                    channel.shutdownNow()
                }
            }
        }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
    }
}
