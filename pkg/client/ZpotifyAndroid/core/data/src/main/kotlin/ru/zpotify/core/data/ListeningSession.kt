package ru.zpotify.core.data

import android.os.SystemClock
import java.util.UUID

enum class ListeningEventType { STARTED, PROGRESS, FINISHED }

enum class ListeningEndReason { COMPLETED, TRACK_CHANGED, ERROR, LOGOUT, SESSION_EXPIRED, APP_CLOSED }

enum class ListeningSourceType { FAVORITES, PLAYLIST, ALBUM, ARTIST, SEARCH, FEED, DOWNLOADS, EXTERNAL }

const val MAX_LISTENING_COUNTER_MS: Long = 31L * 24L * 60L * 60L * 1000L
const val LISTENING_PROGRESS_INTERVAL_MS: Long = 30_000L
const val MAX_LISTENING_TITLE_CHARS: Int = 256
const val MAX_LISTENING_ARTISTS_CHARS: Int = 2048
const val MAX_LISTENING_SOURCE_ID_CHARS: Int = 128
const val MAX_LISTENING_ARTIST_UUIDS: Int = 20

private const val NIL_UUID = "00000000-0000-0000-0000-000000000000"
private val CANONICAL_UUID_REGEX =
    Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

data class ListeningEvent(
    val eventId: String,
    val reporterId: String,
    val sessionId: String,
    val revision: Int,
    val type: ListeningEventType,
    val songId: Long,
    val fileId: Long,
    val songTitle: String,
    val artistNames: String,
    val artistUuids: List<String>,
    val sourceType: ListeningSourceType,
    val sourceId: String,
    val listenedMs: Long,
    val positionMs: Long,
    val durationMs: Long,
    val endReason: ListeningEndReason? = null,
    val occurredAtMs: Long,
)

fun sanitizeListeningArtistUuids(uuids: List<String>): List<String> =
    uuids
        .filter { CANONICAL_UUID_REGEX.matches(it) && !it.equals(NIL_UUID, ignoreCase = true) }
        .distinct()
        .take(MAX_LISTENING_ARTIST_UUIDS)

private val SOURCE_TYPE_PREFIX_RULES: List<Pair<String, ListeningSourceType>> =
    listOf(
        "downloads" to ListeningSourceType.DOWNLOADS,
        "search" to ListeningSourceType.SEARCH,
        "home-liked" to ListeningSourceType.FAVORITES,
        "liked" to ListeningSourceType.FAVORITES,
        "favorites" to ListeningSourceType.FAVORITES,
        "album" to ListeningSourceType.ALBUM,
        "artist" to ListeningSourceType.ARTIST,
        "playlist" to ListeningSourceType.PLAYLIST,
        "feed" to ListeningSourceType.FEED,
    )

fun mapListeningSourceType(sourceId: String?): ListeningSourceType {
    val normalized = sourceId?.trim()?.lowercase().orEmpty()
    val matched =
        if (normalized == "home") {
            ListeningSourceType.FEED
        } else {
            SOURCE_TYPE_PREFIX_RULES.firstOrNull { normalized.startsWith(it.first) }?.second
        }
    return if (normalized.isEmpty()) ListeningSourceType.EXTERNAL else matched ?: ListeningSourceType.EXTERNAL
}

/**
 * Pure playback session state machine. [elapsedClock] is a monotonic clock (elapsedRealtime on Android)
 * used only for listened-time deltas; [wallClockMs] supplies the UTC epoch timestamp of emitted events.
 */
