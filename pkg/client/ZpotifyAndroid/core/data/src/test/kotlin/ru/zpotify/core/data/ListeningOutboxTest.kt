package ru.zpotify.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ListeningOutboxTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun event(
        id: String,
        sessionId: String = "s1",
        title: String = "Track $id",
    ) = ListeningEvent(
        eventId = id,
        reporterId = "r1",
        sessionId = sessionId,
        revision = id.substringAfterLast(':').toIntOrNull() ?: 1,
        type = ListeningEventType.STARTED,
        songId = 1L,
        fileId = 2L,
        songTitle = title,
        artistNames = "Artist, Другой артист",
        artistUuids = listOf("11111111-1111-4111-8111-111111111111"),
        sourceType = ListeningSourceType.PLAYLIST,
        sourceId = "playlist-uuid",
        listenedMs = 1_000L,
        positionMs = 2_000L,
        durationMs = 180_000L,
        occurredAtMs = 1_700_000_000_000L,
    )

    @Test
    fun acceptedAndRejectedAreRemovedWhileRetryLaterAndMissingAreKept() {
        val batch = listOf(event("e1"), event("e2"), event("e3"), event("e4"))
        val results =
            mapOf(
                "e1" to ListeningResultStatus.ACCEPTED,
                "e2" to ListeningResultStatus.REJECTED,
                "e3" to ListeningResultStatus.RETRY_LATER,
            )
        val remaining = reduceListeningOutbox(current = batch, batchResults = results)
        assertEquals(listOf("e3", "e4"), remaining.map { it.eventId })
        assertTrue(outboxBatchHasRemaining(batch, remaining))

        val transportFailure = reduceListeningOutbox(current = batch, batchResults = null)
        assertEquals(batch, transportFailure)
        assertTrue(outboxBatchHasRemaining(batch, transportFailure))
    }

    @Test
    fun capDropsOldestBeyond1000Events() {
        val initial = (1..990).map { event("e:$it") }
        val incoming = (991..1050).map { event("e:$it") }
        val result = reduceListeningOutbox(current = initial, incoming = incoming)
        assertEquals(1000, result.size)
        assertEquals("e:51", result.first().eventId)
        assertEquals("e:1050", result.last().eventId)
    }

    @Test
    fun persistsAcrossReactivationWithUnicodeAndEscapesRoundTrip() =
        runTest {
            val store = ListeningOutboxStore(tempFolder.root)
            store.activate("alice")
            val special =
                event(
                    "r:s:1",
                    title = "Quote \" and newline\n and tab\t and emoji 🎵 and backslash \\",
                ).copy(endReason = ListeningEndReason.LOGOUT)
            store.enqueue(listOf(special, event("r:s:2")))

            assertTrue(store.accountFile("alice").isFile)
            assertFalse(File(tempFolder.root, outboxFileName("alice") + ".tmp").exists())

            store.activate("alice")
            val reloaded = store.snapshot()
            assertEquals(2, reloaded.size)
            assertEquals(special.songTitle, reloaded[0].songTitle)
            assertEquals(special.artistNames, reloaded[0].artistNames)
            assertEquals(ListeningEndReason.LOGOUT, reloaded[0].endReason)
        }

    @Test
    fun accountsAreIsolatedOnDiskAndInMemoryAndStaleResultsIgnored() =
        runTest {
            val store = ListeningOutboxStore(tempFolder.root)
            store.activate("alice")
            store.enqueue(listOf(event("a:1")))
            store.activate("bob")
            assertTrue(store.snapshot().isEmpty())
            assertNotEquals(store.accountFile("alice").name, store.accountFile("bob").name)

            val staleHadRemaining =
                store.applyBatchResult(
                    accountKey = "alice",
                    batch = listOf(event("a:1")),
                    batchResults = mapOf("a:1" to ListeningResultStatus.ACCEPTED),
                )
            assertFalse(staleHadRemaining)
            assertTrue(store.snapshot().isEmpty())

            store.enqueue(listOf(event("b:1")))
            store.activate("alice")
            assertEquals(listOf("a:1"), store.snapshot().map { it.eventId })
            store.activate("bob")
            assertEquals(listOf("b:1"), store.snapshot().map { it.eventId })

            store.clearAccount("bob")
            assertFalse(store.accountFile("bob").exists())
            assertTrue(store.accountFile("alice").exists())
            assertEquals(null, store.currentAccount())

            store.activate("alice")
            assertEquals(listOf("a:1"), store.snapshot().map { it.eventId })
        }

    @Test
    fun accountFilenamesCannotEscapeRootDirectory() {
        val store = ListeningOutboxStore(tempFolder.root)
        val malicious = store.accountFile("../../outside-account")
        assertEquals(tempFolder.root.canonicalPath, malicious.parentFile?.canonicalPath)
        assertTrue(malicious.name.startsWith("playback-outbox-"))
    }

    @Test
    fun persistedCapKeepsNewestEventsOnReload() =
        runTest {
            val store = ListeningOutboxStore(tempFolder.root)
            store.activate("cap-user")
            store.enqueue((1..1100).map { event("e:$it") })
            store.activate("cap-user")
            val reloaded = store.snapshot()
            assertEquals(1000, reloaded.size)
            assertEquals("e:101", reloaded.first().eventId)
        }
}
