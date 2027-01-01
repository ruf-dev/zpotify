package ru.zpotify.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.zpotify.core.data.CrossPlayBusyAction
import ru.zpotify.core.data.CrossPlayClientType
import ru.zpotify.core.data.CrossPlayError
import ru.zpotify.core.data.CrossPlayQueueItem
import ru.zpotify.core.data.CrossPlayStreamUi
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class CrossPlayUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val localStream =
        CrossPlayStreamUi(
            streamId = "local-stream",
            deviceId = "local-device",
            deviceName = "Pixel 9",
            clientType = CrossPlayClientType.ANDROID,
            trackTitle = "Local Midnight Track",
            positionMs = 30_000L,
            durationMs = 200_000L,
            isPlaying = true,
            isOnline = true,
            isThisDevice = true,
            fileId = 10L,
            queueTracks = listOf(CrossPlayQueueItem(10L, 100L)),
        )

    private val remoteStream =
        CrossPlayStreamUi(
            streamId = "web-stream",
            deviceId = "web-device",
            deviceName = "Kitchen Laptop",
            clientType = CrossPlayClientType.WEB,
            trackTitle = null,
            positionMs = 15_000L,
            durationMs = null,
            isPlaying = false,
            isOnline = true,
            isThisDevice = false,
            fileId = 20L,
            songId = 200L,
            queueTracks = listOf(CrossPlayQueueItem(20L, 200L)),
        )

    @Test
    fun devicesButtonHiddenWhenCapabilityDisabled() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = PlaybackUiState(currentSong = sampleSong()),
                    onClose = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekFraction = {},
                    crossPlayState = CrossPlayUiState(enabled = false),
                )
            }
        }
        composeRule.onNodeWithTag("crossplayDevicesButton").assertDoesNotExist()
    }

    @Test
    fun expandedDevicesButtonOpensDialogAndInvokesStreamCallbacks() {
        var playPauseStream: String? = null
        var nextStream: String? = null
        var prevStream: String? = null
        var playHereStream: String? = null
        val actions =
            CrossPlayUiActions(
                onPlayPause = { playPauseStream = it.streamId },
                onNext = { nextStream = it.streamId },
                onPrevious = { prevStream = it.streamId },
                onPlayOnThisDevice = { playHereStream = it.streamId },
            )
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = PlaybackUiState(currentSong = sampleSong()),
                    onClose = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekFraction = {},
                    crossPlayState = CrossPlayUiState(enabled = true, streams = listOf(localStream, remoteStream)),
                    crossPlayActions = actions,
                )
            }
        }

        composeRule.onNodeWithTag("crossplayDevicesButton").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("crossplayDevicesDialog").assertIsDisplayed()
        composeRule.onNodeWithText("Kitchen Laptop").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplayThisDevice_${localStream.streamId}").assertIsDisplayed()
        composeRule.onNodeWithText("Web player").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplaySeek_${localStream.streamId}").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplaySeek_${remoteStream.streamId}").assertDoesNotExist()

        composeRule.onNodeWithTag("crossplayPlayPause_${remoteStream.streamId}").performClick()
        composeRule.onNodeWithTag("crossplayNext_${remoteStream.streamId}").performClick()
        composeRule.onNodeWithTag("crossplayPrevious_${remoteStream.streamId}").performClick()
        composeRule.onNodeWithTag("crossplayPlayHere_${remoteStream.streamId}").performClick()

        assertEquals("web-stream", playPauseStream)
        assertEquals("web-stream", nextStream)
        assertEquals("web-stream", prevStream)
        assertEquals("web-stream", playHereStream)

        composeRule.onNodeWithTag("crossplayDismissDialog").performClick()
        composeRule.onNodeWithTag("crossplayDevicesDialog").assertDoesNotExist()
    }

    @Test
    fun errorBannerOfflineFallbackAndPlayHereEligibilityRenderCleanly() {
        var errorDismissals = 0
        val noQueueStream =
            remoteStream.copy(streamId = "no-queue", fileId = 0L, queueTracks = emptyList(), isOnline = false)
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                CrossPlayDevicesContent(
                    state =
                        CrossPlayUiState(
                            enabled = true,
                            streams = listOf(noQueueStream, localStream),
                            busyStreamId = localStream.streamId,
                            busyAction = CrossPlayBusyAction.PLAY_HERE,
                            error = CrossPlayError.QUEUE_UNRESOLVABLE,
                        ),
                    actions = CrossPlayUiActions(onDismissError = { errorDismissals++ }),
                )
            }
        }

        composeRule.onNodeWithTag("crossplayErrorBanner").assertIsDisplayed()
        composeRule.onNodeWithText("Offline").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplayPlayHere_no-queue").assertIsNotEnabled()
        composeRule.onNodeWithTag("crossplayPlayPause_${localStream.streamId}").assertIsNotEnabled()

        composeRule.onNodeWithTag("crossplayDismissError").performClick()
        assertEquals(1, errorDismissals)
    }

    @Test
    fun idlePlayHereEnabledWhenQueuePlayable() {
        var clicked = false
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                CrossPlayDevicesContent(
                    state = CrossPlayUiState(enabled = true, streams = listOf(remoteStream)),
                    actions = CrossPlayUiActions(onPlayOnThisDevice = { clicked = true }),
                )
            }
        }
        composeRule.onNodeWithTag("crossplayPlayHere_${remoteStream.streamId}").assertIsEnabled().performClick()
        assertEquals(true, clicked)
    }

    @Test
    fun remoteSeekSliderEmitsSeekForRemoteStreamAndMissingDurationOmitsSlider() {
        val remoteWithMeta =
            remoteStream.copy(
                trackTitle = "Remote Resolved Track",
                positionMs = 20_000L,
                durationMs = 200_000L,
            )
        val remoteNoDuration = remoteStream.copy(streamId = "web-stream-no-duration")
        var soughtStreamId: String? = null
        var soughtPositionMs: Long? = null
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                CrossPlayDevicesDialog(
                    state =
                        CrossPlayUiState(
                            enabled = true,
                            streams = listOf(localStream, remoteWithMeta, remoteNoDuration),
                        ),
                    onDismiss = {},
                    actions =
                        CrossPlayUiActions(
                            onSeek = { target, positionMs ->
                                soughtStreamId = target.streamId
                                soughtPositionMs = positionMs
                            },
                        ),
                )
            }
        }

        composeRule.onNodeWithText("Remote Resolved Track").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplaySeek_${remoteWithMeta.streamId}").assertIsDisplayed()
        composeRule.onNodeWithTag("crossplaySeek_${remoteNoDuration.streamId}").assertDoesNotExist()
        composeRule.onNodeWithTag("crossplaySeek_${localStream.streamId}").assertIsDisplayed()

        composeRule.onNodeWithTag("crossplaySeek_${remoteWithMeta.streamId}").performTouchInput {
            click(
                androidx.compose.ui.geometry
                    .Offset(width * 0.85f, centerY),
            )
        }
        composeRule.waitForIdle()

        assertEquals(remoteWithMeta.streamId, soughtStreamId)
        val position = soughtPositionMs ?: 0L
        assertEquals(true, position > 100_000L && position <= 200_000L)
    }

    private fun sampleSong() =
        FavoriteSong(
            id = 10L,
            title = "Local Midnight Track",
            artists = listOf(FavoriteArtist("a1", "Aurora")),
            durationSec = 200,
            filePath = "tracks/10.mp3",
            fileId = 10L,
            coverPath = null,
        )
}
