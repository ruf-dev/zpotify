package ru.zpotify.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.FileInfo
import ru.zpotify.api.grpc.PlaybackClientType
import ru.zpotify.api.grpc.PlaybackEndReason
import ru.zpotify.api.grpc.PlaybackEventType
import ru.zpotify.api.grpc.PlaybackSourceType
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.core.data.ListeningEndReason
import ru.zpotify.core.data.ListeningEvent
import ru.zpotify.core.data.ListeningEventType
import ru.zpotify.core.data.ListeningSourceType
import ru.zpotify.core.data.MAX_LISTENING_COUNTER_MS
import java.util.SimpleTimeZone
import java.util.TimeZone

class PlaybackEventMapperTest {
    private val baseEvent =
        ListeningEvent(
            eventId = "11111111-1111-4111-8111-111111111111:22222222-2222-4222-8222-222222222222:3",
            reporterId = "11111111-1111-4111-8111-111111111111",
            sessionId = "22222222-2222-4222-8222-222222222222",
            revision = 3,
            type = ListeningEventType.PROGRESS,
            songId = 42L,
            fileId = 99L,
            songTitle = "Song title",
            artistNames = "Artist One, Artist Two",
            artistUuids =
                listOf(
                    "33333333-3333-4333-8333-333333333333",
                    "bad-uuid",
                    "00000000-0000-0000-0000-000000000000",
                ),
            sourceType = ListeningSourceType.ALBUM,
            sourceId = "album-uuid",
            listenedMs = 30_000L,
            positionMs = 45_000L,
            durationMs = 200_000L,
            endReason = null,
            occurredAtMs = 1_700_000_000_123L,
        )

    @Test
    fun mapsAllProtoFieldsAndAndroidClientMetadata() {
        val proto = baseEvent.toProtoPlaybackEvent("1.2.3", TimeZone.getTimeZone("GMT+05:30"))
        assertEquals(baseEvent.eventId, proto.eventId)
        assertEquals(baseEvent.reporterId, proto.reporterId)
        assertEquals(baseEvent.sessionId, proto.sessionId)
        assertEquals(3, proto.revision)
        assertEquals(PlaybackEventType.PLAYBACK_EVENT_TYPE_PROGRESS, proto.type)
        assertEquals(42L, proto.songId)
        assertEquals(99L, proto.fileId)
        assertEquals("Song title", proto.songTitle)
        assertEquals("Artist One, Artist Two", proto.artistNames)
        assertEquals(listOf("33333333-3333-4333-8333-333333333333"), proto.artistUuidsList)
        assertEquals(PlaybackSourceType.PLAYBACK_SOURCE_TYPE_ALBUM, proto.sourceType)
        assertEquals("album-uuid", proto.sourceId)
        assertEquals(30_000L, proto.listenedMs)
        assertEquals(45_000L, proto.positionMs)
        assertEquals(200_000L, proto.durationMs)
        assertEquals(PlaybackEndReason.PLAYBACK_END_REASON_UNSPECIFIED, proto.endReason)
        assertEquals(PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID, proto.clientType)
        assertEquals("1.2.3", proto.clientVersion)
        assertEquals(330, proto.timezoneOffsetMinutes)
        assertEquals(1_700_000_000L, proto.occurredAt.seconds)
        assertEquals(123_000_000, proto.occurredAt.nanos)
        assertEquals(1, proto.schemaVersion)
    }

    @Test
    fun boundsLengthsCountersTimezoneAndClientVersion() {
        val huge =
            baseEvent.copy(
                type = ListeningEventType.FINISHED,
                endReason = ListeningEndReason.SESSION_EXPIRED,
                songTitle = "t".repeat(300),
                artistNames = "a".repeat(2_100),
                sourceId = "s".repeat(200),
                listenedMs = MAX_LISTENING_COUNTER_MS + 5_000L,
                positionMs = -5L,
                durationMs = MAX_LISTENING_COUNTER_MS * 2L,
            )
        val proto = huge.toProtoPlaybackEvent("v".repeat(40), SimpleTimeZone(18 * 60 * 60 * 1000, "test"))
        assertEquals(256, proto.songTitle.length)
        assertEquals(2_048, proto.artistNames.length)
        assertEquals(128, proto.sourceId.length)
        assertEquals(32, proto.clientVersion.length)
        assertEquals(MAX_LISTENING_COUNTER_MS, proto.listenedMs)
        assertEquals(0L, proto.positionMs)
        assertEquals(MAX_LISTENING_COUNTER_MS, proto.durationMs)
        assertEquals(840, proto.timezoneOffsetMinutes)
        assertEquals(PlaybackEndReason.PLAYBACK_END_REASON_SESSION_EXPIRED, proto.endReason)
        assertEquals(PlaybackEventType.PLAYBACK_EVENT_TYPE_FINISHED, proto.type)
        assertTrue(proto.occurredAt.nanos in 0..999_999_999)
    }

    @Test
    fun streamMetadataMappersExtractSongAndFileTitlesAndDurations() {
        val songMeta =
            SongBase
                .newBuilder()
                .setId(7L)
                .setTitle("Resolved Song Title")
                .setDurationSec(184)
                .build()
                .toStreamTrackMetadata()
        assertEquals("Resolved Song Title", songMeta.title)
        assertEquals(184_000L, songMeta.durationMs)

        val fileMeta =
            FileInfo
                .newBuilder()
                .setId(55L)
                .setPath("uploads/2027/My Remote Track.flac")
                .setDurationSec(97L)
                .build()
                .toStreamTrackMetadata()
        assertEquals("My Remote Track", fileMeta.title)
        assertEquals(97_000L, fileMeta.durationMs)

        val blankTitleSong =
            SongBase
                .newBuilder()
                .setDurationSec(0)
                .build()
                .toStreamTrackMetadata()
        assertEquals(null, blankTitleSong.title)
        assertEquals(0L, blankTitleSong.durationMs)
    }

    @Test
    fun negativeTimezoneOffsetUsesLocalMinusUtcSign() {
        val proto = baseEvent.toProtoPlaybackEvent("dev", TimeZone.getTimeZone("GMT-07:00"))
        assertEquals(-420, proto.timezoneOffsetMinutes)
    }
}
