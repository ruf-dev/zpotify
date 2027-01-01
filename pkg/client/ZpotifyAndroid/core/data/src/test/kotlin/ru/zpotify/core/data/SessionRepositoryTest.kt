package ru.zpotify.core.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SessionRepositoryTest {
    private class MemoryStore(
        var session: Session?,
    ) : SessionStore {
        var reads = 0
        var writeCalls = 0
        var readError: Exception? = null
        var writeError: Exception? = null
        var clearError: Exception? = null

        override suspend fun read(): Session? {
            reads++
            readError?.let { throw it }
            return session
        }

        override suspend fun write(session: Session) {
            writeCalls++
            writeError?.let { throw it }
            this.session = session
        }

        override suspend fun clear() {
            clearError?.let { throw it }
            session = null
        }
    }

    private val unexpired = Session("access", "refresh", 100, 200)
    private val expiredAccess = Session("old", "refresh", 0, 100)

    @Test
    fun sessionEpochBumpsOnLoginLogoutAndExpiryButNotTokenRefresh() =
        runTest {
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session =
                        Session("access-2", refreshToken, 500L, 1_000L)
                }
            val repository =
                SessionRepository(MemoryStore(null), refresher, StandardTestDispatcher(testScheduler)) { 10L }
            val initial = repository.sessionEpoch.value
            repository.save(Session("access-1", "refresh", 5L, 1_000L))
            val afterLogin = repository.sessionEpoch.value
            assertEquals(initial + 1L, afterLogin)

            assertEquals("access-2", repository.accessToken())
            assertEquals(afterLogin, repository.sessionEpoch.value)

            repository.signOut()
            assertEquals(afterLogin + 1L, repository.sessionEpoch.value)
            assertEquals(SessionState.SignedOut, repository.state.value)
        }

    @Test
    fun emptyStoreRestoresSignedOut() =
        runTest {
            val repository = SessionRepository(MemoryStore(null), unusedRefresher()) { 1 }
            assertEquals(SessionState.Restoring, repository.state.value)
            repository.restore()
            assertEquals(SessionState.SignedOut, repository.state.value)
        }

    @Test
    fun validSessionRestoresWithoutLogin() =
        runTest {
            val repository = SessionRepository(MemoryStore(unexpired), unusedRefresher()) { 1 }
            repository.restore()
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertEquals("access", repository.accessToken())
        }

    @Test
    fun signOutClearsStoredSessionAndReturnsSignedOut() =
        runTest {
            val store = MemoryStore(unexpired)
            val repository = SessionRepository(store, unusedRefresher()) { 1 }
            repository.restore()
            repository.signOut()
            assertEquals(SessionState.SignedOut, repository.state.value)
            assertNull(store.session)
            val result = runCatching { repository.accessToken() }
            assertTrue(result.exceptionOrNull() is SessionRejectedException)
        }

    @Test
    fun expiredRefreshClearsStoredSession() =
        runTest {
            val store = MemoryStore(Session("old", "refresh", 0, 1))
            val repository = SessionRepository(store, unusedRefresher()) { 1 }
            repository.restore()
            assertEquals(SessionState.Expired, repository.state.value)
            assertNull(store.session)
        }

    @Test
    fun expiredAccessRefreshesAndPersists() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val refreshed = Session("new", "next", 100, 200)
            val repository = SessionRepository(store, refresherReturning(refreshed)) { 1 }
            repository.restore()
            assertEquals("new", repository.accessToken())
            assertEquals(refreshed, store.session)
            assertEquals(SessionState.SignedIn, repository.state.value)
        }

    @Test
    fun concurrentRequestsShareRefreshAcrossThreads() =
        runTest {
            val store = MemoryStore(expiredAccess)
            var calls = 0
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session {
                        calls++
                        delay(100)
                        return Session("new", "next", 100, 200)
                    }
                }
            val repository = SessionRepository(store, refresher) { 1 }
            repository.restore()
            val tokens =
                withContext(Dispatchers.Default) {
                    List(10) { async { repository.accessToken() } }.awaitAll()
                }
            assertEquals(List(10) { "new" }, tokens)
            assertEquals(1, calls)
        }

    @Test
    fun concurrentRequestsShareRefreshFailure() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val release = CompletableDeferred<Unit>()
            val failure = IOException("outage")
            var calls = 0
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session {
                        calls++
                        release.await()
                        throw failure
                    }
                }
            val repository =
                SessionRepository(
                    store,
                    refresher,
                    nowMillis = { 1 },
                    refreshDispatcher = StandardTestDispatcher(testScheduler),
                )
            repository.restore()
            val outcomes = List(10) { async { runCatching { repository.accessToken() } } }
            runCurrent()
            release.complete(Unit)
            val results = outcomes.awaitAll()
            assertEquals(1, calls)
            results.forEach { result ->
                val error = result.exceptionOrNull()
                assertTrue(error is IOException)
                assertEquals("outage", error?.message)
            }
            assertEquals(expiredAccess, store.session)
        }

    @Test
    fun cancellingOneCallerDoesNotCancelSharedRefresh() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val release = CompletableDeferred<Unit>()
            var calls = 0
            var refreshCancelled = false
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session {
                        calls++
                        try {
                            release.await()
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            refreshCancelled = true
                            throw error
                        }
                        return Session("new", "next", 100, 200)
                    }
                }
            val repository =
                SessionRepository(
                    store,
                    refresher,
                    nowMillis = { 1 },
                    refreshDispatcher = StandardTestDispatcher(testScheduler),
                )
            repository.restore()
            val cancelledCaller = async { repository.accessToken() }
            runCurrent()
            val remainingCaller = async { repository.accessToken() }
            runCurrent()
            cancelledCaller.cancelAndJoin()
            release.complete(Unit)
            assertEquals("new", remainingCaller.await())
            assertFalse(refreshCancelled)
            assertEquals(1, calls)
        }

    @Test
    fun refreshWriteFailureKeepsRotatedSessionAndRetriesPersistence() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val refreshed = Session("new", "next", 100, 200)
            val writeFailure = IOException("disk full")
            store.writeError = writeFailure
            var calls = 0
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session {
                        calls++
                        return refreshed
                    }
                }
            val repository = SessionRepository(store, refresher) { 1 }
            repository.restore()
            val failure = runCatching { repository.accessToken() }.exceptionOrNull()
            assertTrue(failure is SessionPersistenceException)
            assertTrue(hasCause(failure, writeFailure))
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertEquals(expiredAccess, store.session)
            store.writeError = null
            assertEquals("new", repository.accessToken())
            assertEquals(refreshed, store.session)
            assertEquals(1, calls)
        }

    @Test
    fun rejectedRefreshInvalidatesSession() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session = throw SessionRejectedException()
                }
            val repository = SessionRepository(store, refresher) { 1 }
            repository.restore()
            try {
                repository.accessToken()
                fail("Refresh rejection must be visible")
            } catch (_: SessionRejectedException) {
            }
            assertEquals(SessionState.Expired, repository.state.value)
            assertNull(store.session)
        }

    @Test
    fun clearFailureAfterRefreshRejectionIsNotReportedAsExpired() =
        runTest {
            val clearFailure = IOException("clear failed")
            val store = MemoryStore(expiredAccess).apply { clearError = clearFailure }
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session = throw SessionRejectedException()
                }
            val repository = SessionRepository(store, refresher) { 1 }
            repository.restore()
            val failure = runCatching { repository.accessToken() }.exceptionOrNull()
            assertTrue(failure is SessionStorageException)
            assertTrue(hasCause(failure, clearFailure))
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertEquals(expiredAccess, store.session)
        }

    @Test
    fun transientRefreshFailureRetainsSession() =
        runTest {
            val store = MemoryStore(expiredAccess)
            val refresher =
                object : SessionRefresher {
                    override suspend fun refresh(refreshToken: String): Session = throw IOException()
                }
            val repository = SessionRepository(store, refresher) { 1 }
            repository.restore()
            try {
                repository.accessToken()
                fail("Refresh failure must be visible")
            } catch (_: IOException) {
            }
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertEquals(expiredAccess, store.session)
        }

    @Test
    fun storageFailureReturnsToLoginWithReason() =
        runTest {
            val store = MemoryStore(null).apply { readError = IOException() }
            val repository = SessionRepository(store, unusedRefresher()) { 1 }
            repository.restore()
            assertEquals(SessionState.Expired, repository.state.value)
        }

    @Test
    fun unreadableSessionClearFailurePropagatesWithoutExpiredState() =
        runTest {
            val clearFailure = IOException("clear failed")
            val store =
                MemoryStore(null).apply {
                    readError = IOException("read failed")
                    clearError = clearFailure
                }
            val repository = SessionRepository(store, unusedRefresher()) { 1 }
            val failure = runCatching { repository.restore() }.exceptionOrNull()
            assertTrue(failure is SessionStorageException)
            assertTrue(hasCause(failure, clearFailure))
            assertEquals(SessionState.Restoring, repository.state.value)
        }

    @Test
    fun sessionStringIsRedacted() {
        assertFalse(unexpired.toString().contains("access"))
        assertFalse(unexpired.toString().contains("refresh"))
        assertTrue(unexpired.toString().contains("redacted"))
    }

    private fun hasCause(
        error: Throwable?,
        expected: Throwable,
    ): Boolean = generateSequence(error) { it.cause }.any { it === expected }

    private fun unusedRefresher(): SessionRefresher =
        object : SessionRefresher {
            override suspend fun refresh(refreshToken: String): Session = error("Unexpected refresh")
        }

    private fun refresherReturning(session: Session): SessionRefresher =
        object : SessionRefresher {
            override suspend fun refresh(refreshToken: String): Session = session
        }
}
