package ru.zpotify.feature.player

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.grpc.ManagedChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import ru.zpotify.core.data.ListeningEndReason
import ru.zpotify.core.data.ListeningEvent
import ru.zpotify.core.data.ListeningOutboxStore
import ru.zpotify.core.data.ListeningResultStatus
import ru.zpotify.core.data.ListeningSession
import ru.zpotify.core.data.MAX_LISTENING_BATCH_EVENTS
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.SessionRejectedException
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionState
import ru.zpotify.core.network.LISTENING_UPLOAD_TIMEOUT_MS
import ru.zpotify.core.network.PlaybackGateway
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PlaybackLifecycleEntryPoint {
    fun playbackEventCollector(): PlaybackEventCollector

    fun crossPlayCoordinator(): CrossPlayCoordinator
}

fun startPlaybackLifecycle(context: Context) {
    runCatching {
        val entryPoint =
            EntryPointAccessors.fromApplication(
                applicationContextOf(context),
                PlaybackLifecycleEntryPoint::class.java,
            )
        entryPoint.playbackEventCollector().start()
        entryPoint.crossPlayCoordinator().start()
    }
}

internal fun shutdownPlaybackCollector(context: Context) {
    runCatching {
        EntryPointAccessors
            .fromApplication(applicationContextOf(context), PlaybackLifecycleEntryPoint::class.java)
            .playbackEventCollector()
            .onPlaybackServiceShutdown()
    }
}

private fun applicationContextOf(context: Context): Context = context.applicationContext ?: context

/**
 * Process-wide singleton listening-statistics collector. Started lazily from authenticated session UI
 * in ZpotifyApp and from PlaybackService.onCreate via [PlaybackLifecycleEntryPoint]. All state and disk
 * work runs on Dispatchers.IO and analytics failures are never surfaced to playback UI.
 */
