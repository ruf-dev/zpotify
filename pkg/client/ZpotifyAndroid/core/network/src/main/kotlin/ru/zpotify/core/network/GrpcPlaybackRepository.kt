package ru.zpotify.core.network

import com.google.protobuf.Timestamp
import io.grpc.ManagedChannel
import io.grpc.Metadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import ru.zpotify.api.grpc.CheckSongsByFileIds
import ru.zpotify.api.grpc.ClosePlaybackStream
import ru.zpotify.api.grpc.FileInfo
import ru.zpotify.api.grpc.FileMetaAPIGrpcKt.FileMetaAPICoroutineStub
import ru.zpotify.api.grpc.GetFile
import ru.zpotify.api.grpc.GetPlaybackCapabilities
import ru.zpotify.api.grpc.GetSong
import ru.zpotify.api.grpc.ListPlaybackStreams
import ru.zpotify.api.grpc.Me
import ru.zpotify.api.grpc.PlaybackAPIGrpcKt.PlaybackAPICoroutineStub
import ru.zpotify.api.grpc.PlaybackEvent
import ru.zpotify.api.grpc.PlaybackQueueItem
import ru.zpotify.api.grpc.PlaybackStream
import ru.zpotify.api.grpc.ReportEvents
import ru.zpotify.api.grpc.ReportPlaybackState
import ru.zpotify.api.grpc.SendPlaybackCommand
import ru.zpotify.api.grpc.SongAPIGrpcKt.SongAPICoroutineStub
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.api.grpc.UserAPIGrpcKt.UserAPICoroutineStub
import ru.zpotify.api.grpc.WatchPlayback
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.ListeningEndReason
import ru.zpotify.core.data.ListeningEvent
import ru.zpotify.core.data.ListeningEventType
import ru.zpotify.core.data.ListeningResultStatus
import ru.zpotify.core.data.ListeningSourceType
import ru.zpotify.core.data.MAX_LISTENING_ARTISTS_CHARS
import ru.zpotify.core.data.MAX_LISTENING_BATCH_EVENTS
import ru.zpotify.core.data.MAX_LISTENING_COUNTER_MS
import ru.zpotify.core.data.MAX_LISTENING_SOURCE_ID_CHARS
import ru.zpotify.core.data.MAX_LISTENING_TITLE_CHARS
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.sanitizeListeningArtistUuids
import java.util.TimeZone
import ru.zpotify.api.grpc.PlaybackClientType as ProtoClientType
import ru.zpotify.api.grpc.PlaybackEndReason as ProtoEndReason
import ru.zpotify.api.grpc.PlaybackEventType as ProtoEventType
import ru.zpotify.api.grpc.PlaybackResultStatus as ProtoResultStatus
import ru.zpotify.api.grpc.PlaybackSourceType as ProtoSourceType

const val LISTENING_UPLOAD_TIMEOUT_MS: Long = 10_000L
private const val CROSS_PLAY_UNARY_TIMEOUT_MS: Long = 10_000L
private const val CROSS_PLAY_CLOSE_TIMEOUT_MS: Long = 3_000L
private const val MAX_RESOLVED_QUEUE_ITEMS = 500
private const val CHECK_SONGS_CHUNK = 100
private const val MAX_CONCURRENT_SONG_LOOKUPS = 8
private const val MAX_DEVICE_NAME_CHARS = 100
private const val MAX_EVENT_ID_CHARS = 128

data class ResolvedPlaybackQueue(
    val tracks: List<FavoriteSong>,
    val startIndex: Int,
)

data class StreamTrackMetadata(
    val title: String?,
    val durationMs: Long,
)

interface PlaybackGateway {
    suspend fun accountUsername(): String

    suspend fun getCapabilities(): Boolean

    suspend fun reportEvents(
        events: List<ListeningEvent>,
        token: String? = null,
    ): Map<String, ListeningResultStatus>

    fun watchPlayback(
        deviceId: String,
        token: String,
    ): Flow<WatchPlayback.Response>

    suspend fun listPlaybackStreams(): List<PlaybackStream>

    suspend fun reportPlaybackState(request: ReportPlaybackState.Request): ReportPlaybackState.Response

    suspend fun sendPlaybackCommand(request: SendPlaybackCommand.Request): SendPlaybackCommand.Response

