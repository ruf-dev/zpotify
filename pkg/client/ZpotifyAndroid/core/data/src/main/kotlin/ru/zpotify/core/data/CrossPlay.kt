package ru.zpotify.core.data

import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

enum class CrossPlayClientType { ANDROID, WEB, DESKTOP, UNKNOWN }

data class CrossPlayQueueItem(
    val fileId: Long,
    val songId: Long? = null,
)

data class CrossPlayStreamUi(
    val streamId: String,
    val deviceId: String,
    val deviceName: String,
    val clientType: CrossPlayClientType,
    val trackTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long? = null,
    val isPlaying: Boolean = false,
    val isOnline: Boolean = true,
    val isThisDevice: Boolean = false,
    val fileId: Long = 0L,
    val songId: Long? = null,
    val queueTracks: List<CrossPlayQueueItem> = emptyList(),
    val queueCurrentIndex: Int = 0,
    val queueContextType: String = "",
    val queueContextId: String = "",
    val updatedAtEpochMs: Long = 0L,
) {
    val canPlayOnThisDevice: Boolean
        get() = fileId > 0L || queueTracks.any { it.fileId > 0L }
}

enum class CrossPlayError { COMMAND_FAILED, TARGET_OFFLINE, QUEUE_UNRESOLVABLE, GENERIC }

enum class CrossPlayBusyAction { COMMAND, PLAY_HERE }

data class CrossPlayUiState(
    val enabled: Boolean = false,
    val refreshing: Boolean = false,
    val streams: List<CrossPlayStreamUi> = emptyList(),
    val busyStreamId: String? = null,
    val busyAction: CrossPlayBusyAction? = null,
    val error: CrossPlayError? = null,
)

interface CrossPlayController {
    val state: StateFlow<CrossPlayUiState>

    fun refresh()

    fun playPause(stream: CrossPlayStreamUi)

    fun next(stream: CrossPlayStreamUi)

    fun previous(stream: CrossPlayStreamUi)

    fun seek(
        stream: CrossPlayStreamUi,
        positionMs: Long,
    )

    fun playOnThisDevice(stream: CrossPlayStreamUi)

    fun clearError()
}

object CrossPlayStreamList {
    fun snapshot(streams: List<CrossPlayStreamUi>): List<CrossPlayStreamUi> =
        streams.distinctBy { it.streamId }.sortedWith(streamOrder())

    fun upsert(
        current: List<CrossPlayStreamUi>,
        stream: CrossPlayStreamUi,
    ): List<CrossPlayStreamUi> {
        val others = current.filterNot { it.streamId == stream.streamId }
        return (others + stream).sortedWith(streamOrder())
    }

    fun remove(
        current: List<CrossPlayStreamUi>,
        streamId: String,
    ): List<CrossPlayStreamUi> = current.filterNot { it.streamId == streamId }

    private fun streamOrder(): Comparator<CrossPlayStreamUi> =
        compareByDescending<CrossPlayStreamUi> { it.isOnline }
            .thenByDescending { it.updatedAtEpochMs }
            .thenBy { it.deviceName.lowercase() }
            .thenBy { it.streamId }
}

enum class CrossPlayCommandKind { PLAY, PAUSE, NEXT, PREVIOUS, SEEK, PLAY_QUEUE, UNKNOWN }

data class CrossPlayIncomingCommand(
    val commandId: String,
    val targetDeviceId: String,
    val targetStreamId: String,
    val kind: CrossPlayCommandKind,
    val positionMs: Long? = null,
    val expiresAtEpochMs: Long,
    val hasQueue: Boolean = false,
)

fun shouldExecuteCrossPlayCommand(
    command: CrossPlayIncomingCommand,
    deviceId: String,
    streamId: String,
    nowEpochMs: Long,
    seenIds: Set<String>,
): Boolean {
    val idUsable = command.commandId.isNotBlank() && command.commandId !in seenIds
    val notExpired = command.expiresAtEpochMs > nowEpochMs
    val addressedToSelf = command.targetDeviceId == deviceId || command.targetStreamId == streamId
    val unknownKind = command.kind == CrossPlayCommandKind.UNKNOWN
    val missingQueue = command.kind == CrossPlayCommandKind.PLAY_QUEUE && !command.hasQueue
    return idUsable && notExpired && addressedToSelf && !unknownKind && !missingQueue
}

class CrossPlayCommandDeduplicator(
    private val deviceId: String,
    private val streamId: String,
    private val maxSeenIds: Int = MAX_SEEN_COMMAND_IDS,
) {
    private val seenIds = LinkedHashSet<String>()

    @Synchronized
    fun shouldExecuteAndMark(
        command: CrossPlayIncomingCommand,
        nowEpochMs: Long,
    ): Boolean {
        if (!shouldExecuteCrossPlayCommand(command, deviceId, streamId, nowEpochMs, seenIds)) return false
        seenIds.add(command.commandId)
        while (seenIds.size > maxSeenIds) {
            val oldest = seenIds.first()
            seenIds.remove(oldest)
        }
        return true
    }

    @Synchronized
    fun seenSnapshot(): Set<String> = seenIds.toSet()

    private companion object {
        const val MAX_SEEN_COMMAND_IDS = 256
    }
}

const val CROSS_PLAY_SEEK_REPORT_TOLERANCE_MS: Long = 2_500L

fun shouldReportCrossPlayNow(
    previous: PlaybackUiState?,
    current: PlaybackUiState,
    lastReportedPositionMs: Long,
    elapsedSinceReportMs: Long,
): Boolean {
    if ((current.currentSong?.fileId ?: 0L) <= 0L) return false
    val prev = previous ?: return true
    if (prev.currentSong?.id != current.currentSong?.id) return true
    if (prev.currentSong?.fileId != current.currentSong?.fileId) return true
    if (prev.isPlaying != current.isPlaying) return true
    if (prev.queueIndex != current.queueIndex || prev.queueSize != current.queueSize) return true
    if (prev.queue != current.queue) return true
    val expectedPosition =
        if (current.isPlaying) lastReportedPositionMs + elapsedSinceReportMs else lastReportedPositionMs
    return abs(current.positionMs - expectedPosition) > CROSS_PLAY_SEEK_REPORT_TOLERANCE_MS
}
