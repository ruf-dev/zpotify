package ru.zpotify.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossPlayDomainTest {
    private fun stream(
        id: String,
        online: Boolean = true,
        updatedAt: Long = 100L,
    ) = CrossPlayStreamUi(
        streamId = id,
        deviceId = "device-$id",
        deviceName = "Device $id",
        clientType = CrossPlayClientType.WEB,
        isOnline = online,
        updatedAtEpochMs = updatedAt,
    )

    @Test
    fun streamReducerSnapshotUpsertRemoveAndOnlineFirstOrdering() {
        val snapshot =
            CrossPlayStreamList.snapshot(
                listOf(
                    stream("offline-new", online = false, updatedAt = 500L),
                    stream("online-old", online = true, updatedAt = 100L),
                    stream("online-new", online = true, updatedAt = 300L),
                    stream("online-new", online = true, updatedAt = 300L),
                ),
            )
        assertEquals(listOf("online-new", "online-old", "offline-new"), snapshot.map { it.streamId })

        val upserted =
            CrossPlayStreamList.upsert(snapshot, stream("offline-new", online = true, updatedAt = 999L))
        assertEquals(3, upserted.size)
        assertEquals("offline-new", upserted.first().streamId)

        val removed = CrossPlayStreamList.remove(upserted, "online-old")
        assertEquals(listOf("offline-new", "online-new"), removed.map { it.streamId })
    }

    @Test
    fun commandFilterChecksTargetExpiryAndBlankIds() {
        val base =
            CrossPlayIncomingCommand(
                commandId = "cmd-1",
                targetDeviceId = "my-device",
                targetStreamId = "other-stream",
                kind = CrossPlayCommandKind.PLAY,
                expiresAtEpochMs = 2_000L,
            )
        assertTrue(shouldExecuteCrossPlayCommand(base, "my-device", "my-stream", 1_000L, emptySet()))

        val byStream = base.copy(targetDeviceId = "other-device", targetStreamId = "my-stream")
        assertTrue(shouldExecuteCrossPlayCommand(byStream, "my-device", "my-stream", 1_000L, emptySet()))

        val wrongTarget = base.copy(targetDeviceId = "other-device", targetStreamId = "other-stream")
        assertFalse(shouldExecuteCrossPlayCommand(wrongTarget, "my-device", "my-stream", 1_000L, emptySet()))

        assertFalse(shouldExecuteCrossPlayCommand(base, "my-device", "my-stream", 2_000L, emptySet()))
        assertFalse(
            shouldExecuteCrossPlayCommand(base.copy(commandId = " "), "my-device", "my-stream", 1_000L, emptySet()),
        )
        assertFalse(shouldExecuteCrossPlayCommand(base, "my-device", "my-stream", 1_000L, setOf("cmd-1")))

        val unknown = base.copy(kind = CrossPlayCommandKind.UNKNOWN)
        assertFalse(shouldExecuteCrossPlayCommand(unknown, "my-device", "my-stream", 1_000L, emptySet()))
        val missingQueue = base.copy(kind = CrossPlayCommandKind.PLAY_QUEUE, hasQueue = false)
        assertFalse(shouldExecuteCrossPlayCommand(missingQueue, "my-device", "my-stream", 1_000L, emptySet()))
    }

    @Test
    fun deduplicatorMarksSeenAndBoundsMemoryTo256() {
        val dedup = CrossPlayCommandDeduplicator("device", "stream")
        val first =
            CrossPlayIncomingCommand(
                commandId = "cmd-0",
                targetDeviceId = "device",
                targetStreamId = "stream",
                kind = CrossPlayCommandKind.NEXT,
                expiresAtEpochMs = 10_000L,
            )
        assertTrue(dedup.shouldExecuteAndMark(first, 1_000L))
        assertFalse(dedup.shouldExecuteAndMark(first, 1_000L))

        (1..300).forEach { index ->
            val cmd = first.copy(commandId = "cmd-$index")
            assertTrue(dedup.shouldExecuteAndMark(cmd, 1_000L))
        }
        assertEquals(256, dedup.seenSnapshot().size)
        assertFalse("cmd-0" in dedup.seenSnapshot())
        assertFalse("cmd-44" in dedup.seenSnapshot())
        assertTrue("cmd-300" in dedup.seenSnapshot())
    }

    @Test
    fun reportPredicateFiresOnTrackPlayPauseSeekButSkipsMissingFileId() {
        val song = FavoriteSong(1L, "T", emptyList(), 100, "p", 5L, null)
        val playing = PlaybackUiState(currentSong = song, isPlaying = true, positionMs = 1_000L, queueSize = 1)
        assertFalse(shouldReportCrossPlayNow(playing, playing, 1_000L, 500L))
        assertTrue(shouldReportCrossPlayNow(null, playing, 0L, 0L))
        assertTrue(shouldReportCrossPlayNow(playing, playing.copy(isPlaying = false), 1_000L, 500L))
        assertTrue(shouldReportCrossPlayNow(playing, playing.copy(positionMs = 30_000L), 1_000L, 500L))
        assertTrue(shouldReportCrossPlayNow(playing, playing.copy(positionMs = 1_500L), 1_000L, 100L) == false)
        assertFalse(
            shouldReportCrossPlayNow(
                playing,
                playing.copy(currentSong = song.copy(fileId = 0L)),
                1_000L,
                500L,
            ),
        )
    }
}
