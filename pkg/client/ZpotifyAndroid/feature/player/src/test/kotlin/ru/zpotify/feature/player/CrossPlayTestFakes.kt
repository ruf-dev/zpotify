package ru.zpotify.feature.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import ru.zpotify.api.grpc.ListPlaybackStreams
import ru.zpotify.api.grpc.PlaybackQueueItem
import ru.zpotify.api.grpc.PlaybackStream
import ru.zpotify.api.grpc.ReportPlaybackState
import ru.zpotify.api.grpc.SendPlaybackCommand
import ru.zpotify.api.grpc.WatchPlayback
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.ListeningEvent
import ru.zpotify.core.data.ListeningResultStatus
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRefresher
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.network.PlaybackGateway
import ru.zpotify.core.network.ResolvedPlaybackQueue
import ru.zpotify.core.network.StreamTrackMetadata
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

internal class TestPlaybackController(
    initial: PlaybackUiState = PlaybackUiState(),
) : PlaybackController {
    private val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<PlaybackUiState> = mutableState

    val playQueueCalls = CopyOnWriteArrayList<Triple<String, List<FavoriteSong>, Int>>()
    val seekPositions = CopyOnWriteArrayList<Long>()
    val playCalls = AtomicInteger(0)
    val pauseCalls = AtomicInteger(0)
    val nextCalls = AtomicInteger(0)
    val previousCalls = AtomicInteger(0)
    val clearCalls = AtomicInteger(0)

    override fun playQueue(
        sourceId: String,
        tracks: List<FavoriteSong>,
        startIndex: Int,
        fallbackCoverPath: String?,
    ) {
        playQueueCalls.add(Triple(sourceId, tracks, startIndex))
    }

    override fun play() {
        playCalls.incrementAndGet()
    }

    override fun pause() {
        pauseCalls.incrementAndGet()
    }

    override fun togglePlayPause() {
        playCalls.incrementAndGet()
    }

    override fun next() {
        nextCalls.incrementAndGet()
    }

    override fun previous() {
        previousCalls.incrementAndGet()
    }

    override fun seekToFraction(fraction: Float) = Unit

    override fun seekToPosition(positionMs: Long) {
        seekPositions.add(positionMs)
    }

    override fun clear() {
        clearCalls.incrementAndGet()
        mutableState.value = PlaybackUiState()
    }

    fun emit(value: PlaybackUiState) {
        mutableState.value = value
    }
}

internal class FakePlaybackGateway : PlaybackGateway {
    var username: String = "alice"
    var capabilities: Boolean = true
    val watchFlow = MutableSharedFlow<WatchPlayback.Response>(replay = 32, extraBufferCapacity = 64)
    val watchCalls = AtomicInteger(0)
    val capabilitiesCalls = AtomicInteger(0)
    val reportAttempts = AtomicInteger(0)
    val reportedEvents = CopyOnWriteArrayList<ListeningEvent>()
    val sentCommands = CopyOnWriteArrayList<SendPlaybackCommand.Request>()
    val stateReports = CopyOnWriteArrayList<ReportPlaybackState.Request>()
    val closeStreamCalls = CopyOnWriteArrayList<String>()
    val resolveQueueCalls = CopyOnWriteArrayList<List<PlaybackQueueItem>>()
    var resolveQueueResult: ResolvedPlaybackQueue? = null
    var reportHandler: ((List<ListeningEvent>) -> Map<String, ListeningResultStatus>)? = null

    override suspend fun accountUsername(): String = username

    override suspend fun getCapabilities(): Boolean {
        capabilitiesCalls.incrementAndGet()
        return capabilities
    }

    override suspend fun reportEvents(
        events: List<ListeningEvent>,
        token: String?,
    ): Map<String, ListeningResultStatus> {
        reportAttempts.incrementAndGet()
        val custom = reportHandler
        if (custom != null) {
            return custom(events)
        } else {
            reportedEvents.addAll(events)
            return events.associate { it.eventId to ListeningResultStatus.ACCEPTED }
        }
    }

