package ru.zpotify.feature.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.protobuf.Timestamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.zpotify.api.grpc.PlaybackClientType
import ru.zpotify.api.grpc.PlaybackCommand
import ru.zpotify.api.grpc.PlaybackCommandType
import ru.zpotify.api.grpc.PlaybackQueue
import ru.zpotify.api.grpc.PlaybackQueueItem
import ru.zpotify.api.grpc.PlaybackStream
import ru.zpotify.api.grpc.PlaybackWatchSnapshot
import ru.zpotify.api.grpc.WatchPlayback
import ru.zpotify.core.data.CrossPlayCommandKind
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.network.StreamTrackMetadata

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrossPlayCoordinatorTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun resetPrefs() {
        context
            .getSharedPreferences("zpotify_cross_play", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun disabledCapabilitiesKeepDevicesHiddenAndNeverWatch() =
        runBlocking {
            val playback = TestPlaybackController()
            val gateway = FakePlaybackGateway().apply { capabilities = false }
            val sessions = testSessionRepository()
            val coordinator = CrossPlayCoordinator(context, playback, gateway, sessions)

            saveSignedInSession(sessions)
            coordinator.start()
            awaitCondition { gateway.capabilitiesCalls.get() >= 1 }
            delay(200L)

            assertEquals(false, coordinator.state.value.enabled)
            assertEquals(0, gateway.watchCalls.get())
            assertEquals(0, playback.playCalls.get())
            sessions.signOut()
            Unit
        }

    @Test
    fun watchSnapshotNeverAutoPlaysAndCommandsAreFilteredAndDeduplicated() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val gateway = fixture.gateway
            val playback = fixture.playback
            awaitCondition { coordinator.state.value.enabled }

            emitSnapshot(gateway, coordinator)
            assertFalse(playback.playCalls.get() > 0)

            val ownDeviceId = ownDeviceId()
            val playCmd =
                commandResponse("cmd-play", ownDeviceId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY)
            gateway.watchFlow.emit(playCmd)
            gateway.watchFlow.emit(playCmd)
            awaitCondition { playback.playCalls.get() == 1 }
            delay(150L)
            assertEquals(1, playback.playCalls.get())

            gateway.watchFlow.emit(
                commandResponse("cmd-other", "someone-else", PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE),
            )
            gateway.watchFlow.emit(
                commandResponse(
                    "cmd-expired",
                    ownDeviceId,
                    PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT,
                    expired = true,
                ),
            )
            delay(150L)
            assertEquals(0, playback.pauseCalls.get())
            assertEquals(0, playback.nextCalls.get())
            fixture.sessions.signOut()
            Unit
        }

    @Test
    fun uiCommandsAndPlayOnThisDeviceSendExpectedActions() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val playback = fixture.playback
            val gateway = fixture.gateway
            awaitCondition { coordinator.state.value.enabled }
            emitSnapshot(gateway, coordinator)

            val remoteUi =
                coordinator.state.value.streams
                    .first { it.streamId == "stream-remote" }
            coordinator.playPause(remoteUi)
            awaitCondition { gateway.sentCommands.size == 1 && coordinator.state.value.busyStreamId == null }
            assertEquals(PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE, gateway.sentCommands.first().type)
            assertEquals(remoteUi.streamId, gateway.sentCommands.first().targetStreamId)

            coordinator.playOnThisDevice(remoteUi)
            awaitCondition { playback.playQueueCalls.size == 1 }
            assertEquals(0, playback.pauseCalls.get())
            assertEquals(1, gateway.sentCommands.size)
            assertTrue(playback.seekPositions.contains(remoteStreamProto().positionMs))
            fixture.sessions.signOut()
            Unit
        }

    @Test
    fun protoMappingsExposeQueueAndCommandMetadata() {
        val stream =
            remoteStreamProto().toCrossPlayStreamUi(
                ownDeviceId = "own",
                ownStreamId = "own-stream",
                localPlayback = PlaybackUiState(),
            )
        assertEquals(listOf(11L, 12L), stream.queueTracks.map { it.fileId })
        assertEquals(0, stream.queueCurrentIndex)
        assertEquals("ctx-1", stream.queueContextId)
        assertFalse(stream.isThisDevice)

        val cmd =
            PlaybackCommand
                .newBuilder()
                .setCommandId("c9")
                .setTargetDeviceId("dev-2")
                .setTargetStreamId("stream-2")
                .setType(PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK)
                .setPositionMs(45_000L)
                .setExpiresAt(Timestamp.newBuilder().setSeconds(2_000L))
                .build()
                .toCrossPlayIncomingCommand()
        assertEquals(CrossPlayCommandKind.SEEK, cmd.kind)
        assertEquals(45_000L, cmd.positionMs)
        assertEquals(2_000_000L, cmd.expiresAtEpochMs)
    }

    @Test
    fun remoteMetadataEnrichmentCachesResultsAndBoundsFetches() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val gateway = fixture.gateway
            gateway.metadataHandler = { fileId, _ -> StreamTrackMetadata("Remote Song $fileId", 210_000L) }
            awaitCondition { coordinator.state.value.enabled }

            emitRemoteSnapshot(gateway, remoteStreamProto())
            awaitCondition {
                val row =
                    coordinator.state.value.streams
                        .firstOrNull { it.streamId == "stream-remote" }
                row != null && row.trackTitle == "Remote Song 11" && row.durationMs == 210_000L
            }
            val lookupsAfterFirst = gateway.metadataLookups.size

            emitRemoteSnapshot(gateway, remoteStreamProto())
            fixture.playback.emit(PlaybackUiState(isPlaying = true))
            delay(150L)

            assertEquals(lookupsAfterFirst, gateway.metadataLookups.size)
            val row =
                coordinator.state.value.streams
                    .first { it.streamId == "stream-remote" }
            assertEquals("Remote Song 11", row.trackTitle)
            assertEquals(210_000L, row.durationMs ?: 0L)
            fixture.sessions.signOut()
            Unit
        }

    @Test
    fun metadataKeyUsesQueueSongIdAndThenFallsBackToFileId() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val gateway = fixture.gateway
            gateway.metadataHandler = { fileId, songId -> StreamTrackMetadata("Resolved $fileId/$songId", 95_000L) }
            awaitCondition { coordinator.state.value.enabled }

            val queueFallbackStream =
                remoteStreamProto()
                    .toBuilder()
                    .clearSongId()
                    .setFileId(77L)
                    .setStreamId("stream-queue-song")
                    .setQueue(
                        PlaybackQueue
                            .newBuilder()
                            .addTracks(PlaybackQueueItem.newBuilder().setFileId(77L).setSongId(222L))
                            .setCurrentIndex(0)
                            .build(),
                    ).build()
            val fileOnlyStream =
                remoteStreamProto()
                    .toBuilder()
                    .clearSongId()
                    .clearQueue()
                    .setFileId(88L)
                    .setStreamId("stream-file-only")
                    .build()
            emitRemoteSnapshot(gateway, queueFallbackStream, fileOnlyStream)

            awaitCondition(
                diagnostic = {
                    "lookups=${gateway.metadataLookups} watchCalls=${gateway.watchCalls.get()} " +
                        "enabled=${coordinator.state.value.enabled} " +
                        "streams=${coordinator.state.value.streams.map { it.streamId to (it.songId to it.durationMs) }}"
                },
            ) { gateway.metadataLookups.size >= 2 }
            assertTrue(gateway.metadataLookups.contains(77L to 222L))
            assertTrue(gateway.metadataLookups.contains(88L to null))
            awaitCondition {
                coordinator.state.value.streams
                    .firstOrNull { it.streamId == "stream-file-only" }
                    ?.trackTitle ==
                    "Resolved 88/null"
            }
            fixture.sessions.signOut()
            Unit
        }

    @Test
    fun metadataLookupFailureLeavesRemoteRowWithoutTitleOrDurationAndDoesNotLoop() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val gateway = fixture.gateway
            gateway.metadataHandler = { _, _ -> throw java.io.IOException("lookup down") }
            awaitCondition { coordinator.state.value.enabled }

            emitRemoteSnapshot(gateway, remoteStreamProto())
            awaitCondition { gateway.metadataLookups.size == 1 }
            delay(100L)
            emitRemoteSnapshot(gateway, remoteStreamProto())
            delay(150L)

            assertEquals(1, gateway.metadataLookups.size)
            val row =
                coordinator.state.value.streams
                    .first { it.streamId == "stream-remote" }
            assertEquals(null, row.trackTitle)
            assertEquals(null, row.durationMs)
            assertTrue(row.fileId > 0L)
            fixture.sessions.signOut()
            Unit
        }

    @Test
    fun seekCommandForRemoteRowTargetsRemoteStreamId() =
        runBlocking {
            val fixture = enabledFixture()
            val coordinator = fixture.coordinator
            val gateway = fixture.gateway
            awaitCondition { coordinator.state.value.enabled }
            emitRemoteSnapshot(gateway, remoteStreamProto())

            awaitCondition {
                coordinator.state.value.streams
                    .any { it.streamId == "stream-remote" }
            }
            val remoteRow =
                coordinator.state.value.streams
                    .first { it.streamId == "stream-remote" }
            coordinator.seek(remoteRow, 77_000L)
            awaitCondition { gateway.sentCommands.size == 1 && coordinator.state.value.busyStreamId == null }

            val sent = gateway.sentCommands.first()
            assertEquals("stream-remote", sent.targetStreamId)
            assertEquals(PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK, sent.type)
            assertTrue(sent.hasPositionMs())
            assertEquals(77_000L, sent.positionMs)
            fixture.sessions.signOut()
            Unit
        }

    private suspend fun emitRemoteSnapshot(
        gateway: FakePlaybackGateway,
        vararg streams: PlaybackStream,
    ) {
        awaitCondition { gateway.watchFlow.subscriptionCount.value > 0 }
        val snapshot = PlaybackWatchSnapshot.newBuilder().addAllStreams(streams.toList()).build()
        gateway.watchFlow.emit(
            WatchPlayback.Response
                .newBuilder()
                .setSnapshot(snapshot)
                .build(),
        )
    }

    private class Fixture(
        val coordinator: CrossPlayCoordinator,
        val gateway: FakePlaybackGateway,
        val playback: TestPlaybackController,
        val sessions: ru.zpotify.core.data.SessionRepository,
    )

    private suspend fun enabledFixture(): Fixture {
        val playback = TestPlaybackController()
        val gateway = FakePlaybackGateway().apply { capabilities = true }
        val sessions = testSessionRepository()
        val coordinator = CrossPlayCoordinator(context, playback, gateway, sessions)
        saveSignedInSession(sessions)
        coordinator.start()
        return Fixture(coordinator, gateway, playback, sessions)
    }

    private suspend fun emitSnapshot(
        gateway: FakePlaybackGateway,
        coordinator: CrossPlayCoordinator,
    ) {
        val snapshot =
            PlaybackWatchSnapshot
                .newBuilder()
                .addStreams(remoteStreamProto())
                .addStreams(
                    PlaybackStream
                        .newBuilder()
                        .setStreamId(ownStreamId())
                        .setDeviceId(ownDeviceId())
                        .setDeviceName("This Pixel")
                        .setClientType(PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID)
                        .setFileId(5L)
                        .setIsOnline(true)
                        .build(),
                ).build()
        gateway.watchFlow.emit(
            WatchPlayback.Response
                .newBuilder()
                .setSnapshot(snapshot)
                .build(),
        )
        awaitCondition { coordinator.state.value.streams.size == 2 }
    }

    private fun ownDeviceId(): String =
        context.getSharedPreferences("zpotify_cross_play", Context.MODE_PRIVATE).getString("device_id", "").orEmpty()

    private fun ownStreamId(): String =
        context.getSharedPreferences("zpotify_cross_play", Context.MODE_PRIVATE).getString("stream_id", "").orEmpty()

    private fun remoteStreamProto(): PlaybackStream =
        PlaybackStream
            .newBuilder()
            .setStreamId("stream-remote")
            .setDeviceId("device-remote")
            .setDeviceName("Web Chrome")
            .setClientType(PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB)
            .setFileId(11L)
            .setSongId(111L)
            .setPositionMs(42_000L)
            .setIsPlaying(true)
            .setIsOnline(true)
            .setQueue(
                PlaybackQueue
                    .newBuilder()
                    .addTracks(PlaybackQueueItem.newBuilder().setFileId(11L).setSongId(111L))
                    .addTracks(PlaybackQueueItem.newBuilder().setFileId(12L))
                    .setCurrentIndex(0)
                    .setContextType("playlist")
                    .setContextId("ctx-1")
                    .build(),
            ).build()

    private fun commandResponse(
        commandId: String,
        targetDeviceId: String,
        type: PlaybackCommandType,
        expired: Boolean = false,
    ): WatchPlayback.Response {
        val nowSeconds = System.currentTimeMillis() / 1_000L
        val expiresSeconds = if (expired) nowSeconds - 60L else nowSeconds + 60L
        val command =
            PlaybackCommand
                .newBuilder()
                .setCommandId(commandId)
                .setTargetDeviceId(targetDeviceId)
                .setTargetStreamId("any-stream")
                .setType(type)
                .setExpiresAt(Timestamp.newBuilder().setSeconds(expiresSeconds))
                .build()
        return WatchPlayback.Response
            .newBuilder()
            .setCommand(command)
            .build()
    }
}