class ListeningSession(
    private val reporterId: String,
    private val elapsedClock: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private data class TrackKey(
        val songId: Long,
        val fileId: Long,
    )

    private data class TrackSnapshot(
        val key: TrackKey,
        val title: String,
        val artistNames: String,
        val artistUuids: List<String>,
    )

    private var activeTrack: TrackSnapshot? = null
    private var sourceId = ""
    private var sourceType = ListeningSourceType.EXTERNAL
    private var sessionId = ""
    private var revision = 0
    private var listenedMs = 0L
    private var emittedListenedMs = 0L
    private var positionMs = 0L
    private var durationMs = 0L
    private var lastElapsedMs = elapsedClock()
    private var playing = false
    private var blockedTrack: TrackKey? = null
    private var blockReason: ListeningEndReason? = null

    val isActive: Boolean get() = activeTrack != null

    fun update(state: PlaybackUiState): List<ListeningEvent> {
        val nowElapsed = elapsedClock()
        accrue(nowElapsed)
        lastElapsedMs = nowElapsed
        positionMs = state.positionMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS)
        durationMs = state.durationMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS)
        playing = state.isPlaying && !state.isBuffering
        val nowWall = wallClockMs()
        val events = mutableListOf<ListeningEvent>()
        val current = state.currentSong
        val currentKey = current?.let { TrackKey(it.id, it.fileId) }
        handleTrackChange(currentKey, nowWall, events)
        handleTerminalState(state, nowWall, events)
        if (activeTrack == null) startIfAllowed(state, current, currentKey, nowElapsed, nowWall, events)
        emitProgressIfDue(nowWall, events)
        return events
    }

    fun finish(reason: ListeningEndReason): ListeningEvent? {
        val nowElapsed = elapsedClock()
        accrue(nowElapsed)
        lastElapsedMs = nowElapsed
        val track = activeTrack ?: return null
        val result = buildEvent(ListeningEventType.FINISHED, wallClockMs(), reason)
        activeTrack = null
        playing = false
        if (reason != ListeningEndReason.TRACK_CHANGED) {
            blockedTrack = track.key
            blockReason = reason
        }
        return result
    }

    private fun handleTrackChange(
        currentKey: TrackKey?,
        nowWall: Long,
        events: MutableList<ListeningEvent>,
    ) {
        val active = activeTrack ?: return
        if (currentKey == active.key) return
        events += buildEvent(ListeningEventType.FINISHED, nowWall, ListeningEndReason.TRACK_CHANGED)
        activeTrack = null
    }

    private fun handleTerminalState(
        state: PlaybackUiState,
        nowWall: Long,
        events: MutableList<ListeningEvent>,
    ) {
        val track = activeTrack ?: return
        val reason =
            when {
                state.error -> ListeningEndReason.ERROR
                state.playbackEnded -> ListeningEndReason.COMPLETED
                else -> null
            } ?: return
        events += buildEvent(ListeningEventType.FINISHED, nowWall, reason)
        activeTrack = null
        playing = false
        blockedTrack = track.key
        blockReason = reason
    }

    @Suppress("LongParameterList")
    private fun startIfAllowed(
        state: PlaybackUiState,
        current: FavoriteSong?,
        currentKey: TrackKey?,
        nowElapsed: Long,
        nowWall: Long,
        events: MutableList<ListeningEvent>,
    ) {
        if (current == null || currentKey == null) return
        if (current.id <= 0L || current.fileId <= 0L) return
        if (blockedTrack == currentKey && !canUnblock(state)) return
        activeTrack =
            TrackSnapshot(
                key = currentKey,
                title = current.title.take(MAX_LISTENING_TITLE_CHARS),
                artistNames = current.artists.joinToString(", ") { it.name }.take(MAX_LISTENING_ARTISTS_CHARS),
                artistUuids = sanitizeListeningArtistUuids(current.artists.map { it.uuid }),
            )
        sourceId = state.sourceId.orEmpty().take(MAX_LISTENING_SOURCE_ID_CHARS)
        sourceType = mapListeningSourceType(state.sourceId)
        sessionId = newId()
        revision = 0
        listenedMs = 0L
        emittedListenedMs = 0L
        lastElapsedMs = nowElapsed
        blockedTrack = null
        blockReason = null
        events += buildEvent(ListeningEventType.STARTED, nowWall, null)
    }

    private fun canUnblock(state: PlaybackUiState): Boolean =
        when (blockReason) {
            ListeningEndReason.COMPLETED -> !state.playbackEnded && state.isPlaying
            ListeningEndReason.ERROR -> !state.error && state.isPlaying
            else -> false
        }

    private fun emitProgressIfDue(
        nowWall: Long,
        events: MutableList<ListeningEvent>,
    ) {
        if (activeTrack == null) return
        if (listenedMs - emittedListenedMs >= LISTENING_PROGRESS_INTERVAL_MS) {
            events += buildEvent(ListeningEventType.PROGRESS, nowWall, null)
            emittedListenedMs = listenedMs
        }
    }

    private fun accrue(nowElapsed: Long) {
        val delta = (nowElapsed - lastElapsedMs).coerceAtLeast(0L)
        if (activeTrack != null && playing) {
            listenedMs = (listenedMs + delta).coerceAtMost(MAX_LISTENING_COUNTER_MS)
        }
    }

    private fun buildEvent(
        type: ListeningEventType,
        nowWall: Long,
        reason: ListeningEndReason?,
    ): ListeningEvent {
        revision++
        val track = checkNotNull(activeTrack)
        return ListeningEvent(
            eventId = "$reporterId:$sessionId:$revision",
            reporterId = reporterId,
            sessionId = sessionId,
            revision = revision,
            type = type,
            songId = track.key.songId,
            fileId = track.key.fileId,
            songTitle = track.title,
            artistNames = track.artistNames,
            artistUuids = track.artistUuids,
            sourceType = sourceType,
            sourceId = sourceId,
            listenedMs = listenedMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS),
            positionMs = positionMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS),
            durationMs = durationMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS),
            endReason = reason,
            occurredAtMs = nowWall,
        )
    }
}
