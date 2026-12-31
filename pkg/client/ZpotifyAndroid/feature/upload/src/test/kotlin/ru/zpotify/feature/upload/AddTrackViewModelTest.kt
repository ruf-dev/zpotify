package ru.zpotify.feature.upload

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.AddTorrentResult
import ru.zpotify.core.data.AddTrackRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.PlaylistEditingRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.TorrentFileItem
import ru.zpotify.core.data.TorrentFileList
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchAvailability
import ru.zpotify.core.data.TorrentSearchHit
import ru.zpotify.core.data.TorrentSearchResultPage
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.ByteArrayInputStream
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class AddTrackViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun magnetFlowSelectsFilesSubmitsAndOpensJobDetails() =
        runTest {
            val repo = FakeAddTrackRepo()
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                vm.setMagnetInput("magnet:?xt=urn:btih:abc")
                vm.submitMagnet()
                assertEquals(AddTrackStep.TorrentFiles, vm.state.value.step)
                assertEquals("up-1", vm.state.value.pendingUploadId)
                assertEquals(setOf("Disc/a.flac", "Disc/b.flac"), vm.state.value.selectedPaths)

                vm.toggleTorrentPath("Disc/a.flac")
                assertEquals(setOf("Disc/b.flac"), vm.state.value.selectedPaths)
                vm.submitTorrentSelection()
                assertEquals(AddTrackStep.JobDetails, vm.state.value.step)
                assertNotNull(vm.state.value.job)
                assertEquals(
                    99L,
                    vm.state.value.job
                        ?.id,
                )
                assertNull(vm.state.value.pendingUploadId)
                assertTrue(repo.discarded.isEmpty())

                vm.goBackFromStep()
                assertEquals(AddTrackStep.Choose, vm.state.value.step)
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun existingJobFromMagnetOpensManageDirectly() =
        runTest {
            val repo = FakeAddTrackRepo(magnetExistingJob = 77L)
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                vm.setMagnetInput("magnet:?xt=urn:btih:dup")
                vm.submitMagnet()
                assertEquals(AddTrackStep.JobDetails, vm.state.value.step)
                assertEquals(
                    77L,
                    vm.state.value.job
                        ?.id,
                )
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun backFromUnresolvedTorrentDiscardsPendingUpload() =
        runTest {
            val repo = FakeAddTrackRepo(resolvingFirst = true)
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                vm.setMagnetInput("magnet:?xt=urn:btih:slow")
                vm.submitMagnet()
                assertTrue(
                    vm.state.value.torrentFiles
                        ?.isResolving == true,
                )
                vm.goBackFromStep()
                assertEquals(listOf("up-1"), repo.discarded)
                assertEquals(AddTrackStep.Choose, vm.state.value.step)
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun torrentSearchReturnsHitsAndPicksResult() =
        runTest {
            val repo = FakeAddTrackRepo()
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                assertEquals(TorrentSearchAvailability.AVAILABLE, vm.state.value.searchAvailability)
                vm.openTorrentSearch()
                vm.onSearchQueryChange("Radiohead")
                vm.submitTorrentSearch()
                assertEquals(1, vm.state.value.searchResults.size)
                assertFalse(vm.state.value.searchRefreshing)

                vm.pickTorrentSearchResult(
                    vm.state.value.searchResults
                        .first(),
                )
                assertEquals(AddTrackStep.TorrentFiles, vm.state.value.step)
                assertEquals("In Rainbows FLAC", vm.state.value.pickedTorrentTitle)
                assertEquals("up-1", vm.state.value.pendingUploadId)
                vm.goBackFromStep()
                assertEquals(AddTrackStep.Search, vm.state.value.step)
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun audioUploadCreatesSongsOnceWithoutDuplicatesOnRetry() =
        runTest {
            val repo = FakeAddTrackRepo(failCreateSongFirstTime = true)
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                vm.onAudioFilesPicked(listOf("content://media/audio/1", "content://media/audio/2"))
                assertEquals(AddTrackStep.UploadMeta, vm.state.value.step)
                assertEquals(2, vm.state.value.drafts.size)
                assertTrue(
                    vm.state.value.drafts
                        .all { it.fileId != null },
                )
                assertTrue(repo.discarded.isEmpty())

                vm.saveDraftSongs()
                assertFalse(vm.state.value.draftsAllSaved)
                assertEquals(listOf(102L), repo.createdFileIds)

                vm.saveDraftSongs()
                assertTrue(vm.state.value.draftsAllSaved)
                assertEquals(listOf(102L, 101L), repo.createdFileIds)
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun invalidMagnetShowsLocalErrorWithoutNetwork() =
        runTest {
            val repo = FakeAddTrackRepo()
            val vm = makeVm(repo)
            try {
                vm.onDialogOpened()
                vm.setMagnetInput("https://not-a-magnet")
                vm.submitMagnet()
                assertEquals(AddTrackErrorKind.InvalidMagnet, vm.state.value.errorKind)
                assertEquals(0, repo.magnetCalls)
            } finally {
                vm.onDialogClosed()
            }
        }

    @Test
    fun pureFormattersMatchWebRules() {
        assertEquals("1.5 MB", formatTorrentSize(1_572_864L))
        assertEquals("2 KB", formatTorrentSize(2048L))
        assertTrue(isLosslessTitle("Album 24-bit FLAC"))
        assertFalse(isLosslessTitle("Album MP3 320"))
        assertEquals("song name here", initialTitleFromFileName("song_name-here.mp3"))
    }

    private fun makeVm(repo: FakeAddTrackRepo) =
        AddTrackViewModel(
            repo = repo,
            fileReader = FakeFileReader(),
            editing = FakeEditingRepo(),
            sessionState = PlaylistSessionState(),
        )

    private class FakeFileReader : UploadFileReader {
        override suspend fun describe(uriString: String): PickedFileMeta =
            PickedFileMeta(name = uriString.substringAfterLast('/'), sizeBytes = 4096L)

        override suspend fun readBytes(
            uriString: String,
            maxBytes: Int,
        ): ByteArray = byteArrayOf(1, 2, 3)

        override fun openStream(uriString: String): InputStream = ByteArrayInputStream(ByteArray(1024))
    }

    private class FakeEditingRepo : PlaylistEditingRepository {
        override suspend fun searchArtists(
            query: String,
            limit: Int,
        ): List<FavoriteArtist> = listOf(FavoriteArtist("art-1", "Radiohead"))
    }

    private class FakeAddTrackRepo(
        private val magnetExistingJob: Long? = null,
        private val resolvingFirst: Boolean = false,
        private val failCreateSongFirstTime: Boolean = false,
    ) : AddTrackRepository {
        val discarded = mutableListOf<String>()
        val createdFileIds = mutableListOf<Long>()
        var magnetCalls = 0
        var createSongCalls = 0
        private var failedOnce = false
        private var resolveCalls = 0

        override suspend fun torrentSearchAvailability(): TorrentSearchAvailability =
            TorrentSearchAvailability.AVAILABLE

        override suspend fun listTorrentJobs(): List<TorrentJobSummary> = listOf(job(99L, "downloading"))

        override suspend fun addMagnet(magnetUri: String): AddTorrentResult {
            magnetCalls++
            return if (magnetExistingJob != null) {
                AddTorrentResult(existingJobId = magnetExistingJob)
            } else {
                AddTorrentResult(uploadId = "up-1")
            }
        }

        override suspend fun uploadTorrentFile(
            fileName: String,
            bytes: ByteArray,
        ): AddTorrentResult = AddTorrentResult(uploadId = "up-t")

        override suspend fun uploadAudioFile(
            fileName: String,
            sizeBytes: Long,
            openStream: () -> InputStream?,
            onProgress: (Int) -> Unit,
        ): Long {
            onProgress(50)
            onProgress(100)
            return if (fileName.startsWith("2")) 102L else 101L
        }

        override suspend fun createSong(
            title: String,
            artistUuids: List<String>,
            fileId: Long,
        ): Long {
            createSongCalls++
            if (failCreateSongFirstTime && !failedOnce) {
                failedOnce = true
                error("transient")
            }
            createdFileIds.add(fileId)
            return fileId * 10
        }

        override suspend fun getTorrentFile(id: String): TorrentFileList {
            resolveCalls++
            val resolving = resolvingFirst && resolveCalls == 1
            return if (resolving) {
                TorrentFileList("In Rainbows", true, emptyList())
            } else {
                TorrentFileList(
                    "In Rainbows",
                    false,
                    listOf(
                        TorrentFileItem("Disc/a.flac", 100, true),
                        TorrentFileItem("Disc/b.flac", 120, true),
                        TorrentFileItem("cover.jpg", 30, false),
                    ),
                )
            }
        }

        override suspend fun submitTorrentFile(
            id: String,
            folderName: String,
            selectedPaths: List<String>,
        ): Long = 99L

        override suspend fun discardTorrentFile(id: String) {
            discarded.add(id)
        }

        override suspend fun searchTorrents(query: String): TorrentSearchResultPage =
            TorrentSearchResultPage(
                results =
                    listOf(
                        TorrentSearchHit(
                            "hit-1",
                            "In Rainbows FLAC",
                            500_000_000L,
                            "redacted",
                            1_700_000_000_000L,
                            false,
                        ),
                    ),
                refreshing = false,
            )

        override suspend fun addTorrentSearchResult(id: String): AddTorrentResult = AddTorrentResult(uploadId = "up-1")

        override suspend fun getTorrentJob(jobId: Long): TorrentJobSummary = job(jobId, "downloading")

        override suspend fun pauseTorrentJob(jobId: Long) = Unit

        override suspend fun resumeTorrentJob(jobId: Long) = Unit

        override suspend fun deleteTorrentJob(jobId: Long) = Unit

        override suspend fun getTorrentMagnet(jobId: Long): String = "magnet:?xt=urn:btih:test"

        private fun job(
            id: Long,
            status: String,
        ) = TorrentJobSummary(id, "In Rainbows", "In Rainbows", status, 1000, 500, "", emptyList(), emptyList())
    }
}
