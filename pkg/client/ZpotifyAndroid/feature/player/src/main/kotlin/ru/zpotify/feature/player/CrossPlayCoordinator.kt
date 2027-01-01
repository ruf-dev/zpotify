package ru.zpotify.feature.player

import android.content.Context
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import ru.zpotify.api.grpc.PlaybackClientType
import ru.zpotify.api.grpc.PlaybackCommand
import ru.zpotify.api.grpc.PlaybackCommandType
import ru.zpotify.api.grpc.PlaybackQueue
import ru.zpotify.api.grpc.PlaybackQueueItem
import ru.zpotify.api.grpc.PlaybackStream
import ru.zpotify.api.grpc.ReportPlaybackState
import ru.zpotify.api.grpc.SendPlaybackCommand
import ru.zpotify.api.grpc.WatchPlayback
import ru.zpotify.api.grpc.WatchPlayback.Response.EventCase
import ru.zpotify.core.data.CrossPlayBusyAction
import ru.zpotify.core.data.CrossPlayClientType
import ru.zpotify.core.data.CrossPlayCommandDeduplicator
import ru.zpotify.core.data.CrossPlayCommandKind
import ru.zpotify.core.data.CrossPlayController
import ru.zpotify.core.data.CrossPlayError
import ru.zpotify.core.data.CrossPlayIncomingCommand
import ru.zpotify.core.data.CrossPlayQueueItem
import ru.zpotify.core.data.CrossPlayStreamList
import ru.zpotify.core.data.CrossPlayStreamUi
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionState
import ru.zpotify.core.data.shouldReportCrossPlayNow
import ru.zpotify.core.network.PlaybackGateway
import ru.zpotify.core.network.StreamTrackMetadata
import ru.zpotify.core.network.cleanCrossPlayDeviceName
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

private data class QueuedRemoteCommand(
    val commandId: String,
    val kind: CrossPlayCommandKind,
    val positionMs: Long?,
    val queue: PlaybackQueue?,
)

private data class StreamMetaKey(
    val fileId: Long,
    val songId: Long?,
)