    override fun watchPlayback(
        deviceId: String,
        token: String,
    ): Flow<WatchPlayback.Response> {
        watchCalls.incrementAndGet()
        return watchFlow
    }

    override suspend fun listPlaybackStreams(): List<PlaybackStream> = emptyList()

    override suspend fun reportPlaybackState(request: ReportPlaybackState.Request): ReportPlaybackState.Response {
        stateReports.add(request)
        return ReportPlaybackState.Response.getDefaultInstance()
    }

    override suspend fun sendPlaybackCommand(request: SendPlaybackCommand.Request): SendPlaybackCommand.Response {
        sentCommands.add(request)
        return SendPlaybackCommand.Response
            .newBuilder()
            .setDelivered(true)
            .build()
    }

    override suspend fun closePlaybackStream(
        streamId: String,
        deviceId: String,
        token: String?,
    ) {
        closeStreamCalls.add(streamId)
    }

    override suspend fun resolveQueue(
        items: List<PlaybackQueueItem>,
        currentIndex: Int,
    ): ResolvedPlaybackQueue {
        resolveQueueCalls.add(items)
        resolveQueueResult?.let { return it }
        val tracks =
            items.mapIndexed { index, item ->
                FavoriteSong(
                    id = if (item.hasSongId()) item.songId else item.fileId,
                    title = "Resolved $index",
                    artists = emptyList(),
                    durationSec = 120,
                    filePath = "tracks/${item.fileId}.mp3",
                    fileId = item.fileId,
                    coverPath = null,
                )
            }
        val safeIndex = currentIndex.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        return ResolvedPlaybackQueue(tracks, safeIndex)
    }

    val metadataLookups = CopyOnWriteArrayList<Pair<Long, Long?>>()
    var metadataHandler: ((fileId: Long, songId: Long?) -> StreamTrackMetadata)? = null

    override suspend fun streamTrackMetadata(
        fileId: Long,
        songId: Long?,
    ): StreamTrackMetadata {
        metadataLookups.add(fileId to songId)
        return metadataHandler?.invoke(fileId, songId) ?: StreamTrackMetadata("Track $fileId", 180_000L)
    }
}

internal class MemorySessionStore : SessionStore {
    @Volatile var stored: Session? = null

    override suspend fun read(): Session? = stored

    override suspend fun write(session: Session) {
        stored = session
    }

    override suspend fun clear() {
        stored = null
    }
}

internal fun testSessionRepository(): SessionRepository {
    val store = MemorySessionStore()
    val refresher =
        object : SessionRefresher {
            override suspend fun refresh(refreshToken: String): Session = error("Unexpected refresh")
        }
    return SessionRepository(store, refresher)
}

internal suspend fun saveSignedInSession(sessions: SessionRepository) {
    sessions.save(
        Session(
            accessToken = "token-1",
            refreshToken = "refresh-1",
            accessExpiresAtMillis = System.currentTimeMillis() + 3_600_000L,
            refreshExpiresAtMillis = System.currentTimeMillis() + 86_400_000L,
        ),
    )
}

internal fun testServerConfigStore(): ServerConfigStore {
    val config = ServerConfig(host = "127.0.0.1", port = 8087, useTls = false)
    return object : ServerConfigStore {
        override val config: MutableStateFlow<ServerConfig> = MutableStateFlow(config)
        override val defaultConfig: ServerConfig = config

        override fun setConfig(config: ServerConfig) {
            this.config.value = config
        }

        override fun resetToDefault() = Unit
    }
}

internal suspend fun awaitCondition(
    timeoutMs: Long = 10_000L,
    diagnostic: () -> String = { "" },
    condition: () -> Boolean,
) {
    try {
        withTimeout(timeoutMs) {
            while (!condition()) delay(25L)
        }
    } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
        throw AssertionError("Timed out waiting for condition. State: ${diagnostic()}", error)
    }
}
