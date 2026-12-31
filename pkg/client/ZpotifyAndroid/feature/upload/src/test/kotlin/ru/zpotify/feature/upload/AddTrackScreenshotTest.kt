package ru.zpotify.feature.upload

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.data.TorrentFileItem
import ru.zpotify.core.data.TorrentFileList
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchAvailability
import ru.zpotify.core.data.TorrentSearchHit
import ru.zpotify.designsystem.ZpotifyTheme
import ru.zpotify.designsystem.tokens.BrandColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddTrackScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun choose() {
        show(
            AddTrackUiState(
                step = AddTrackStep.Choose,
                searchAvailability = TorrentSearchAvailability.AVAILABLE,
                jobsLoading = false,
                jobs =
                    listOf(
                        job(1L, "downloading", 1_500_000_000L, 700_000_000L),
                        job(2L, "paused", 800_000_000L, 300_000_000L),
                    ),
            ),
        )
        capture("add_track_choose")
    }

    @Test
    fun search() {
        val now = System.currentTimeMillis()
        show(
            AddTrackUiState(
                step = AddTrackStep.Search,
                searchQuery = "In Rainbows",
                searchSubmittedQuery = "In Rainbows",
                searchResults =
                    listOf(
                        TorrentSearchHit(
                            "1",
                            "Radiohead – In Rainbows [FLAC 24bit]",
                            850_000_000L,
                            "ruTracker",
                            now - 86_400_000L * 3,
                            true,
                        ),
                        TorrentSearchHit(
                            "2",
                            "Radiohead – In Rainbows (2007) MP3 320",
                            118_000_000L,
                            "1337x",
                            now - 86_400_000L * 40,
                            false,
                        ),
                        TorrentSearchHit(
                            "3",
                            "Radiohead – In Rainbows Lossless",
                            510_000_000L,
                            "RuTor",
                            now - 86_400_000L * 2,
                            false,
                        ),
                    ),
            ),
        )
        capture("add_track_search")
    }

    @Test
    fun torrentFiles() {
        show(
            AddTrackUiState(
                step = AddTrackStep.TorrentFiles,
                pickedTorrentTitle = "Radiohead – In Rainbows",
                torrentFiles =
                    TorrentFileList(
                        "Radiohead – In Rainbows",
                        false,
                        listOf(
                            TorrentFileItem("Radiohead/01 - 15 Step.flac", 40_000_000L, true),
                            TorrentFileItem("Radiohead/02 - Bodysnatchers.flac", 38_000_000L, true),
                            TorrentFileItem("Radiohead/03 - Nude.flac", 42_000_000L, true),
                            TorrentFileItem("Radiohead/cover.jpg", 250_000L, false),
                            TorrentFileItem("Radiohead/info.txt", 12_000L, false),
                        ),
                    ),
                selectedPaths = setOf("Radiohead/01 - 15 Step.flac", "Radiohead/02 - Bodysnatchers.flac"),
                torrentFilesLoading = false,
            ),
        )
        capture("add_track_files")
    }

    @Test
    fun jobDetails() {
        show(
            AddTrackUiState(
                step = AddTrackStep.JobDetails,
                job = job(99L, "downloading", 1_500_000_000L, 800_000_000L),
                jobLoading = false,
            ),
        )
        capture("add_track_job")
    }

    private fun job(
        id: Long,
        status: String,
        total: Long,
        downloaded: Long,
    ) = TorrentJobSummary(
        id = id,
        name = "Radiohead – In Rainbows FLAC",
        folderName = "In Rainbows",
        status = status,
        totalBytes = total,
        downloadedBytes = downloaded,
        error = "",
        files = emptyList(),
        imported = emptyList(),
    )

    private fun show(state: AddTrackUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize().background(BrandColors.ColorBgBase)) {
                    AddTrackDialogContent(state = state, callbacks = AddTrackCallbacks())
                }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }
}