    suspend fun closePlaybackStream(
        streamId: String,
        deviceId: String,
        token: String? = null,
    )

    suspend fun resolveQueue(
        items: List<PlaybackQueueItem>,
        currentIndex: Int,
    ): ResolvedPlaybackQueue

    suspend fun streamTrackMetadata(
        fileId: Long,
        songId: Long?,
    ): StreamTrackMetadata
}

@Suppress("TooManyFunctions")
class GrpcPlaybackRepository(
    channel: ManagedChannel,
    private val sessions: SessionRepository,
    private val clientVersion: String,
) : PlaybackGateway {
    private val playbackStub = PlaybackAPICoroutineStub(channel)
    private val userStub = UserAPICoroutineStub(channel)
    private val songStub = SongAPICoroutineStub(channel)
    private val fileStub = FileMetaAPICoroutineStub(channel)

    override suspend fun accountUsername(): String =
        unary(RPC_TIMEOUT_MILLIS) { headers ->
            userStub.me(Me.Request.getDefaultInstance(), headers)
        }.let { response ->
            check(response.hasUserData()) { "Me response missing user data" }
            val username = response.userData.username.trim()
            check(username.isNotEmpty()) { "Me response missing username" }
            username
        }

    override suspend fun getCapabilities(): Boolean =
        unary(RPC_TIMEOUT_MILLIS) { headers ->
            playbackStub.getPlaybackCapabilities(GetPlaybackCapabilities.Request.getDefaultInstance(), headers)
        }.enabled

    override suspend fun reportEvents(
        events: List<ListeningEvent>,
        token: String?,
    ): Map<String, ListeningResultStatus> {
        if (events.isEmpty()) return emptyMap()
        val batch = events.take(MAX_LISTENING_BATCH_EVENTS)
        val protoEvents = batch.map { event -> event.toProtoPlaybackEvent(clientVersion) }
        val request =
            ReportEvents.Request
                .newBuilder()
                .addAllEvents(protoEvents)
                .build()
        val response =
            unary(LISTENING_UPLOAD_TIMEOUT_MS, explicitToken = token) { headers ->
                playbackStub.reportEvents(request, headers)
            }
        return response.resultsList.associate { result ->
            result.eventId to result.status.toDomainResultStatus()
        }
    }

    override fun watchPlayback(
        deviceId: String,
        token: String,
    ): Flow<WatchPlayback.Response> {
        val headers = Metadata()
        attachAuthorization(headers, token)
        val request =
            WatchPlayback.Request
                .newBuilder()
                .setDeviceId(deviceId)
                .build()
        return playbackStub.watchPlayback(request, headers)
    }

    override suspend fun listPlaybackStreams(): List<PlaybackStream> =
        unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
            playbackStub.listPlaybackStreams(ListPlaybackStreams.Request.getDefaultInstance(), headers)
        }.streamsList

    override suspend fun reportPlaybackState(request: ReportPlaybackState.Request): ReportPlaybackState.Response =
        unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
            playbackStub.reportPlaybackState(request, headers)
        }

    override suspend fun sendPlaybackCommand(request: SendPlaybackCommand.Request): SendPlaybackCommand.Response =
        unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
            playbackStub.sendPlaybackCommand(request, headers)
        }

    override suspend fun closePlaybackStream(
        streamId: String,
        deviceId: String,
        token: String?,
    ) {
        val request =
            ClosePlaybackStream.Request
                .newBuilder()
                .setStreamId(streamId)
                .setDeviceId(deviceId)
                .build()
        withTimeout(CROSS_PLAY_CLOSE_TIMEOUT_MS) {
            val resolvedToken = explicitOrSessionToken(token)
            val headers = Metadata()
            attachAuthorization(headers, resolvedToken)
            playbackStub.closePlaybackStream(request, headers)
        }
    }

    override suspend fun resolveQueue(
        items: List<PlaybackQueueItem>,
        currentIndex: Int,
    ): ResolvedPlaybackQueue {
        val indexed =
            items.take(MAX_RESOLVED_QUEUE_ITEMS).mapIndexedNotNull { index, item ->
                if (item.fileId > 0L) index to item else null
            }
        if (indexed.isEmpty()) return ResolvedPlaybackQueue(emptyList(), 0)

        val missingSongFileIds =
            indexed
                .mapNotNull { (_, item) ->
                    if (item.hasSongId() && item.songId > 0L) null else item.fileId
                }.distinct()
        val discoveredSongIds = discoverSongsByFileIds(missingSongFileIds)

        val resolvedPairs: List<Pair<Int, FavoriteSong>> =
            coroutineScope {
                val semaphore = Semaphore(MAX_CONCURRENT_SONG_LOOKUPS)
                indexed
                    .map { entry ->
                        async {
                            semaphore.withPermit {
                                resolveIndexedItem(
                                    entry.first,
                                    entry.second,
                                    discoveredSongIds,
                                )
                            }
                        }
                    }.awaitAll()
                    .filterNotNull()
                    .sortedBy { it.first }
            }
        return resolvedPairsToQueue(resolvedPairs, currentIndex)
    }

    override suspend fun streamTrackMetadata(
        fileId: Long,
        songId: Long?,
    ): StreamTrackMetadata {
        val fromSong = if (songId != null && songId > 0L) songTrackMetadata(songId) else StreamTrackMetadata(null, 0L)
        return if ((fromSong.title != null && fromSong.durationMs > 0L) || fileId <= 0L) {
            fromSong
        } else {
            val fromFile = fileTrackMetadata(fileId)
            StreamTrackMetadata(
                title = fromSong.title ?: fromFile.title,
                durationMs = fromSong.durationMs.takeIf { it > 0L } ?: fromFile.durationMs,
            )
        }
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun songTrackMetadata(songId: Long): StreamTrackMetadata =
        try {
            val request =
                GetSong.Request
                    .newBuilder()
                    .setId(songId)
                    .build()
            val response =
                unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
                    songStub.getSong(request, headers)
                }
            if (response.hasSong()) response.song.toStreamTrackMetadata() else StreamTrackMetadata(null, 0L)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            StreamTrackMetadata(null, 0L)
        }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun fileTrackMetadata(fileId: Long): StreamTrackMetadata =
        try {
            val request =
                GetFile.Request
                    .newBuilder()
                    .setFileId(fileId)
                    .build()
            val response =
                unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
                    fileStub.getFile(request, headers)
                }
            if (response.hasFile()) response.file.toStreamTrackMetadata() else StreamTrackMetadata(null, 0L)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            StreamTrackMetadata(null, 0L)
        }

    private fun resolvedPairsToQueue(
        resolvedPairs: List<Pair<Int, FavoriteSong>>,
        currentIndex: Int,
    ): ResolvedPlaybackQueue {
        if (resolvedPairs.isEmpty()) return ResolvedPlaybackQueue(emptyList(), 0)
        val tracks = resolvedPairs.map { it.second }
        val exactIndex = resolvedPairs.indexOfFirst { it.first == currentIndex }
        val nextIndex = resolvedPairs.indexOfFirst { it.first > currentIndex }
        val startIndex =
            when {
                exactIndex >= 0 -> exactIndex
                nextIndex >= 0 -> nextIndex
                else -> tracks.lastIndex
            }.coerceIn(0, tracks.lastIndex.coerceAtLeast(0))
        return ResolvedPlaybackQueue(tracks, startIndex)
    }

    private suspend fun discoverSongsByFileIds(fileIds: List<Long>): Map<Long, Long> {
        if (fileIds.isEmpty()) return emptyMap()
        val result = mutableMapOf<Long, Long>()
        for (chunk in fileIds.chunked(CHECK_SONGS_CHUNK)) {
            result.putAll(discoverChunk(chunk))
        }
        return result
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun discoverChunk(chunk: List<Long>): Map<Long, Long> =
        try {
            val request =
                CheckSongsByFileIds.Request
                    .newBuilder()
                    .addAllFileIds(chunk)
                    .build()
            val response =
                unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
                    fileStub.checkSongsByFileIds(request, headers)
                }
            response.foundList.filter { it.fileId > 0L && it.songId > 0L }.associate { it.fileId to it.songId }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyMap()
        }

    private suspend fun resolveIndexedItem(
        originalIndex: Int,
        item: PlaybackQueueItem,
        discoveredSongIds: Map<Long, Long>,
    ): Pair<Int, FavoriteSong>? {
        val knownSongId = (if (item.hasSongId()) item.songId else null)?.takeIf { it > 0L }
        val songId = knownSongId ?: discoveredSongIds[item.fileId]
        val song =
            if (songId != null && songId > 0L) {
                fetchSongFromCatalog(songId, item.fileId) ?: fileOnlySong(item, songId)
            } else {
                fileOnlySong(item, null)
            }
        return song?.let { resolved -> originalIndex to resolved }
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun fetchSongFromCatalog(
        songId: Long,
        fallbackFileId: Long,
    ): FavoriteSong? =
        try {
            val request =
                GetSong.Request
                    .newBuilder()
                    .setId(songId)
                    .build()
            val response =
                unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
                    songStub.getSong(request, headers)
                }
            if (response.hasSong() && response.song.filePath.isNotBlank()) {
                response.song.toResolvedFavoriteSong(fallbackFileId)
            } else {
                null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun fileOnlySong(
        item: PlaybackQueueItem,
        songId: Long?,
    ): FavoriteSong? {
        return try {
            val request =
                GetFile.Request
                    .newBuilder()
                    .setFileId(item.fileId)
                    .build()
            val response =
                unary(CROSS_PLAY_UNARY_TIMEOUT_MS) { headers ->
                    fileStub.getFile(request, headers)
                }
            val file = response.file
            if (!response.hasFile() || file.path.isBlank()) return null
            val basename =
                file.path
                    .substringAfterLast('/')
                    .substringBeforeLast('.')
                    .ifBlank { item.fileId.toString() }
            FavoriteSong(
                id = songId ?: file.id,
                title = basename,
                artists = emptyList<FavoriteArtist>(),
                durationSec = file.durationSec.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                filePath = file.path,
                fileId = if (file.id > 0L) file.id else item.fileId,
                coverPath = null,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun explicitOrSessionToken(token: String?): String = token ?: sessions.accessToken()

    private suspend fun <T> unary(
        timeoutMs: Long,
        explicitToken: String? = null,
        call: suspend (Metadata) -> T,
    ): T =
        withTimeout(timeoutMs) {
            val token = explicitOrSessionToken(explicitToken)
            val headers = Metadata()
            attachAuthorization(headers, token)
            call(headers)
        }
}

fun cleanCrossPlayDeviceName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(MAX_DEVICE_NAME_CHARS)

internal fun ListeningEvent.toProtoPlaybackEvent(
    clientVersion: String,
    timeZone: TimeZone = TimeZone.getDefault(),
): PlaybackEvent {
    val occurred = occurredAtMs.coerceAtLeast(1L)
    val timestamp =
        Timestamp
            .newBuilder()
            .setSeconds(occurred / MILLIS_PER_SECOND)
            .setNanos(((occurred % MILLIS_PER_SECOND) * NANOS_PER_MILLI).toInt())
            .build()
    val offsetMillis = timeZone.getOffset(occurred)
    val timezoneOffsetMinutes =
        (offsetMillis / MILLIS_PER_MINUTE_INT).coerceIn(-MAX_TIMEZONE_OFFSET_MINUTES, MAX_TIMEZONE_OFFSET_MINUTES)
    val builder =
        PlaybackEvent
            .newBuilder()
            .setEventId(eventId.take(MAX_EVENT_ID_CHARS))
            .setReporterId(reporterId)
            .setSessionId(sessionId)
            .setRevision(revision.coerceAtLeast(1))
            .setType(type.toProtoEventType())
            .setSongId(songId)
            .setFileId(fileId)
            .setSongTitle(songTitle.take(MAX_LISTENING_TITLE_CHARS))
            .setArtistNames(artistNames.take(MAX_LISTENING_ARTISTS_CHARS))
            .addAllArtistUuids(sanitizeListeningArtistUuids(artistUuids))
            .setSourceType(sourceType.toProtoSourceType())
            .setSourceId(sourceId.take(MAX_LISTENING_SOURCE_ID_CHARS))
            .setListenedMs(listenedMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS))
            .setPositionMs(positionMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS))
            .setDurationMs(durationMs.coerceIn(0L, MAX_LISTENING_COUNTER_MS))
            .setEndReason(endReason?.toProtoEndReason() ?: ProtoEndReason.PLAYBACK_END_REASON_UNSPECIFIED)
            .setClientType(ProtoClientType.PLAYBACK_CLIENT_TYPE_ANDROID)
            .setClientVersion(clientVersion.take(MAX_CLIENT_VERSION_CHARS))
            .setTimezoneOffsetMinutes(timezoneOffsetMinutes)
            .setOccurredAt(timestamp)
            .setSchemaVersion(1)
    return builder.build()
}

internal fun SongBase.toStreamTrackMetadata(): StreamTrackMetadata =
    StreamTrackMetadata(
        title = title.takeIf { it.isNotBlank() },
        durationMs = durationSec.takeIf { it > 0 }?.toLong()?.times(MILLIS_PER_SECOND) ?: 0L,
    )

internal fun FileInfo.toStreamTrackMetadata(): StreamTrackMetadata {
    val stem = path.substringAfterLast('/').substringBeforeLast('.').takeIf { it.isNotBlank() }
    return StreamTrackMetadata(
        title = stem,
        durationMs = durationSec.takeIf { it > 0L }?.times(MILLIS_PER_SECOND) ?: 0L,
    )
}

private fun SongBase.toResolvedFavoriteSong(fallbackFileId: Long): FavoriteSong {
    val base = toFavoriteSong()
    val resolvedFileId = if (base.fileId > 0L) base.fileId else fallbackFileId
    return base.copy(fileId = resolvedFileId)
}

private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_MINUTE_INT = 60_000
private const val NANOS_PER_MILLI = 1_000_000L
private const val MAX_TIMEZONE_OFFSET_MINUTES = 840
private const val MAX_CLIENT_VERSION_CHARS = 32

private fun ListeningEventType.toProtoEventType(): ProtoEventType =
    when (this) {
        ListeningEventType.STARTED -> ProtoEventType.PLAYBACK_EVENT_TYPE_STARTED
        ListeningEventType.PROGRESS -> ProtoEventType.PLAYBACK_EVENT_TYPE_PROGRESS
        ListeningEventType.FINISHED -> ProtoEventType.PLAYBACK_EVENT_TYPE_FINISHED
    }

private fun ListeningSourceType.toProtoSourceType(): ProtoSourceType =
    when (this) {
        ListeningSourceType.FAVORITES -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_FAVORITES
        ListeningSourceType.PLAYLIST -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST
        ListeningSourceType.ALBUM -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_ALBUM
        ListeningSourceType.ARTIST -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_ARTIST
        ListeningSourceType.SEARCH -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_SEARCH
        ListeningSourceType.FEED -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_FEED
        ListeningSourceType.DOWNLOADS -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_DOWNLOADS
        ListeningSourceType.EXTERNAL -> ProtoSourceType.PLAYBACK_SOURCE_TYPE_EXTERNAL
    }

private fun ListeningEndReason.toProtoEndReason(): ProtoEndReason =
    when (this) {
        ListeningEndReason.COMPLETED -> ProtoEndReason.PLAYBACK_END_REASON_COMPLETED
        ListeningEndReason.TRACK_CHANGED -> ProtoEndReason.PLAYBACK_END_REASON_TRACK_CHANGED
        ListeningEndReason.ERROR -> ProtoEndReason.PLAYBACK_END_REASON_ERROR
        ListeningEndReason.LOGOUT -> ProtoEndReason.PLAYBACK_END_REASON_LOGOUT
        ListeningEndReason.SESSION_EXPIRED -> ProtoEndReason.PLAYBACK_END_REASON_SESSION_EXPIRED
        ListeningEndReason.APP_CLOSED -> ProtoEndReason.PLAYBACK_END_REASON_APP_CLOSED
    }

private fun ProtoResultStatus.toDomainResultStatus(): ListeningResultStatus =
    when (this) {
        ProtoResultStatus.PLAYBACK_RESULT_STATUS_ACCEPTED -> ListeningResultStatus.ACCEPTED
        ProtoResultStatus.PLAYBACK_RESULT_STATUS_REJECTED -> ListeningResultStatus.REJECTED
        else -> ListeningResultStatus.RETRY_LATER
    }
