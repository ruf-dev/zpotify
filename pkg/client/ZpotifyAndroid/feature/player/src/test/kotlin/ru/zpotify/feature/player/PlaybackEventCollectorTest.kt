package ru.zpotify.feature.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.ListeningEndReason
import ru.zpotify.core.data.ListeningEventType
import ru.zpotify.core.data.PlaybackUiState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackEventCollectorTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val song =
        FavoriteSong(
            id = 5L,
            title = "Collector Track",
            artists = listOf(FavoriteArtist("artist-uuid", "Collector Artist")),
            durationSec = 100,
            filePath = "tracks/5.mp3",
            fileId = 55L,
            coverPath = null,
        )

    @Before
    fun resetPrefs() {
        context
            .getSharedPreferences("zpotify_listening_stats", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        java.io
            .File(context.filesDir, "playback_outbox")
            .listFiles()
            ?.forEach { it.delete() }
    }

    @Test
    fun uploadsStartedAndEmitsSingleLogoutFinishedThenClearsOutbox() =
        runBlocking {
            val playback = TestPlaybackController()
            val gateway = FakePlaybackGateway()
            val sessions = testSessionRepository()
            val collector =
                PlaybackEventCollector(
                    context = context,
                    playback = playback,
                    gateway = gateway,
                    sessions = sessions,
                    serverConfigStore = testServerConfigStore(),
                )
            saveSignedInSession(sessions)
            collector.start()

            playback.emit(PlaybackUiState(currentSong = song, isPlaying = true, sourceId = "home-liked"))
            awaitCondition { gateway.reportedEvents.any { it.type == ListeningEventType.STARTED } }

            sessions.signOut()
            awaitCondition {
                gateway.reportedEvents.any {
                    it.type == ListeningEventType.FINISHED && it.endReason == ListeningEndReason.LOGOUT
                }
            }

            val sessionId = gateway.reportedEvents.first().sessionId
            val finishedForSession =
                gateway.reportedEvents.filter { it.sessionId == sessionId && it.type == ListeningEventType.FINISHED }
            assertEquals(1, finishedForSession.size)
            assertEquals(ListeningEndReason.LOGOUT, finishedForSession.single().endReason)
            assertTrue(outboxJsonFiles().isEmpty())
            Unit
        }

    @Test
    fun reporterIdPersistsForAccountAndDiffersAcrossAccounts() =
        runBlocking {
            val playback = TestPlaybackController()
            val gateway = FakePlaybackGateway().apply { username = "alice" }
            val sessions = testSessionRepository()
            val first =
                PlaybackEventCollector(context, playback, gateway, sessions, testServerConfigStore())
            saveSignedInSession(sessions)
            first.start()
            playback.emit(PlaybackUiState(currentSong = song, isPlaying = true))
            awaitCondition { gateway.reportedEvents.any { it.type == ListeningEventType.STARTED } }
            val aliceReporter = gateway.reportedEvents.first().reporterId
            sessions.signOut()
            awaitCondition { sessions.state.value == ru.zpotify.core.data.SessionState.SignedOut }

            gateway.username = "bob"
            saveSignedInSession(sessions)
            awaitCondition {
                gateway.reportedEvents.count { it.type == ListeningEventType.STARTED } >= 2
            }
            val bobReporter = gateway.reportedEvents.last { it.type == ListeningEventType.STARTED }.reporterId
            assertNotEquals(aliceReporter, bobReporter)
            sessions.signOut()

            val gatewayAgain = FakePlaybackGateway().apply { username = "alice" }
            val secondSessions = testSessionRepository()
            val second =
                PlaybackEventCollector(context, playback, gatewayAgain, secondSessions, testServerConfigStore())
            saveSignedInSession(secondSessions)
            second.start()
            playback.emit(PlaybackUiState(currentSong = song, isPlaying = true))
            awaitCondition { gatewayAgain.reportedEvents.any { it.type == ListeningEventType.STARTED } }
            assertEquals(aliceReporter, gatewayAgain.reportedEvents.first().reporterId)
            secondSessions.signOut()
            Unit
        }

    @Test
    fun serviceShutdownEmitsAppClosedAndRetainsUnsentOutboxOnFailure() =
        runBlocking {
            val playback = TestPlaybackController()
            val gateway = FakePlaybackGateway()
            val sessions = testSessionRepository()
            val collector =
                PlaybackEventCollector(context, playback, gateway, sessions, testServerConfigStore())
            saveSignedInSession(sessions)
            collector.start()
            playback.emit(PlaybackUiState(currentSong = song, isPlaying = true))
            awaitCondition { gateway.reportedEvents.any { it.type == ListeningEventType.STARTED } }

            gateway.reportHandler = { throw java.io.IOException("offline") }
            collector.onPlaybackServiceShutdown()

            awaitCondition {
                val jsonFiles = outboxJsonFiles()
                jsonFiles.isNotEmpty() && jsonFiles.any { it.readText().contains("APP_CLOSED") }
            }
            assertTrue(outboxJsonFiles().isNotEmpty())
            sessions.signOut()
            Unit
        }

    private fun outboxJsonFiles(): List<java.io.File> =
        java.io
            .File(context.filesDir, "playback_outbox")
            .listFiles()
            ?.filter { it.extension == "json" }
            .orEmpty()
}
