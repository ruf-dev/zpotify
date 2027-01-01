package ru.zpotify.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackRepeatMode
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.core.data.PlaylistPlayerSelection
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class PlayerUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun miniPlayerTransportCallbacksFireWithoutExpanding() {
        var expands = 0
        var toggles = 0
        var nexts = 0
        var prevs = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                MiniPlayerBar(
                    state = playbackState(isPlaying = true),
                    onExpand = { expands++ },
                    onToggle = { toggles++ },
                    onNext = { nexts++ },
                    onPrevious = { prevs++ },
                )
            }
        }

        composeRule.onNodeWithTag("miniPlayToggle").performClick()
        composeRule.onNodeWithTag("miniNext").performClick()
        composeRule.onNodeWithTag("miniPrevious").performClick()
        assertEquals(1, toggles)
        assertEquals(1, nexts)
        assertEquals(1, prevs)
        assertEquals(0, expands)

        composeRule.onNodeWithText("Midnight Signal").performClick()
        assertEquals(1, expands)
    }

    @Test
    fun miniPlayerWithoutCurrentSongRendersNothing() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                MiniPlayerBar(
                    state = PlaybackUiState(),
                    onExpand = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                )
            }
        }

        composeRule.onNodeWithTag("miniPlayer").assertDoesNotExist()
    }

    @Test
    fun expandedPlayerShowsFormattedTimesAndInvokesCallbacks() {
        var closed = 0
        var toggles = 0
        var nexts = 0
        var prevs = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = playbackState(isPlaying = false).copy(positionMs = 65_000L, durationMs = 214_000L),
                    onClose = { closed++ },
                    onToggle = { toggles++ },
                    onNext = { nexts++ },
                    onPrevious = { prevs++ },
                    onSeekFraction = {},
                )
            }
        }

        composeRule.onNodeWithText("1:05").assertIsDisplayed()
        composeRule.onNodeWithText("3:34").assertIsDisplayed()
        composeRule.onNodeWithTag("expandedPlayToggle").performClick()
        composeRule.onNodeWithTag("expandedNext").performClick()
        composeRule.onNodeWithTag("expandedPrevious").performClick()
        composeRule.onNodeWithContentDescription("Close player").performClick()

        assertEquals(1, closed)
        assertEquals(1, toggles)
        assertEquals(1, nexts)
        assertEquals(1, prevs)
    }

    @Test
    fun expandedSecondaryControlsExposeStateAndCallbacks() {
        var likes = 0
        var shuffles = 0
        var repeats = 0
        var artists = 0
        var tracks = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                ExpandedPlayerOverlay(
                    state = playbackState(false).copy(shuffleEnabled = true, repeatMode = PlaybackRepeatMode.ONE),
                    onClose = {},
                    onToggle = {},
                    onNext = {},
                    onPrevious = {},
                    onSeekFraction = {},
                    isCurrentLiked = true,
                    onToggleLike = { likes++ },
                    onToggleShuffle = { shuffles++ },
                    onToggleRepeat = { repeats++ },
                    onArtistClick = { artists++ },
                    onTrackClick = { tracks++ },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Shuffle on").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Unlike song").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Repeat one").assertIsDisplayed()
        composeRule.onNodeWithTag("playerShuffle").performClick()
        composeRule.onNodeWithTag("playerLike").performClick()
        composeRule.onNodeWithTag("playerRepeat").performClick()
        composeRule.onNodeWithTag("playerArtist").performClick()
        composeRule.onNodeWithTag("playerTrackTitle").performClick()
        composeRule.onNodeWithTag("playerSourceButton").performClick()
        assertEquals(1, likes)
        assertEquals(1, shuffles)
        assertEquals(1, repeats)
        assertEquals(1, artists)
        assertEquals(2, tracks)
    }

    @Test
    fun defaultSelectTrackAndPlaySelectionDelegateCorrectly() {
        val song1 = song(1)
        val song2 = song(2)
        val controller = RecordingPlayback(PlaybackUiState(currentSong = song1))

        controller.selectTrack("search", listOf(song1, song2), 1, "cover.jpg")
        assertEquals(listOf(PlaybackCall("search", listOf(song1, song2), 1, "cover.jpg")), controller.playQueueCalls)
        assertEquals(0, controller.toggleCalls)

        controller.selectTrack("search", listOf(song1, song2), 0)
        assertEquals(1, controller.toggleCalls)
        assertEquals(1, controller.playQueueCalls.size)

        controller.playSelection(
            PlaylistPlayerSelection(
                sourceId = "playlist",
                orderedTracks = listOf(song1, song2),
                selectedEntry = song2,
                selectedIndex = 1,
                remainingPages = false,
                fallbackCoverPath = "fallback.jpg",
            ),
        )
        assertEquals(
            PlaybackCall("playlist", listOf(song1, song2), 1, "fallback.jpg"),
            controller.playQueueCalls.last(),
        )
    }

    private data class PlaybackCall(
        val sourceId: String,
        val tracks: List<FavoriteSong>,
        val index: Int,
        val fallbackCoverPath: String?,
    )

    private class RecordingPlayback(
        initial: PlaybackUiState,
    ) : PlaybackController {
        override val state: StateFlow<PlaybackUiState> = MutableStateFlow(initial)
        val playQueueCalls = mutableListOf<PlaybackCall>()
        var toggleCalls = 0

        override fun playQueue(
            sourceId: String,
            tracks: List<FavoriteSong>,
            startIndex: Int,
            fallbackCoverPath: String?,
        ) {
            playQueueCalls += PlaybackCall(sourceId, tracks, startIndex, fallbackCoverPath)
        }

        override fun play() = Unit

        override fun pause() = Unit

        override fun togglePlayPause() {
            toggleCalls++
        }

        override fun next() = Unit

        override fun previous() = Unit

        override fun seekToFraction(fraction: Float) = Unit

        override fun seekToPosition(positionMs: Long) = Unit

        override fun clear() = Unit
    }

    private fun playbackState(isPlaying: Boolean) =
        PlaybackUiState(
            currentSong = song(1),
            coverUrl = null,
            isPlaying = isPlaying,
            positionMs = 42_000L,
            durationMs = 214_000L,
            bufferedFraction = 0.6f,
            queueSize = 8,
            queueIndex = 2,
            hasNext = true,
            hasPrevious = true,
        )

    private fun song(id: Long) =
        FavoriteSong(
            id = id,
            title = if (id == 1L) "Midnight Signal" else "Track $id",
            artists = listOf(FavoriteArtist("artist-$id", "Neon Echo")),
            durationSec = 214,
            filePath = "tracks/$id.mp3",
            fileId = id,
            coverPath = null,
        )
}
