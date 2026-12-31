package ru.zpotify.core.network

import io.grpc.CallOptions
import io.grpc.Channel
import io.grpc.ClientCall
import io.grpc.MethodDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.AuthAPIGrpcKt.AuthAPICoroutineStub
import ru.zpotify.api.grpc.GetAuthMethods
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRefresher
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionStore

@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticatedCallTest {
    private class MemoryStore(
        var session: Session?,
    ) : SessionStore {
        override suspend fun read(): Session? = session

        override suspend fun write(session: Session) {
            this.session = session
        }

        override suspend fun clear() {
            session = null
        }
    }

    private object NoNetworkChannel : Channel() {
        override fun <Request, Response> newCall(
            method: MethodDescriptor<Request, Response>,
            options: CallOptions,
        ): ClientCall<Request, Response> = error("Network is not used in this test")

        override fun authority(): String = "test"
    }

    private val stub = AuthAPICoroutineStub(NoNetworkChannel)
    private val request = GetAuthMethods.Request.getDefaultInstance()

    @Test
    fun authenticatedCallAttachesRawTokenAndDeadline() =
        runTest {
            val repository = repositoryWith(Session("raw-token", "refresh", 100, 200))
            repository.restore()
            val authenticatedCall = AuthenticatedCall(repository)
            val token =
                authenticatedCall.execute(stub, request) { deadlineStub, _, headers ->
                    assertNotNull(deadlineStub.callOptions.deadline)
                    headers.get(authorizationKey)
                }
            assertEquals("raw-token", token)
        }

    @Test
    fun callerCancellationCancelsRefreshWithoutBlockingCaller() =
        runTest {
            val started = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session {
                        started.complete(Unit)
                        try {
                            awaitCancellation()
                        } catch (error: CancellationException) {
                            cancelled.complete(Unit)
                            throw error
                        }
                        error("Unreachable")
                    }
                }
            val repository =
                SessionRepository(
                    MemoryStore(Session("old", "refresh", 0, 100)),
                    refresher,
                    nowMillis = { 1 },
                    refreshDispatcher = StandardTestDispatcher(testScheduler),
                )
            repository.restore()
            var rpcCalls = 0
            val job =
                launch {
                    AuthenticatedCall(repository).execute(stub, request) { _, _, _ ->
                        rpcCalls++
                    }
                }
            runCurrent()
            assertTrue(started.isCompleted)
            job.cancel()
            job.join()
            runCurrent()
            assertTrue(cancelled.isCompleted)
            assertEquals(0, rpcCalls)
        }

    @Test
    fun timeoutCancelsRpc() =
        runTest {
            val repository = repositoryWith(Session("access", "refresh", 100, 200))
            repository.restore()
            val cancelled = CompletableDeferred<Unit>()
            val failure =
                runCatching {
                    AuthenticatedCall(repository, timeoutMillis = 50).execute(stub, request) { _, _, _ ->
                        try {
                            awaitCancellation()
                        } finally {
                            cancelled.complete(Unit)
                        }
                    }
                }.exceptionOrNull()
            assertTrue(failure is TimeoutCancellationException)
            assertTrue(cancelled.isCompleted)
        }

    private fun repositoryWith(session: Session): SessionRepository =
        SessionRepository(
            MemoryStore(session),
            object : SessionRefresher {
                override suspend fun refresh(refreshToken: String): Session = error("Not used")
            },
        ) { 1 }
}