@Singleton
@Suppress("TooManyFunctions")
class PlaybackEventCollector
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val playback: PlaybackController,
        private val gateway: PlaybackGateway,
        private val sessions: SessionRepository,
        private val serverConfigStore: ServerConfigStore,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val prefs = context.getSharedPreferences(STATS_PREFS_NAME, Context.MODE_PRIVATE)
        private val outbox = ListeningOutboxStore(File(context.filesDir, OUTBOX_DIR_NAME))
        private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
        private val machineLock = Any()
        private val flushLock = Mutex()
        private val started = AtomicBoolean(false)

        private var accountJob: Job? = null
        private var activeAccountKey: String? = null
        private var activeMachine: ListeningSession? = null

        @Volatile
        private var lastKnownToken: String? = null

        fun start() {
            if (!started.compareAndSet(false, true)) return
            scope.launch { observeSessionLifecycle() }
        }

        private suspend fun observeSessionLifecycle() {
            var lastEpoch = -1L
            var trackingSignedIn = false
            sessions.sessionEpoch.collect { epoch ->
                if (epoch == lastEpoch) return@collect
                lastEpoch = epoch
                val state = sessions.state.value
                when (state) {
                    SessionState.SignedIn -> {
                        if (trackingSignedIn) {
                            endAccountSession(ListeningEndReason.LOGOUT)
                        }
                        trackingSignedIn = true
                        startAccountSession()
                    }

                    SessionState.SignedOut,
                    SessionState.Expired,
                    -> {
                        val hadActive = trackingSignedIn || hasActiveAccountWork()
                        trackingSignedIn = false
                        if (hadActive) {
                            endAccountSession(
                                if (state == SessionState.Expired) {
                                    ListeningEndReason.SESSION_EXPIRED
                                } else {
                                    ListeningEndReason.LOGOUT
                                },
                            )
                        }
                    }

                    SessionState.Restoring -> {}
                }
            }
        }

        private fun hasActiveAccountWork(): Boolean =
            synchronized(machineLock) { activeAccountKey != null || accountJob != null }

        private fun startAccountSession() {
            synchronized(machineLock) {
                accountJob?.cancel()
                val job =
                    scope.launch {
                        val selfJob = coroutineContext[Job]
                        val username = resolveUsernameOrNull() ?: return@launch
                        if (sessions.state.value != SessionState.SignedIn) return@launch
                        val server = serverConfigStore.config.value
                        val accountKey = "${server.host}:${server.port}|$username"
                        val reporterId = reporterIdForAccount(accountKey)
                        outbox.activate(accountKey)
                        val machine = ListeningSession(reporterId = reporterId)
                        synchronized(machineLock) {
                            if (accountJob !== selfJob) return@launch
                            activeAccountKey = accountKey
                            activeMachine = machine
                        }
                        coroutineScope {
                            launch { collectPlayback(machine) }
                            launch { progressTicker(machine) }
                            launch { uploaderLoop(accountKey) }
                        }
                    }
                accountJob = job
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private suspend fun resolveUsernameOrNull(): String? {
            var resolved: String? = null
            while (currentCoroutineContext().isActive && resolved == null &&
                sessions.state.value == SessionState.SignedIn
            ) {
                try {
                    resolved = gateway.accountUsername()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    delay(ACCOUNT_RESOLVE_RETRY_MS)
                }
            }
            return resolved
        }

        private fun reporterIdForAccount(accountKey: String): String {
            val key = "reporter_id_$accountKey"
            prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let { return it }
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(key, created).apply()
            return created
        }

        private suspend fun collectPlayback(machine: ListeningSession) {
            playback.state.collect { playbackState ->
                val events = synchronized(machineLock) { machine.update(playbackState) }
                enqueueEvents(events)
            }
        }

        private suspend fun progressTicker(machine: ListeningSession) {
            while (currentCoroutineContext().isActive) {
                delay(TICK_INTERVAL_MS)
                val snapshot = playback.state.value
                val events = synchronized(machineLock) { machine.update(snapshot) }
                enqueueEvents(events)
            }
        }

        private suspend fun enqueueEvents(events: List<ListeningEvent>) {
            if (events.isEmpty()) return
            outbox.enqueue(events)
            wakeSignal.trySend(Unit)
        }

        private suspend fun uploaderLoop(accountKey: String) {
            var retryDelayMs = INITIAL_RETRY_DELAY_MS
            while (currentCoroutineContext().isActive && outbox.currentAccount() == accountKey) {
                val batch = outbox.peekBatch(MAX_LISTENING_BATCH_EVENTS)
                if (batch.isEmpty()) {
                    withTimeoutOrNull(IDLE_WAKE_TIMEOUT_MS) { wakeSignal.receive() }
                    delay(NEW_EVENTS_DEBOUNCE_MS)
                    retryDelayMs = INITIAL_RETRY_DELAY_MS
                } else {
                    retryDelayMs = drainBatchAttempt(accountKey, batch, retryDelayMs)
                }
            }
        }

        private suspend fun drainBatchAttempt(
            accountKey: String,
            batch: List<ListeningEvent>,
            retryDelayMs: Long,
        ): Long {
            val token = resolveTokenOrNull()
            if (token == null) {
                delay(retryDelayMs)
                return nextRetryDelay(retryDelayMs)
            }
            val results = sendBatchOrNull(batch, token)
            val hadRemaining = outbox.applyBatchResult(accountKey, batch, results)
            return if (!hadRemaining) {
                INITIAL_RETRY_DELAY_MS
            } else {
                delay(retryDelayMs)
                nextRetryDelay(retryDelayMs)
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun sendBatchOrNull(
            batch: List<ListeningEvent>,
            token: String,
        ): Map<String, ListeningResultStatus>? =
            try {
                withTimeout(LISTENING_UPLOAD_TIMEOUT_MS) { gateway.reportEvents(batch, token) }
            } catch (_: TimeoutCancellationException) {
                null
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }

        private fun nextRetryDelay(current: Long): Long = (current * 2L).coerceAtMost(MAX_RETRY_DELAY_MS)

        private suspend fun endAccountSession(reason: ListeningEndReason) {
            val key: String?
            val finished: ListeningEvent?
            val job: Job?
            synchronized(machineLock) {
                key = activeAccountKey
                finished = activeMachine?.finish(reason)
                activeMachine = null
                activeAccountKey = null
                job = accountJob
                accountJob = null
            }
            job?.cancel()
            if (key != null) {
                if (finished != null) outbox.enqueue(listOf(finished))
                flushLock.withLock { withTimeoutOrNull(LOGOUT_FLUSH_TIMEOUT_MS) { flushPass(key) } }
                outbox.clearAccount(key)
            }
        }

        /**
         * Called from PlaybackService.onDestroy: emits APP_CLOSED on the active session and schedules a
         * best-effort bounded flush on the collector's IO SupervisorJob. Returns immediately on the main
         * thread; unsent events remain persisted in the account outbox file for the next app launch.
         */
        fun onPlaybackServiceShutdown() {
            scope.launch {
                val key: String?
                val finished: ListeningEvent?
                synchronized(machineLock) {
                    key = activeAccountKey
                    finished = activeMachine?.finish(ListeningEndReason.APP_CLOSED)
                }
                if (key != null && finished != null) {
                    outbox.enqueue(listOf(finished))
                    flushLock.withLock { withTimeoutOrNull(SERVICE_FLUSH_TIMEOUT_MS) { flushPass(key) } }
                }
            }
        }

        private suspend fun flushPass(accountKey: String) {
            var keepGoing = true
            while (keepGoing && currentCoroutineContext().isActive && outbox.currentAccount() == accountKey) {
                val batch = outbox.peekBatch(MAX_LISTENING_BATCH_EVENTS)
                val token = if (batch.isNotEmpty()) resolveTokenOrNull() else null
                if (batch.isEmpty() || token == null) {
                    keepGoing = false
                } else {
                    val results = sendBatchOrNull(batch, token)
                    if (results == null || outbox.applyBatchResult(accountKey, batch, results)) keepGoing = false
                }
            }
        }

        private suspend fun resolveTokenOrNull(): String? =
            try {
                val fresh = sessions.accessToken()
                lastKnownToken = fresh
                fresh
            } catch (error: CancellationException) {
                throw error
            } catch (_: SessionRejectedException) {
                lastKnownToken
            } catch (_: Exception) {
                lastKnownToken
            }

        private companion object {
            const val STATS_PREFS_NAME = "zpotify_listening_stats"
            const val OUTBOX_DIR_NAME = "playback_outbox"
            const val TICK_INTERVAL_MS = 1_000L
            const val ACCOUNT_RESOLVE_RETRY_MS = 5_000L
            const val IDLE_WAKE_TIMEOUT_MS = 30_000L
            const val NEW_EVENTS_DEBOUNCE_MS = 200L
            const val INITIAL_RETRY_DELAY_MS = 2_000L
            const val MAX_RETRY_DELAY_MS = 60_000L
            const val LOGOUT_FLUSH_TIMEOUT_MS = 3_000L
            const val SERVICE_FLUSH_TIMEOUT_MS = 2_500L
        }
    }
