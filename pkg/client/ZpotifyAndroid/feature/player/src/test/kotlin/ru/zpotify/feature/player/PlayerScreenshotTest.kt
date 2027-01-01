package ru.zpotify.feature.player

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetFontScaleBefore() {
        RuntimeEnvironment.setFontScale(1f)
    }

    @After
    fun resetFontScaleAfter() {
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    fun miniPlaying() {
        showMini(playbackState(isPlaying = true))
        composeRule.onNodeWithTag("miniPlayer").captureRoboImage("src/test/screenshots/player_mini_playing.png")
    }

    @Test
    fun miniPaused() {
        showMini(playbackState(isPlaying = false))
        composeRule.onNodeWithTag("miniPlayer").captureRoboImage("src/test/screenshots/player_mini_paused.png")
    }

    @Test
    fun expandedPlaying() {
        showExpanded(playbackState(isPlaying = true))
        capture("player_expanded_playing")
    }

    @Test
    fun expandedPaused() {
        showExpanded(playbackState(isPlaying = false))
        capture("player_expanded_paused")
    }

    @Test
    fun expandedError() {
        showExpanded(playbackState(isPlaying = false).copy(error = true))
        capture("player_expanded_error")
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun expandedCompact() {
        showExpanded(playbackState(isPlaying = true))
        capture("player_expanded_compact")
    }

    @Test
    fun expandedWithCrossPlayButton() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = playbackState(isPlaying = true),
                    onClose = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekFraction = {},
                    crossPlayState = CrossPlayUiState(enabled = true),
                )
            }
        }
        capture("player_expanded_crossplay")
    }

    @Test
    fun crossPlayDevicesDialog() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                CrossPlayDevicesDialog(
                    state = crossPlayDialogState(),
                    onDismiss = {},
                )
            }
        }
        capture("player_crossplay_devices")
    }

    @Test
    fun crossPlayDevicesDialogWithError() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                CrossPlayDevicesDialog(
                    state = crossPlayDialogState().copy(error = CrossPlayError.COMMAND_FAILED),
                    onDismiss = {},
                )
            }
        }
        capture("player_crossplay_devices_error")
    }

    private fun crossPlayDialogState() =
        CrossPlayUiState(
            enabled = true,
            streams =
                listOf(
                    CrossPlayStreamUi(
                        streamId = "own-stream",
                        deviceId = "own-device",
                        deviceName = "Pixel 9 Pro",
                        clientType = CrossPlayClientType.ANDROID,
                        trackTitle = "Midnight Signal Over Neon Harbor",
                        positionMs = 64_000L,
                        durationMs = 224_000L,
                        isPlaying = true,
                        isOnline = true,
                        isThisDevice = true,
                        fileId = 7L,
                        queueTracks = listOf(CrossPlayQueueItem(7L, 70L)),
                    ),
                    CrossPlayStreamUi(
                        streamId = "web-stream",
                        deviceId = "web-device",
                        deviceName = "Alex's MacBook Pro",
                        clientType = CrossPlayClientType.WEB,
                        trackTitle = "Glass Horizon Echoes",
                        positionMs = 42_000L,
                        durationMs = 198_000L,
                        isPlaying = true,
                        isOnline = true,
                        fileId = 11L,
                        songId = 110L,
                        queueTracks = listOf(CrossPlayQueueItem(11L, 110L)),
                    ),
                    CrossPlayStreamUi(
                        streamId = "offline-stream",
                        deviceId = "tablet-device",
                        deviceName = "Galaxy Tab",
                        clientType = CrossPlayClientType.ANDROID,
                        isPlaying = false,
                        isOnline = false,
                        fileId = 0L,
                    ),
                ),
        )

    private fun showMini(state: PlaybackUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                MiniPlayerBar(
                    state = state,
                    onExpand = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun showExpanded(state: PlaybackUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = state,
                    onClose = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekFraction = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private fun playbackState(isPlaying: Boolean) =
        PlaybackUiState(
            currentSong =
                FavoriteSong(
                    id = 7L,
                    title = "Midnight Signal Over Neon Harbor",
                    artists =
                        listOf(
                            FavoriteArtist("artist-1", "Aurora Waves"),
                            FavoriteArtist("artist-2", "Velvet Wire"),
                        ),
                    durationSec = 224,
                    filePath = "tracks/7.mp3",
                    fileId = 7L,
                    coverPath = null,
                ),
            coverUrl = null,
            isPlaying = isPlaying,
            positionMs = 64_000L,
            durationMs = 224_000L,
            bufferedFraction = 0.52f,
            queueSize = 12,
            queueIndex = 3,
            hasNext = true,
            hasPrevious = true,
        )
}
