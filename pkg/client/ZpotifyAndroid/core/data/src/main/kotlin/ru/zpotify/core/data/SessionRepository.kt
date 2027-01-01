package ru.zpotify.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Session(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAtMillis: Long,
    val refreshExpiresAtMillis: Long,
) {
    override fun toString(): String = "Session(redacted)"
}

sealed interface SessionState {
    data object Restoring : SessionState

    data object SignedOut : SessionState

    data object Expired : SessionState

    data object SignedIn : SessionState
}

interface SessionStore {
    suspend fun read(): Session?

    suspend fun write(session: Session)

    suspend fun clear()
}

interface SessionRefresher {
    suspend fun refresh(refreshToken: String): Session
}

class SessionRejectedException : Exception()

open class SessionStorageException(
    message: String,
    cause: Throwable,
) : Exception(message, cause)

class SessionPersistenceException(
    cause: Throwable,
) : SessionStorageException("The refreshed session could not be persisted", cause)

class SessionRepository(
    private val store: SessionStore,
    private val refresher: SessionRefresher,
    refreshDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private val refreshScope = CoroutineScope(SupervisorJob() + refreshDispatcher)
    private var currentSession: Session? = null
    private var pendingPersistence: Session? = null
    private var refreshCall: RefreshCall? = null
    private var refreshGeneration = 0L
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Restoring)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()
    private val mutableSessionEpoch = MutableStateFlow(0L)

    /** Monotonic counter bumped on session identity changes (restore/login/logout/expiry), never on token refresh. */
    val sessionEpoch: StateFlow<Long> = mutableSessionEpoch.asStateFlow()

    suspend fun restore() =
        lock.withLock {
            val session =
                try {
                    store.read()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    invalidate()
                    return@withLock
                }
            when {
                session == null -> {
                    currentSession = null
                    pendingPersistence = null
                    mutableState.value = SessionState.SignedOut
                }

                session.refreshExpiresAtMillis <= nowMillis() -> {
                    invalidate()
                }

                else -> {
                    currentSession = session
                    pendingPersistence = null
                    mutableState.value = SessionState.SignedIn
                }
            }
            mutableSessionEpoch.value += 1L
        }

    suspend fun save(session: Session) =
        lock.withLock {
            store.write(session)
            currentSession = session
            pendingPersistence = null
            mutableState.value = SessionState.SignedIn
            mutableSessionEpoch.value += 1L
        }

    suspend fun signOut() =
        lock.withLock {
            refreshGeneration++
            refreshCall?.deferred?.cancel()
            refreshCall = null
            currentSession = null
            pendingPersistence = null
            store.clear()
            mutableState.value = SessionState.SignedOut
            mutableSessionEpoch.value += 1L
        }

    suspend fun accessToken(): String {
        val result =
            lock.withLock {
                val existingCall = refreshCall
                if (existingCall != null) {
                    existingCall.awaiters++
                    return@withLock SharedAccessToken(existingCall)
                }
                retryPendingPersistence()
                val current = currentSession ?: throw SessionRejectedException()
                if (current.accessExpiresAtMillis > nowMillis()) {
                    return@withLock DirectAccessToken(current.accessToken)
                }
                if (current.refreshExpiresAtMillis <= nowMillis()) {
                    invalidate()
                    throw SessionRejectedException()
                }
                refreshGeneration++
                val generation = refreshGeneration
                val deferred = refreshScope.async { refresh(current, generation) }
                val call = RefreshCall(deferred, awaiters = 1)
                refreshCall = call
                SharedAccessToken(call)
            }
        if (result is DirectAccessToken) return result.token
        val call = (result as SharedAccessToken).call
        return try {
            call.deferred.await()
        } finally {
            withContext(NonCancellable) {
                releaseRefreshCall(call)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught", "ThrowsCount")
    private suspend fun refresh(
        expected: Session,
        generation: Long,
    ): String {
        if (expected.refreshExpiresAtMillis <= nowMillis()) {
            lock.withLock {
                if (isCurrent(expected, generation)) invalidate()
            }
            throw SessionRejectedException()
        }
        val refreshed =
            try {
                refresher.refresh(expected.refreshToken)
            } catch (error: CancellationException) {
                throw error
            } catch (error: SessionRejectedException) {
                lock.withLock {
                    if (isCurrent(expected, generation)) invalidate()
                }
                throw error
            }
        return lock.withLock {
            if (!isCurrent(expected, generation)) {
                val replacement = currentSession
                if (replacement != null && replacement.accessExpiresAtMillis > nowMillis()) {
                    return@withLock replacement.accessToken
                }
                throw SessionRejectedException()
            }
            currentSession = refreshed
            pendingPersistence = refreshed
            mutableState.value = SessionState.SignedIn
            try {
                store.write(refreshed)
                pendingPersistence = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw SessionPersistenceException(error)
            }
            refreshed.accessToken
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun retryPendingPersistence() {
        val pending = pendingPersistence ?: return
        try {
            store.write(pending)
            pendingPersistence = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw SessionPersistenceException(error)
        }
    }

    private fun isCurrent(
        expected: Session,
        generation: Long,
    ): Boolean = currentSession == expected && refreshGeneration == generation

    private suspend fun releaseRefreshCall(call: RefreshCall) {
        lock.withLock {
            if (refreshCall !== call) return@withLock
            call.awaiters--
            if (call.awaiters == 0) {
                if (call.deferred.isActive) {
                    refreshGeneration++
                    call.deferred.cancel()
                }
                refreshCall = null
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun invalidate() {
        currentSession = null
        pendingPersistence = null
        try {
            store.clear()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw SessionStorageException("The invalid session could not be cleared", error)
        }
        mutableState.value = SessionState.Expired
        mutableSessionEpoch.value += 1L
    }

    private class RefreshCall(
        val deferred: Deferred<String>,
        var awaiters: Int,
    )

    private class DirectAccessToken(
        val token: String,
    )

    private class SharedAccessToken(
        val call: RefreshCall,
    )
}