@Singleton
@Suppress("TooManyFunctions", "TooGenericExceptionCaught", "SwallowedException")
class CrossPlayCoordinator
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val playback: PlaybackController,
        private val gateway: PlaybackGateway,
        private val sessions: SessionRepository,
    ) : CrossPlayController {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val prefs = context.getSharedPreferences(CROSS_PLAY_PREFS_NAME, Context.MODE_PRIVATE)
        private val prefsLock = Any()
        private val deviceId: String = persistentUuid(KEY_DEVICE_ID)
        private val streamId: String = persistentUuid(KEY_STREAM_ID)
        private val deviceName: String =
            cleanCrossPlayDeviceName("${Build.MANUFACTURER} ${Build.MODEL}").ifBlank { "Android" }
        private val deduplicator = CrossPlayCommandDeduplicator(deviceId, streamId)
        private val lastAppliedCommandId = AtomicReference(prefs.getString(KEY_LAST_COMMAND_ID, "").orEmpty())

        private val mutableState = MutableStateFlow(CrossPlayUiState())
        override val state: StateFlow<CrossPlayUiState> = mutableState.asStateFlow()

        private val started = AtomicBoolean(false)
        private val enabledForSession = AtomicBoolean(false)
        private val sessionLock = Any()
        private var sessionJob: Job? = null

        private val reportSignal = Channel<Unit>(Channel.CONFLATED)
        private val commandChannel = Channel<QueuedRemoteCommand>(Channel.UNLIMITED)
        private val metadataLock = Any()
        private val metadataCache = mutableMapOf<StreamMetaKey, StreamTrackMetadata>()
        private val metadataInFlight = mutableSetOf<StreamMetaKey>()
        private val metadataGeneration = AtomicLong(0L)

        @Volatile private var lastKnownToken: String? = null

        @Volatile private var lastReportedPlayback: PlaybackUiState? = null

        @Volatile private var lastReportedPositionMs: Long = 0L

        @Volatile private var lastReportElapsedMs: Long = 0L

        fun start() {
            if (!started.compareAndSet(false, true)) return
            scope.launch { observeSession() }
            scope.launch { consumeRemoteCommands() }
        }

        override fun refresh() {
            scope.launch {
                if (sessions.state.value != SessionState.SignedIn) return@launch
                if (enabledForSession.get()) mutableState.update { it.copy(refreshing = true) }
                val enabled = checkCapabilitiesSafely() && sessions.state.value == SessionState.SignedIn
                restartEnabledSession(enabled)
                if (!enabled) {
                    mutableState.update { it.copy(enabled = false, refreshing = false, streams = emptyList()) }
                    return@launch
                }
                mutableState.update { it.copy(enabled = true) }
                val streams = runCatchingListStreams()
                val local = playback.state.value
                val mapped = streams?.let { list -> mapProtoStreams(list, local) }
                mutableState.update { state ->
                    val merged = mapped ?: state.streams
                    state.copy(
                        enabled = true,
                        refreshing = false,
                        streams = CrossPlayStreamList.snapshot(merged),
                    )
                }
            }
        }

        override fun playPause(stream: CrossPlayStreamUi) {
            val type =
                if (stream.isPlaying) {
                    PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE
                } else {
                    PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY
                }
            sendUiCommand(stream.streamId, type, positionMs = null)
        }

        override fun next(stream: CrossPlayStreamUi) {
            sendUiCommand(stream.streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT, positionMs = null)
        }

        override fun previous(stream: CrossPlayStreamUi) {
            sendUiCommand(stream.streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PREVIOUS, positionMs = null)
        }

        override fun seek(
            stream: CrossPlayStreamUi,
            positionMs: Long,
        ) {
            sendUiCommand(stream.streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK, positionMs = positionMs)
        }

        override fun playOnThisDevice(stream: CrossPlayStreamUi) {
            if (!mutableState.value.enabled) return
            if (mutableState.value.busyStreamId != null) return
            mutableState.update {
                it.copy(busyStreamId = stream.streamId, busyAction = CrossPlayBusyAction.PLAY_HERE, error = null)
            }
            scope.launch {
                try {
                    val items = crossPlayQueueProtoItems(stream)
                    val currentIndex = if (stream.queueTracks.isEmpty()) 0 else stream.queueCurrentIndex
                    val resolved = gateway.resolveQueue(items, currentIndex)
                    if (resolved.tracks.isEmpty()) {
                        mutableState.update { it.copy(error = CrossPlayError.QUEUE_UNRESOLVABLE) }
                    } else {
                        val source =
                            stream.queueContextId
                                .ifBlank {
                                    stream.queueContextType
                                }.ifBlank { CROSS_PLAY_SOURCE }
                        playback.playQueue(source, resolved.tracks, resolved.startIndex, null)
                        if (stream.positionMs > 0L) playback.seekToPosition(stream.positionMs)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(error = CrossPlayError.QUEUE_UNRESOLVABLE) }
                } finally {
                    clearBusy()
                }
            }
        }

        override fun clearError() {
            mutableState.update { it.copy(error = null) }
        }

        private suspend fun observeSession() {
            var lastEpoch = -1L
            var trackingSignedIn = false
            sessions.sessionEpoch.collect { epoch ->
                if (epoch == lastEpoch) return@collect
                lastEpoch = epoch
                val sessionState = sessions.state.value
                when (sessionState) {
                    SessionState.SignedIn -> {
                        if (trackingSignedIn) stopSessionJobs()
                        trackingSignedIn = true
                        scope.launch { runCrossPlaySession() }
                    }

                    SessionState.SignedOut,
                    SessionState.Expired,
                    -> {
                        if (trackingSignedIn || enabledForSession.get()) {
                            stopSessionJobs()
                            mutableState.value = CrossPlayUiState()
                            val token = lastKnownToken
                            scope.launch { closeStreamBestEffort(token) }
                        }
                        trackingSignedIn = false
                    }

                    SessionState.Restoring -> {}
                }
            }
        }

        private suspend fun runCrossPlaySession() {
            val enabled = checkCapabilitiesSafely() && sessions.state.value == SessionState.SignedIn
            restartEnabledSession(enabled)
            if (enabled) {
                mutableState.update { it.copy(enabled = true) }
            } else {
                mutableState.update { it.copy(enabled = false, refreshing = false) }
            }
        }

        private suspend fun runEnabledLoops() {
            coroutineScope {
                launch { watchLoop() }
                launch { reportingLoop() }
            }
        }

        private fun restartEnabledSession(enabled: Boolean) {
            synchronized(sessionLock) {
                sessionJob?.cancel()
                enabledForSession.set(enabled)
                sessionJob = if (enabled) scope.launch { runEnabledLoops() } else null
            }
        }

        private fun stopSessionJobs() {
            restartEnabledSession(false)
            metadataGeneration.incrementAndGet()
            synchronized(metadataLock) {
                metadataCache.clear()
                metadataInFlight.clear()
            }
        }

        private fun mapProtoStreams(
            streams: List<PlaybackStream>,
            local: PlaybackUiState = playback.state.value,
        ): List<CrossPlayStreamUi> {
            val base = streams.map { stream -> stream.toCrossPlayStreamUi(deviceId, streamId, local) }
            val merged = base.map { row -> applyCachedMetadata(row, local) }
            val missing =
                merged
                    .mapNotNull { row ->
                        if (isLocalTrackRow(row, local)) return@mapNotNull null
                        val titleReady = !row.trackTitle.isNullOrBlank()
                        val durationReady = (row.durationMs ?: 0L) > 0L
                        if (titleReady && durationReady) null else metadataKeyFor(row)
                    }.distinct()
            requestMissingMetadata(missing)
            return merged
        }

        private fun isLocalTrackRow(
            row: CrossPlayStreamUi,
            local: PlaybackUiState,
        ): Boolean = row.isThisDevice && row.fileId == local.currentSong?.fileId

        private fun applyCachedMetadata(
            row: CrossPlayStreamUi,
            local: PlaybackUiState,
        ): CrossPlayStreamUi {
            if (isLocalTrackRow(row, local)) {
                return row.copy(trackTitle = local.currentSong?.title ?: row.trackTitle, durationMs = local.durationMs)
            }
            val key = metadataKeyFor(row)
            val cached = if (key != null) synchronized(metadataLock) { metadataCache[key] } else null
            return row.copy(
                trackTitle = cached?.title?.takeIf { it.isNotBlank() } ?: row.trackTitle,
                durationMs = row.durationMs?.takeIf { it > 0L } ?: cached?.durationMs?.takeIf { it > 0L },
            )
        }

        private fun metadataKeyFor(row: CrossPlayStreamUi): StreamMetaKey? {
            if (row.fileId <= 0L) return null
            val directSongId = row.songId?.takeIf { it > 0L }
            val currentItem = row.queueTracks.getOrNull(row.queueCurrentIndex)
            val queueSongId =
                currentItem?.songId?.takeIf { it > 0L }
                    ?: row.queueTracks
                        .firstOrNull { item -> item.fileId == row.fileId && (item.songId ?: 0L) > 0L }
                        ?.songId
            return StreamMetaKey(row.fileId, directSongId ?: queueSongId)
        }

        private fun requestMissingMetadata(keys: List<StreamMetaKey>) {
            if (keys.isEmpty()) return
            val generation = metadataGeneration.get()
            val toFetch =
                synchronized(metadataLock) {
                    keys.filter { !metadataCache.containsKey(it) }.distinct().filter { metadataInFlight.add(it) }
                }
            if (toFetch.isEmpty()) return
            scope.launch { fetchMetadataBatch(toFetch, generation) }
        }

        private suspend fun fetchMetadataBatch(
            keys: List<StreamMetaKey>,
            generation: Long,
        ) {
            val fetched: Map<StreamMetaKey, StreamTrackMetadata> =
                coroutineScope {
                    val semaphore = Semaphore(METADATA_LOOKUP_CONCURRENCY)
                    keys
                        .map { key -> async { semaphore.withPermit { key to fetchOneMetadata(key) } } }
                        .awaitAll()
                        .toMap()
                }
            val applied =
                synchronized(metadataLock) {
                    if (metadataGeneration.get() != generation) {
                        false
                    } else {
                        metadataCache.putAll(fetched)
                        metadataInFlight.removeAll(keys.toSet())
                        true
                    }
                }
            if (!applied) return
            mutableState.update { state ->
                if (state.streams.isEmpty()) {
                    state
                } else {
                    state.copy(streams = state.streams.map { row -> applyCachedMetadata(row, playback.state.value) })
                }
            }
        }

        private suspend fun fetchOneMetadata(key: StreamMetaKey): StreamTrackMetadata =
            try {
                gateway.streamTrackMetadata(key.fileId, key.songId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                StreamTrackMetadata(null, 0L)
            }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private suspend fun checkCapabilitiesSafely(): Boolean =
            try {
                withTimeout(CAPABILITIES_TIMEOUT_MS) { gateway.getCapabilities() }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }

        @Suppress("ReturnCount")
        private suspend fun watchLoop() {
            var backoffMs = INITIAL_WATCH_BACKOFF_MS
            while (currentCoroutineContext().isActive && enabledForSession.get()) {
                val token = resolveTokenOrNull()
                if (token == null) return
                try {
                    gateway.watchPlayback(deviceId, token).collect { response ->
                        backoffMs = INITIAL_WATCH_BACKOFF_MS
                        handleWatchResponse(response)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (!enabledForSession.get()) return
                }
                if (!currentCoroutineContext().isActive || !enabledForSession.get()) return
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(MAX_WATCH_BACKOFF_MS)
            }
        }

        private fun handleWatchResponse(response: WatchPlayback.Response) {
            when (response.eventCase) {
                EventCase.SNAPSHOT -> {
                    val mapped = mapProtoStreams(response.snapshot.streamsList)
                    mutableState.update { it.copy(streams = CrossPlayStreamList.snapshot(mapped)) }
                }

                EventCase.STREAM_UPSERT -> {
                    val stream = mapProtoStreams(listOf(response.streamUpsert.stream)).first()
                    mutableState.update { state ->
                        state.copy(streams = CrossPlayStreamList.upsert(state.streams, stream))
                    }
                }

                EventCase.STREAM_REMOVED -> {
                    val removedId = response.streamRemoved.streamId
                    mutableState.update { state ->
                        state.copy(streams = CrossPlayStreamList.remove(state.streams, removedId))
                    }
                }

                EventCase.COMMAND -> {
                    val command = response.command
                    val mapped = command.toCrossPlayIncomingCommand()
                    val nowMs = System.currentTimeMillis()
                    if (deduplicator.shouldExecuteAndMark(mapped, nowMs) && enabledForSession.get()) {
                        commandChannel.trySend(command.toQueuedRemoteCommand())
                    }
                }

                EventCase.HEARTBEAT,
                EventCase.EVENT_NOT_SET,
                -> {}
            }
        }

        private suspend fun consumeRemoteCommands() {
            for (command in commandChannel) {
                if (!enabledForSession.get() || !currentCoroutineContext().isActive) continue
                executeRemoteCommand(command)
            }
        }

        private suspend fun executeRemoteCommand(command: QueuedRemoteCommand) {
            try {
                when (command.kind) {
                    CrossPlayCommandKind.PLAY -> playback.play()
                    CrossPlayCommandKind.PAUSE -> playback.pause()
                    CrossPlayCommandKind.NEXT -> playback.next()
                    CrossPlayCommandKind.PREVIOUS -> playback.previous()
                    CrossPlayCommandKind.SEEK -> playback.seekToPosition(command.positionMs ?: 0L)
                    CrossPlayCommandKind.PLAY_QUEUE -> playRemoteQueue(command.queue, command.positionMs)
                    CrossPlayCommandKind.UNKNOWN -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Remote command failures never break local playback or the coordinator scope.
            }
            val applied = command.commandId.take(MAX_ID_LENGTH)
            lastAppliedCommandId.set(applied)
            prefs.edit().putString(KEY_LAST_COMMAND_ID, applied).apply()
            reportSignal.trySend(Unit)
        }

        private suspend fun playRemoteQueue(
            queue: PlaybackQueue?,
            positionMs: Long?,
        ) {
            if (queue == null) return
            val resolved = gateway.resolveQueue(queue.tracksList, queue.currentIndex)
            if (resolved.tracks.isEmpty()) return
            val source = queue.contextId.ifBlank { queue.contextType }.ifBlank { CROSS_PLAY_SOURCE }
            playback.playQueue(source, resolved.tracks, resolved.startIndex, null)
            playback.seekToPosition(positionMs ?: 0L)
        }

        private suspend fun reportingLoop() {
            coroutineScope {
                launch { collectPlaybackForReports() }
                launch {
                    while (currentCoroutineContext().isActive) {
                        withTimeoutOrNull(STATE_REPORT_INTERVAL_MS) { reportSignal.receive() }
                        reportOnceSafely()
                    }
                }
            }
        }

        private suspend fun collectPlaybackForReports() {
            playback.state.collect { next ->
                val nowElapsed = SystemClock.elapsedRealtime()
                val shouldReport =
                    shouldReportCrossPlayNow(
                        previous = lastReportedPlayback,
                        current = next,
                        lastReportedPositionMs = lastReportedPositionMs,
                        elapsedSinceReportMs = (nowElapsed - lastReportElapsedMs).coerceAtLeast(0L),
                    )
                if (shouldReport) reportOnceSafely()
            }
        }

        private suspend fun reportOnceSafely() {
            if (!enabledForSession.get()) return
            val current = playback.state.value
            val fileId = current.currentSong?.fileId ?: 0L
            if (fileId <= 0L) return
            val request = buildStateReportRequest(current, fileId, nextClientSeq())
            try {
                val response =
                    withTimeout(REPORT_RPC_TIMEOUT_MS) {
                        gateway.reportPlaybackState(request)
                    }
                lastReportedPlayback = current
                lastReportedPositionMs = current.positionMs
                lastReportElapsedMs = SystemClock.elapsedRealtime()
                if (response.hasStream() && response.stream.streamId.isNotBlank()) {
                    val ownStream = mapProtoStreams(listOf(response.stream), current).first()
                    mutableState.update { state ->
                        if (!state.enabled) {
                            state
                        } else {
                            state.copy(
                                streams = CrossPlayStreamList.upsert(state.streams, ownStream),
                            )
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // State reporting is best-effort; retry on next change or 5s tick.
            }
        }

        private fun buildStateReportRequest(
            current: PlaybackUiState,
            fileId: Long,
            clientSeq: Long,
        ): ReportPlaybackState.Request {
            val sourceSongs = current.queue.ifEmpty { listOfNotNull(current.currentSong) }
            val queueItems = sourceSongs.filter { it.fileId > 0L }.take(MAX_QUEUE_ITEMS)
            val queueIndex =
                current.queueIndex.coerceIn(0, (queueItems.size - 1).coerceAtLeast(0))
            val queueBuilder =
                PlaybackQueue
                    .newBuilder()
                    .addAllTracks(queueItems.map { it.toPlaybackQueueItem() })
                    .setCurrentIndex(queueIndex)
                    .setContextType(mapQueueContextType(current.sourceId))
                    .setContextId(current.sourceId.orEmpty().take(MAX_CONTEXT_ID_LENGTH))
            val builder =
                ReportPlaybackState.Request
                    .newBuilder()
                    .setStreamId(streamId)
                    .setDeviceId(deviceId)
                    .setDeviceName(deviceName)
                    .setClientType(PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID)
                    .setFileId(fileId)
                    .setPositionMs(current.positionMs.coerceAtLeast(0L))
                    .setIsPlaying(current.isPlaying)
                    .setClientSeq(clientSeq)
                    .setLastAppliedCommandId(lastAppliedCommandId.get().take(MAX_ID_LENGTH))
            val songId = current.currentSong?.id ?: 0L
            if (songId > 0L) builder.setSongId(songId)
            if (queueItems.isNotEmpty()) builder.setQueue(queueBuilder.build())
            return builder.build()
        }

        private fun nextClientSeq(): Long =
            synchronized(prefsLock) {
                val next = prefs.getLong(KEY_CLIENT_SEQ, 0L) + 1L
                prefs.edit().putLong(KEY_CLIENT_SEQ, next).commit()
                next
            }

        private fun sendUiCommand(
            targetStreamId: String,
            type: PlaybackCommandType,
            positionMs: Long?,
        ) {
            if (!mutableState.value.enabled || targetStreamId.isBlank()) return
            if (mutableState.value.busyStreamId != null) return
            mutableState.update {
                it.copy(busyStreamId = targetStreamId, busyAction = CrossPlayBusyAction.COMMAND, error = null)
            }
            scope.launch {
                try {
                    val builder =
                        SendPlaybackCommand.Request
                            .newBuilder()
                            .setCommandId(UUID.randomUUID().toString())
                            .setTargetStreamId(targetStreamId)
                            .setType(type)
                    if (positionMs != null) builder.setPositionMs(positionMs.coerceAtLeast(0L))
                    val response = gateway.sendPlaybackCommand(builder.build())
                    if (!response.delivered) mutableState.update { it.copy(error = CrossPlayError.TARGET_OFFLINE) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val mapped =
                        if (isOfflineError(
                                error,
                            )
                        ) {
                            CrossPlayError.TARGET_OFFLINE
                        } else {
                            CrossPlayError.COMMAND_FAILED
                        }
                    mutableState.update { it.copy(error = mapped) }
                } finally {
                    clearBusy()
                }
            }
        }

        private fun isOfflineError(error: Exception): Boolean {
            val status =
                when (error) {
                    is StatusException -> error.status
                    is StatusRuntimeException -> error.status
                    else -> Status.fromThrowable(error)
                }
            val code = status?.code
            return code == Status.Code.FAILED_PRECONDITION || code == Status.Code.NOT_FOUND
        }

        private fun clearBusy() {
            mutableState.update { it.copy(busyStreamId = null, busyAction = null) }
        }

        private suspend fun closeStreamBestEffort(token: String?) {
            if (token.isNullOrBlank()) return
            try {
                withTimeoutOrNull(CLOSE_STREAM_TIMEOUT_MS) {
                    gateway.closePlaybackStream(streamId, deviceId, token)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Best-effort close on logout; server also expires inactive streams.
            }
        }

        private suspend fun runCatchingListStreams() =
            try {
                gateway.listPlaybackStreams()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }

        private suspend fun resolveTokenOrNull(): String? =
            try {
                val fresh = sessions.accessToken()
                lastKnownToken = fresh
                fresh
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }

        private fun persistentUuid(key: String): String {
            prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let { return it }
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(key, created).commit()
            return created
        }

        private companion object {
            const val CROSS_PLAY_PREFS_NAME = "zpotify_cross_play"
            const val KEY_DEVICE_ID = "device_id"
            const val KEY_STREAM_ID = "stream_id"
            const val KEY_CLIENT_SEQ = "client_seq"
            const val KEY_LAST_COMMAND_ID = "last_applied_command_id"
            const val CROSS_PLAY_SOURCE = "cross-play"
            const val CAPABILITIES_TIMEOUT_MS = 15_000L
            const val REPORT_RPC_TIMEOUT_MS = 10_000L
            const val STATE_REPORT_INTERVAL_MS = 5_000L
            const val CLOSE_STREAM_TIMEOUT_MS = 3_000L
            const val INITIAL_WATCH_BACKOFF_MS = 1_000L
            const val MAX_WATCH_BACKOFF_MS = 15_000L
            const val MAX_ID_LENGTH = 64
            const val MAX_CONTEXT_ID_LENGTH = 128
            const val MAX_QUEUE_ITEMS = 500
            const val METADATA_LOOKUP_CONCURRENCY = 4
        }
    }

internal fun PlaybackStream.toCrossPlayStreamUi(
    ownDeviceId: String,
    ownStreamId: String,
    localPlayback: PlaybackUiState,
): CrossPlayStreamUi {
    val deviceMatches = ownDeviceId.isNotBlank() && this.deviceId == ownDeviceId
    val streamMatches = ownStreamId.isNotBlank() && this.streamId == ownStreamId
    val isLocal = deviceMatches || streamMatches
    val sameAsLocal = isLocal && fileId == localPlayback.currentSong?.fileId
    val queueData = if (hasQueue()) queue else null
    val queueTracks =
        queueData
            ?.tracksList
            ?.map { item ->
                CrossPlayQueueItem(item.fileId, if (item.hasSongId()) item.songId else null)
            }.orEmpty()
    val timestamp = updatedAt
    val updatedSeconds = timestamp.seconds * MILLIS_PER_SECOND + timestamp.nanos / NANOS_PER_MILLI
    val updatedAtMs = if (hasUpdatedAt()) updatedSeconds else 0L
    return CrossPlayStreamUi(
        streamId = this.streamId,
        deviceId = this.deviceId,
        deviceName = this.deviceName,
        clientType = clientType.toDomainClientType(),
        trackTitle = if (sameAsLocal) localPlayback.currentSong?.title else null,
        positionMs = if (sameAsLocal) localPlayback.positionMs else positionMs.coerceAtLeast(0L),
        durationMs = if (sameAsLocal) localPlayback.durationMs else null,
        isPlaying = if (sameAsLocal) localPlayback.isPlaying else this.isPlaying,
        isOnline = isOnline,
        isThisDevice = isLocal,
        fileId = fileId,
        songId = if (hasSongId()) songId else null,
        queueTracks = queueTracks,
        queueCurrentIndex = queueData?.currentIndex ?: 0,
        queueContextType = queueData?.contextType.orEmpty(),
        queueContextId = queueData?.contextId.orEmpty(),
        updatedAtEpochMs = updatedAtMs,
    )
}

internal fun PlaybackCommand.toCrossPlayIncomingCommand(): CrossPlayIncomingCommand {
    val timestamp = expiresAt
    val expiresMillis = timestamp.seconds * MILLIS_PER_SECOND + timestamp.nanos / NANOS_PER_MILLI
    val expiresAt = if (hasExpiresAt()) expiresMillis else 0L
    return CrossPlayIncomingCommand(
        commandId = commandId,
        targetDeviceId = targetDeviceId,
        targetStreamId = targetStreamId,
        kind = type.toDomainCommandKind(),
        positionMs = if (hasPositionMs()) positionMs else null,
        expiresAtEpochMs = expiresAt,
        hasQueue = hasQueue(),
    )
}

private fun PlaybackCommand.toQueuedRemoteCommand() =
    QueuedRemoteCommand(
        commandId = commandId,
        kind = type.toDomainCommandKind(),
        positionMs = if (hasPositionMs()) positionMs else null,
        queue = if (hasQueue()) queue else null,
    )

private fun PlaybackCommandType.toDomainCommandKind(): CrossPlayCommandKind =
    when (this) {
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY -> CrossPlayCommandKind.PLAY
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE -> CrossPlayCommandKind.PAUSE
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT -> CrossPlayCommandKind.NEXT
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PREVIOUS -> CrossPlayCommandKind.PREVIOUS
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK -> CrossPlayCommandKind.SEEK
        PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY_QUEUE -> CrossPlayCommandKind.PLAY_QUEUE
        else -> CrossPlayCommandKind.UNKNOWN
    }

internal fun PlaybackClientType.toDomainClientType(): CrossPlayClientType =
    when (this) {
        PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID -> CrossPlayClientType.ANDROID
        PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB -> CrossPlayClientType.WEB
        PlaybackClientType.PLAYBACK_CLIENT_TYPE_DESKTOP -> CrossPlayClientType.DESKTOP
        else -> CrossPlayClientType.UNKNOWN
    }

private fun crossPlayQueueProtoItems(stream: CrossPlayStreamUi): List<PlaybackQueueItem> {
    val source =
        if (stream.queueTracks.isNotEmpty()) {
            stream.queueTracks
        } else {
            listOf(
                CrossPlayQueueItem(stream.fileId, stream.songId),
            )
        }
    return source.filter { it.fileId > 0L }.take(MAX_CROSS_PLAY_QUEUE_ITEMS).map { item ->
        val builder = PlaybackQueueItem.newBuilder().setFileId(item.fileId)
        val songId = item.songId
        if (songId != null && songId > 0L) builder.setSongId(songId)
        builder.build()
    }
}

private fun mapQueueContextType(sourceId: String?): String {
    val normalized = sourceId?.lowercase().orEmpty()
    return when {
        normalized == "home-liked" || normalized.startsWith("favorites") -> "favorites"
        normalized == "downloads" -> "downloads"
        normalized == "search" -> "search"
        else -> "playlist"
    }
}

private fun ru.zpotify.core.data.FavoriteSong.toPlaybackQueueItem(): PlaybackQueueItem {
    val builder = PlaybackQueueItem.newBuilder().setFileId(fileId)
    if (id > 0L) builder.setSongId(id)
    return builder.build()
}

private const val MAX_CROSS_PLAY_QUEUE_ITEMS = 500
private const val MILLIS_PER_SECOND = 1_000L
private const val NANOS_PER_MILLI = 1_000_000L
