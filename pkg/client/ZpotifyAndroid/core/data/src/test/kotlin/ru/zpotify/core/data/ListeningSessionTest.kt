package ru.zpotify.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningSessionTest {
    private val validUuidA = "11111111-1111-4111-8111-111111111111"
    private val validUuidB = "22222222-2222-4222-8222-222222222222"
    private val song =
        FavoriteSong(
            id = 11L,
            title = "Neon Harbor",
            artists = listOf(FavoriteArtist(validUuidA, "Aurora"), FavoriteArtist(validUuidB, "Signal")),
            durationSec = 120,
            filePath = "tracks/11.mp3",
            fileId = 101L,
            coverPath = null,
        )

    @Test
    fun startedHasUuidSessionAndDeterministicRevisionIds() {
        var elapsed = 0L
        var sessionCounter = 0
        val machine =
            ListeningSession(
                reporterId = "reporter",
                elapsedClock = { elapsed },
                wallClockMs = { 1_700_000_000_000L + elapsed },
                newId = { "session-${++sessionCounter}" },
            )
        val started = machine.update(PlaybackUiState(currentSong = song, isPlaying = true)).single()
        assertEquals(ListeningEventType.STARTED, started.type)
        assertEquals("reporter:session-1:1", started.eventId)
        assertEquals(1, started.revision)
        assertEquals(101L, started.fileId)
        assertEquals(11L, started.songId)
        assertEquals("Neon Harbor", started.songTitle)
        assertEquals("Aurora, Signal", started.artistNames)
        assertEquals(listOf(validUuidA, validUuidB), started.artistUuids)
        assertNull(started.endReason)
    }

    @Test
    fun progressCountsOnlyActualPlayingAndExcludesPauseAndBuffering() {
        var elapsed = 0L
        val machine = ListeningSession("r", { elapsed }, { 1_000L + elapsed }, { "s" })
        val base = PlaybackUiState(currentSong = song, isPlaying = true, durationMs = 120_000L)
        machine.update(base)

        elapsed = 20_000L
        assertTrue(machine.update(base.copy(positionMs = 20_000L)).isEmpty())

        elapsed = 25_000L
        assertTrue(machine.update(base.copy(isPlaying = false, positionMs = 25_000L)).isEmpty())

        elapsed = 100_000L
        assertTrue(machine.update(base.copy(isPlaying = false, positionMs = 25_000L)).isEmpty())

        elapsed = 105_000L
        assertTrue(machine.update(base.copy(isBuffering = true, positionMs = 25_000L)).isEmpty())

        elapsed = 110_000L
        assertTrue(machine.update(base.copy(isPlaying = true, isBuffering = false, positionMs = 25_000L)).isEmpty())

        elapsed = 115_000L
        val progress = machine.update(base.copy(positionMs = 30_000L)).single()
        assertEquals(ListeningEventType.PROGRESS, progress.type)
        assertEquals(30_000L, progress.listenedMs)
        assertEquals(30_000L, progress.positionMs)
        assertEquals("r:s:2", progress.eventId)
    }

    @Test
    fun pauseAloneDoesNotEmitFinishedAndSeekKeepsSession() {
        var elapsed = 0L
        val machine = ListeningSession("r", { elapsed }, { 0L }, { "session-fixed" })
        machine.update(PlaybackUiState(currentSong = song, isPlaying = true))
        elapsed = 5_000L
        assertTrue(
            machine.update(PlaybackUiState(currentSong = song, isPlaying = false, positionMs = 90_000L)).isEmpty(),
        )
        elapsed = 15_000L
        assertTrue(
            machine.update(PlaybackUiState(currentSong = song, isPlaying = true, positionMs = 95_000L)).isEmpty(),
        )
        elapsed = 45_000L
        val progress =
            machine
                .update(PlaybackUiState(currentSong = song, isPlaying = true, positionMs = 125_000L))
                .filter { it.type == ListeningEventType.PROGRESS }
        assertEquals(1, progress.size)
        assertEquals("session-fixed", progress.first().sessionId)
        assertEquals(125_000L, progress.first().positionMs)
        assertEquals(35_000L, progress.first().listenedMs)
    }

    @Test
    fun trackChangeEmitsFinishedOldThenStartedNew() {
        var sessionCounter = 0
        val machine = ListeningSession("r", { 0L }, { 500L }, { "session-${++sessionCounter}" })
        val first = machine.update(PlaybackUiState(currentSong = song, isPlaying = true, sourceId = "home-liked"))
        assertEquals(1, first.size)
        val nextSong = song.copy(id = 12L, fileId = 102L)
        val events =
            machine.update(
                PlaybackUiState(currentSong = nextSong, isPlaying = true, sourceId = "playlist:abc"),
            )
        assertEquals(2, events.size)
        assertEquals(ListeningEventType.FINISHED, events[0].type)
        assertEquals(ListeningEndReason.TRACK_CHANGED, events[0].endReason)
        assertEquals("r:session-1:2", events[0].eventId)
        assertEquals(ListeningEventType.STARTED, events[1].type)
        assertEquals("r:session-2:1", events[1].eventId)
        assertEquals(102L, events[1].fileId)
        assertEquals(ListeningSourceType.PLAYLIST, events[1].sourceType)
        assertEquals("playlist:abc", events[1].sourceId)
        assertNotEquals(events[0].sessionId, events[1].sessionId)
    }

    @Test
    fun clearingCurrentSongEmitsTrackChangedFinished() {
        val machine = ListeningSession("r", { 0L }, { 0L }, { "s" })
        machine.update(PlaybackUiState(currentSong = song, isPlaying = true))
        val events = machine.update(PlaybackUiState(currentSong = null, isPlaying = false))
        assertEquals(1, events.size)
        assertEquals(ListeningEndReason.TRACK_CHANGED, events.single().endReason)
        assertFalse(machine.isActive)
    }

    @Test
    fun completionEmitsFinishedOnceAndReplayStartsNewSession() {
        var sessionCounter = 0
        var elapsed = 0L
        val machine =
            ListeningSession("r", { elapsed }, { 10_000L }, { "session-${++sessionCounter}" })
        machine.update(PlaybackUiState(currentSong = song, isPlaying = true, durationMs = 120_000L))
        elapsed = 120_000L
        val completed =
            machine.update(
                PlaybackUiState(currentSong = song, isPlaying = false, positionMs = 120_000L, playbackEnded = true),
            )
        assertEquals(1, completed.size)
        assertEquals(ListeningEndReason.COMPLETED, completed.single().endReason)
        assertEquals(120_000L, completed.single().listenedMs)
        assertTrue(
            machine
                .update(
                    PlaybackUiState(currentSong = song, isPlaying = false, positionMs = 120_000L, playbackEnded = true),
                ).isEmpty(),
        )
        elapsed = 121_000L
        val replay = machine.update(PlaybackUiState(currentSong = song, isPlaying = true, positionMs = 0L))
        assertEquals(1, replay.size)
        assertEquals(ListeningEventType.STARTED, replay.single().type)
        assertEquals("r:session-2:1", replay.single().eventId)
        assertEquals("session-2", replay.single().sessionId)
    }

    @Test
    fun playerErrorEmitsFinishedErrorAndRecoveryStartsNewSession() {
        var id = 0
        val machine = ListeningSession("r", { 0L }, { 0L }, { "s${++id}" })
        machine.update(PlaybackUiState(currentSong = song, isPlaying = true))
        val errored = machine.update(PlaybackUiState(currentSong = song, isPlaying = false, error = true))
        assertEquals(ListeningEndReason.ERROR, errored.single().endReason)
        assertTrue(machine.update(PlaybackUiState(currentSong = song, isPlaying = false, error = true)).isEmpty())
        val recovered = machine.update(PlaybackUiState(currentSong = song, isPlaying = true, error = false))
        assertEquals(ListeningEventType.STARTED, recovered.single().type)
        assertEquals("r:s2:1", recovered.single().eventId)
    }

    @Test
    fun explicitFinishReasonsEmitOnceAndBlockPassiveTicks() {
        for (reason in listOf(
            ListeningEndReason.LOGOUT,
            ListeningEndReason.SESSION_EXPIRED,
            ListeningEndReason.APP_CLOSED,
        )) {
            val machine = ListeningSession("r", { 0L }, { 42L }, { "sess" })
            machine.update(PlaybackUiState(currentSong = song, isPlaying = true))
            val finished = machine.finish(reason)!!
            assertEquals(reason, finished.endReason)
            assertEquals("r:sess:2", finished.eventId)
            assertNull(machine.finish(reason))
            assertTrue(machine.update(PlaybackUiState(currentSong = song, isPlaying = true)).isEmpty())
        }
    }

    @Test
    fun countersAndMetadataAreClampedToBackendLimits() {
        var elapsed = 0L
        val longTitle = "x".repeat(400)
        val longArtist = "a".repeat(2500)
        val nonNilUuids = (1..30).map { "00000000-0000-4000-8000-%012d".format(it) }
        val messyArtists =
            nonNilUuids.map { FavoriteArtist(it, longArtist) } +
                listOf(
                    FavoriteArtist("not-a-uuid", "X"),
                    FavoriteArtist("00000000-0000-0000-0000-000000000000", "Nil"),
                )
        val bigSong = song.copy(title = longTitle, artists = messyArtists)
        val machine = ListeningSession("r", { elapsed }, { 0L }, { "s" })
        machine.update(
            PlaybackUiState(
                currentSong = bigSong,
                isPlaying = true,
                positionMs = Long.MAX_VALUE,
                durationMs = Long.MAX_VALUE,
                sourceId = "playlist:" + "p".repeat(200),
            ),
        )
        elapsed = 40L * 24L * 60L * 60L * 1000L
        val event = machine.update(PlaybackUiState(currentSong = bigSong, isPlaying = true)).single()
        assertTrue(event.songTitle.length <= 256)
        assertTrue(event.artistNames.length <= 2048)
        assertTrue(event.sourceId.length <= 128)
        assertTrue(event.artistUuids.size <= 20)
        assertFalse("not-a-uuid" in event.artistUuids)
        assertTrue(event.listenedMs <= MAX_LISTENING_COUNTER_MS)
        assertTrue(event.positionMs <= MAX_LISTENING_COUNTER_MS)
        assertTrue(event.durationMs <= MAX_LISTENING_COUNTER_MS)
    }

    @Test
    fun invalidTrackIdsDoNotStartSessions() {
        val machine = ListeningSession("r", { 0L }, { 0L }, { "s" })
        assertTrue(machine.update(PlaybackUiState(currentSong = song.copy(fileId = 0L), isPlaying = true)).isEmpty())
        assertTrue(machine.update(PlaybackUiState(currentSong = song.copy(id = -1L), isPlaying = true)).isEmpty())
    }

    @Test
    fun sourceTypeMappingCoversKnownAndExternalSources() {
        assertEquals(ListeningSourceType.FAVORITES, mapListeningSourceType("home-liked"))
        assertEquals(ListeningSourceType.FAVORITES, mapListeningSourceType("favorites"))
        assertEquals(ListeningSourceType.DOWNLOADS, mapListeningSourceType("downloads"))
        assertEquals(ListeningSourceType.SEARCH, mapListeningSourceType("search"))
        assertEquals(ListeningSourceType.ALBUM, mapListeningSourceType("album:123"))
        assertEquals(ListeningSourceType.ARTIST, mapListeningSourceType("artist:uuid"))
        assertEquals(ListeningSourceType.PLAYLIST, mapListeningSourceType("playlist:uuid"))
        assertEquals(ListeningSourceType.FEED, mapListeningSourceType("feed:trending"))
        assertEquals(ListeningSourceType.EXTERNAL, mapListeningSourceType("6b6d8e4c-1111-2222-3333-444444444444"))
        assertEquals(ListeningSourceType.EXTERNAL, mapListeningSourceType(null))
    }
}
