@file:Suppress("MagicNumber")

package ru.zpotify.feature.upload

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.zpotify.core.data.AddTorrentResult
import ru.zpotify.core.data.AddTrackException
import ru.zpotify.core.data.AddTrackRepository
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.PlaylistEditingRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.TorrentFileList
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchAvailability
import ru.zpotify.core.data.TorrentSearchHit
import ru.zpotify.core.data.TorrentSearchUnavailableException
import ru.zpotify.core.data.isPaused
import javax.inject.Inject

enum class AddTrackStep {
    Choose,
    Search,
    TorrentFiles,
    UploadMeta,
    JobDetails,
}

enum class AddTrackErrorKind {
    InvalidMagnet,
    InvalidTorrentExtension,
    UploadLimit,
    AudioUploadFailed,
    TorrentUploadFailed,
    GenericActionFailed,
    SubmitTorrentFailed,
    CreateSongFailed,
    JobActionFailed,
}

data class AudioDraftUi(
    val key: String,
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val title: String,
    val fileId: Long? = null,
    val songId: Long? = null,
    val progressPercent: Int = 0,
    val uploading: Boolean = false,
    val errorKind: AddTrackErrorKind? = null,
    val artists: List<FavoriteArtist> = emptyList(),
    val artistQuery: String = "",
    val artistSuggestions: List<FavoriteArtist> = emptyList(),
)

data class AddTrackUiState(
    val step: AddTrackStep = AddTrackStep.Choose,
    val originStep: AddTrackStep = AddTrackStep.Choose,
    val jobBackStep: AddTrackStep = AddTrackStep.Choose,
    val magnetInput: String = "",
    val actionInFlight: Boolean = false,
    val errorKind: AddTrackErrorKind? = null,
    val serverErrorDetail: String? = null,
    val searchAvailability: TorrentSearchAvailability = TorrentSearchAvailability.UNSPECIFIED,
    val jobs: List<TorrentJobSummary> = emptyList(),
    val jobsLoading: Boolean = true,
    val pendingUploadId: String? = null,
    val pendingFolderName: String = "",
    val pickedTorrentTitle: String = "",
    val torrentFiles: TorrentFileList? = null,
    val torrentFilesLoading: Boolean = false,
    val torrentFilesFailed: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val submittingTorrent: Boolean = false,
    val searchQuery: String = "",
    val searchSubmittedQuery: String = "",
    val searchResults: List<TorrentSearchHit> = emptyList(),
    val searchLoading: Boolean = false,
    val searchRefreshing: Boolean = false,
    val searchError: Boolean = false,
    val searchUnavailable: Boolean = false,
    val searchAdding: Boolean = false,
    val drafts: List<AudioDraftUi> = emptyList(),
    val draftsSaving: Boolean = false,
    val draftsAllSaved: Boolean = false,
    val job: TorrentJobSummary? = null,
    val jobLoading: Boolean = false,
    val jobBusy: Boolean = false,
    val deleteConfirmVisible: Boolean = false,
    val jobActionError: Boolean = false,
)

@Suppress("TooManyFunctions", "LargeClass", "TooGenericExceptionCaught", "SwallowedException")
@HiltViewModel
class AddTrackViewModel
    @Inject
    constructor(
        private val repo: AddTrackRepository,
        private val fileReader: UploadFileReader,
        private val editing: PlaylistEditingRepository,
        private val sessionState: PlaylistSessionState,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(AddTrackUiState())
        val state: StateFlow<AddTrackUiState> = mutableState.asStateFlow()

        private var dialogActive = false
        private var jobsPollJob: Job? = null
        private var resolveTorrentJob: Job? = null
        private var searchJob: Job? = null
        private var uploadAudioJob: Job? = null
        private var jobDetailJob: Job? = null
        private val artistSearchJobs = mutableMapOf<String, Job>()
        private var addTorrentRequestId = 0L

        fun onDialogOpened() {
            if (dialogActive) return
            dialogActive = true
            mutableState.value = AddTrackUiState()
            loadTorrentSearchAvailability()
            startJobsPolling()
        }

        fun onDialogClosed() {
            if (!dialogActive) return
            dialogActive = false
            cancelBackgroundJobs()
            discardPendingTorrent()
            mutableState.update {
                it.copy(
                    step = AddTrackStep.Choose,
                    actionInFlight = false,
                    submittingTorrent = false,
                    searchAdding = false,
                )
            }
        }

        fun setMagnetInput(value: String) {
            mutableState.update { it.copy(magnetInput = value, errorKind = null) }
        }

        fun submitMagnet() {
            val uri = mutableState.value.magnetInput.trim()
            if (uri.isEmpty() || mutableState.value.actionInFlight) return
            if (!uri.startsWith("magnet:")) {
                mutableState.update { it.copy(errorKind = AddTrackErrorKind.InvalidMagnet) }
                return
            }
            mutableState.update { it.copy(actionInFlight = true, errorKind = null, serverErrorDetail = null) }
            viewModelScope.launch {
                try {
                    val result = repo.addMagnet(uri)
                    handleTorrentHandleResult(result, origin = AddTrackStep.Choose, fallbackTitle = "")
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mutableState.update {
                        it.copy(
                            actionInFlight = false,
                            errorKind = error.toErrorKind(AddTrackErrorKind.TorrentUploadFailed),
                            serverErrorDetail = error.message,
                        )
                    }
                }
            }
        }

        fun onTorrentFilePicked(uriString: String) {
            if (mutableState.value.actionInFlight) return
            mutableState.update { it.copy(actionInFlight = true, errorKind = null, serverErrorDetail = null) }
            viewModelScope.launch {
                try {
                    val meta = fileReader.describe(uriString)
                    if (!meta.name.endsWith(".torrent", ignoreCase = true)) {
                        mutableState.update {
                            it.copy(actionInFlight = false, errorKind = AddTrackErrorKind.InvalidTorrentExtension)
                        }
                        return@launch
                    }
                    val bytes = fileReader.readBytes(uriString, MAX_TORRENT_BYTES)
                    val result = repo.uploadTorrentFile(meta.name, bytes)
                    handleTorrentHandleResult(
                        result,
                        origin = AddTrackStep.Choose,
                        fallbackTitle = meta.name.removeSuffixIgnoreCase(".torrent"),
                        folderName = meta.name.removeSuffixIgnoreCase(".torrent"),
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mutableState.update {
                        it.copy(
                            actionInFlight = false,
                            errorKind = error.toErrorKind(AddTrackErrorKind.TorrentUploadFailed),
                            serverErrorDetail = error.message,
                        )
                    }
                }
            }
        }

        fun openTorrentSearch() {
            mutableState.update { it.copy(step = AddTrackStep.Search, errorKind = null) }
            if (mutableState.value.searchSubmittedQuery.isNotBlank() && mutableState.value.searchResults.isEmpty()) {
                submitTorrentSearch()
            }
        }

        fun onSearchQueryChange(value: String) {
            mutableState.update { it.copy(searchQuery = value) }
        }

        fun submitTorrentSearch() {
            val query = mutableState.value.searchQuery.trim()
            if (query.isEmpty()) return
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    searchQuery = query,
                    searchSubmittedQuery = query,
                    searchLoading = true,
                    searchError = false,
                    searchUnavailable = false,
                    searchResults = if (it.searchSubmittedQuery == query) it.searchResults else emptyList(),
                )
            }
            searchJob =
                viewModelScope.launch {
                    var polling = true
                    while (isActive && polling && mutableState.value.searchSubmittedQuery == query) {
                        try {
                            val page = repo.searchTorrents(query)
                            mutableState.update {
                                it.copy(
                                    searchResults = page.results,
                                    searchLoading = false,
                                    searchRefreshing = page.refreshing,
                                    searchError = false,
                                    searchUnavailable = false,
                                )
                            }
                            if (page.refreshing) {
                                delay(SEARCH_POLL_MS)
                            } else {
                                polling = false
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: TorrentSearchUnavailableException) {
                            applySearchFailure(unavailable = true)
                            polling = false
                        } catch (error: Exception) {
                            applySearchFailure(unavailable = false)
                            polling = false
                        }
                    }
                }
        }

        private fun applySearchFailure(unavailable: Boolean) {
            mutableState.update {
                it.copy(
                    searchLoading = false,
                    searchRefreshing = false,
                    searchError = true,
                    searchUnavailable = unavailable,
                )
            }
        }

        fun pickTorrentSearchResult(item: TorrentSearchHit) {
            if (mutableState.value.searchAdding || item.id.isBlank()) return
            searchJob?.cancel()
            val requestId = ++addTorrentRequestId
            mutableState.update {
                it.copy(
                    searchAdding = true,
                    step = AddTrackStep.TorrentFiles,
                    originStep = AddTrackStep.Search,
                    pickedTorrentTitle = item.title,
                    torrentFiles = null,
                    torrentFilesLoading = true,
                    torrentFilesFailed = false,
                    selectedPaths = emptySet(),
                    pendingUploadId = null,
                    errorKind = null,
                )
            }
            viewModelScope.launch {
                try {
                    val result = repo.addTorrentSearchResult(item.id)
                    if (requestId != addTorrentRequestId) {
                        result.uploadId?.let { runCatching { repo.discardTorrentFile(it) } }
                        return@launch
                    }
                    mutableState.update { it.copy(searchAdding = false) }
                    handleTorrentHandleResult(
                        result,
                        origin = AddTrackStep.Search,
                        fallbackTitle = item.title,
                        folderName = "",
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (requestId != addTorrentRequestId) return@launch
                    mutableState.update {
                        it.copy(
                            searchAdding = false,
                            step = AddTrackStep.Search,
                            errorKind = error.toErrorKind(AddTrackErrorKind.TorrentUploadFailed),
                            serverErrorDetail = error.message,
                        )
                    }
                }
            }
        }

        fun enterTorrentFiles(
            uploadId: String,
            origin: AddTrackStep,
            title: String,
            folderName: String = "",
        ) {
            handleTorrentHandleResult(AddTorrentResult(uploadId = uploadId), origin, title, folderName)
        }

        private fun handleTorrentHandleResult(
            result: AddTorrentResult,
            origin: AddTrackStep,
            fallbackTitle: String,
            folderName: String = "",
        ) {
            val existingJobId = result.existingJobId
            val uploadId = result.uploadId
            when {
                existingJobId != null -> {
                    mutableState.update { it.copy(actionInFlight = false, searchAdding = false) }
                    openJobDetails(existingJobId, backTo = origin)
                }

                !uploadId.isNullOrBlank() -> {
                    startTorrentFilesSession(uploadId, origin, fallbackTitle, folderName)
                }

                else -> {
                    mutableState.update {
                        it.copy(
                            actionInFlight = false,
                            searchAdding = false,
                            errorKind = AddTrackErrorKind.TorrentUploadFailed,
                        )
                    }
                }
            }
        }

        private fun startTorrentFilesSession(
            uploadId: String,
            origin: AddTrackStep,
            title: String,
            folderName: String,
        ) {
            searchJob?.cancel()
            resolveTorrentJob?.cancel()
            mutableState.update {
                it.copy(
                    step = AddTrackStep.TorrentFiles,
                    originStep = origin,
                    actionInFlight = false,
                    pendingUploadId = uploadId,
                    pendingFolderName = folderName,
                    pickedTorrentTitle = title,
                    torrentFiles = null,
                    torrentFilesLoading = true,
                    torrentFilesFailed = false,
                    selectedPaths = emptySet(),
                    submittingTorrent = false,
                    errorKind = null,
                )
            }
            resolveTorrentJob =
                viewModelScope.launch {
                    var polling = true
                    while (isActive && polling && mutableState.value.pendingUploadId == uploadId) {
                        try {
                            val info = repo.getTorrentFile(uploadId)
                            mutableState.update {
                                it.copy(
                                    torrentFiles = info,
                                    torrentFilesLoading = info.isResolving,
                                    torrentFilesFailed = false,
                                    selectedPaths =
                                        if (!info.isResolving) {
                                            info.entries
                                                .filter { entry ->
                                                    entry.supported
                                                }.map { entry -> entry.path }
                                                .toSet()
                                        } else {
                                            it.selectedPaths
                                        },
                                )
                            }
                            if (info.isResolving) {
                                delay(RESOLVE_POLL_MS)
                            } else {
                                polling = false
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            mutableState.update { it.copy(torrentFilesLoading = false, torrentFilesFailed = true) }
                            polling = false
                        }
                    }
                }
        }

        fun toggleTorrentPath(path: String) {
            mutableState.update { state ->
                val next = state.selectedPaths.toMutableSet()
                if (!next.add(path)) next.remove(path)
                state.copy(selectedPaths = next)
            }
        }

        fun toggleAllTorrentPaths(selected: Boolean) {
            mutableState.update { state ->
                val supported =
                    state.torrentFiles
                        ?.entries
                        .orEmpty()
                        .filter { it.supported }
                        .map { it.path }
                        .toSet()
                state.copy(selectedPaths = if (selected) supported else emptySet())
            }
        }

        fun submitTorrentSelection() {
            val current = mutableState.value
            val uploadId = current.pendingUploadId ?: return
            val paths = current.selectedPaths.toList()
            if (paths.isEmpty() || current.submittingTorrent) return
            mutableState.update { it.copy(submittingTorrent = true, errorKind = null) }
            viewModelScope.launch {
                try {
                    val torrentName = current.torrentFiles?.torrentName.orEmpty()
                    val folderName = current.pendingFolderName.ifBlank { torrentName }
                    val jobId = repo.submitTorrentFile(uploadId, folderName, paths.sorted())
                    resolveTorrentJob?.cancel()
                    mutableState.update { it.copy(pendingUploadId = null, submittingTorrent = false) }
                    refreshJobsNow()
                    openJobDetails(jobId, backTo = AddTrackStep.Choose)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mutableState.update {
                        it.copy(
                            submittingTorrent = false,
                            errorKind = error.toErrorKind(AddTrackErrorKind.SubmitTorrentFailed),
                            serverErrorDetail = error.message,
                        )
                    }
                }
            }
        }

        fun goBackFromStep() {
            when (mutableState.value.step) {
                AddTrackStep.Choose -> {
                    Unit
                }

                AddTrackStep.TorrentFiles -> {
                    addTorrentRequestId++
                    resolveTorrentJob?.cancel()
                    discardPendingTorrent()
                    val target = mutableState.value.originStep
                    mutableState.update {
                        it.copy(
                            step = target,
                            submittingTorrent = false,
                            searchAdding = false,
                            actionInFlight = false,
                            pendingUploadId = null,
                            errorKind = null,
                        )
                    }
                }

                AddTrackStep.Search -> {
                    searchJob?.cancel()
                    mutableState.update { it.copy(step = AddTrackStep.Choose, searchAdding = false, errorKind = null) }
                }

                AddTrackStep.UploadMeta -> {
                    uploadAudioJob?.cancel()
                    mutableState.update { it.copy(step = AddTrackStep.Choose, drafts = emptyList(), errorKind = null) }
                }

                AddTrackStep.JobDetails -> {
                    jobDetailJob?.cancel()
                    mutableState.update {
                        it.copy(
                            step = it.jobBackStep,
                            deleteConfirmVisible = false,
                            jobActionError = false,
                        )
                    }
                }
            }
        }

        fun onAudioFilesPicked(uris: List<String>) {
            if (uris.isEmpty()) return
            val drafts =
                uris.mapIndexed { index, uriString ->
                    val name = uriString.substringAfterLast('/').takeIf { '.' in it } ?: "track-$index"
                    AudioDraftUi(
                        key = "draft-${System.nanoTime()}-$index",
                        uriString = uriString,
                        fileName = name,
                        sizeBytes = -1L,
                        title = initialTitleFromFileName(name),
                    )
                }
            startAudioUploadDrafts(drafts)
        }

        private fun startAudioUploadDrafts(drafts: List<AudioDraftUi>) {
            uploadAudioJob?.cancel()
            mutableState.update {
                it.copy(step = AddTrackStep.UploadMeta, drafts = drafts, draftsAllSaved = false, errorKind = null)
            }
            uploadAudioJob = viewModelScope.launch { runUploadsForKeys(drafts.map { it.key }) }
        }

        fun retryFailedAudioUploads() {
            val failedKeys =
                mutableState.value.drafts
                    .filter { it.fileId == null }
                    .map { it.key }
            if (failedKeys.isEmpty() || uploadAudioJob?.isActive == true) return
            uploadAudioJob = viewModelScope.launch { runUploadsForKeys(failedKeys) }
        }

        private suspend fun runUploadsForKeys(keys: List<String>) {
            for (key in keys) {
                uploadSingleDraft(key)
            }
        }

        private suspend fun uploadSingleDraft(key: String) {
            val draft = mutableState.value.drafts.firstOrNull { it.key == key } ?: return
            if (draft.fileId != null) return
            updateDraft(key) { it.copy(uploading = true, progressPercent = 0, errorKind = null) }
            try {
                val meta = fileReader.describe(draft.uriString)
                val name = meta.name.ifBlank { draft.fileName }
                updateDraft(key) {
                    it.copy(
                        fileName = name,
                        title = if (it.fileName == name) it.title else initialTitleFromFileName(name),
                        sizeBytes = meta.sizeBytes,
                    )
                }
                val fileId =
                    repo.uploadAudioFile(
                        fileName = name,
                        sizeBytes = meta.sizeBytes,
                        openStream = { fileReader.openStream(draft.uriString) },
                        onProgress = { pct -> updateDraft(key) { current -> current.copy(progressPercent = pct) } },
                    )
                updateDraft(key) { it.copy(fileId = fileId, uploading = false, progressPercent = 100) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateDraft(key) {
                    it.copy(uploading = false, errorKind = error.toErrorKind(AddTrackErrorKind.AudioUploadFailed))
                }
            }
        }

        fun updateDraftTitle(
            key: String,
            title: String,
        ) {
            updateDraft(key) { it.copy(title = title) }
        }

        fun onDraftArtistQueryChange(
            key: String,
            query: String,
        ) {
            updateDraft(key) { it.copy(artistQuery = query) }
            artistSearchJobs[key]?.cancel()
            if (query.trim().isEmpty()) {
                updateDraft(key) { it.copy(artistSuggestions = emptyList()) }
                return
            }
            artistSearchJobs[key] =
                viewModelScope.launch {
                    delay(250)
                    try {
                        val results = editing.searchArtists(query.trim(), 10)
                        updateDraft(key) { it.copy(artistSuggestions = results) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                    }
                }
        }

        fun addArtistToDraft(
            key: String,
            artist: FavoriteArtist,
        ) {
            updateDraft(key) {
                it.copy(
                    artists =
                        if (it.artists.any { existing -> existing.uuid == artist.uuid }) {
                            it.artists
                        } else {
                            it.artists +
                                artist
                        },
                    artistQuery = "",
                    artistSuggestions = emptyList(),
                )
            }
        }

        fun removeArtistFromDraft(
            key: String,
            artistUuid: String,
        ) {
            updateDraft(key) { it.copy(artists = it.artists.filterNot { existing -> existing.uuid == artistUuid }) }
        }

        fun saveDraftSongs() {
            val current = mutableState.value
            if (current.draftsSaving || current.draftsAllSaved) return
            val pending = current.drafts.filter { it.fileId != null && it.songId == null && it.title.isNotBlank() }
            if (pending.isEmpty()) return
            mutableState.update { it.copy(draftsSaving = true, errorKind = null) }
            viewModelScope.launch {
                var failed = false
                for (draft in pending) {
                    if (draft.fileId != null) {
                        failed = !createOneDraftSong(draft.key, draft.fileId) || failed
                    }
                }
                val allCreated =
                    mutableState.value.drafts
                        .filter { it.fileId != null }
                        .all { it.songId != null }
                if (allCreated && !failed) {
                    sessionState.invalidateLibrary()
                    mutableState.update { it.copy(draftsSaving = false, draftsAllSaved = true) }
                } else {
                    mutableState.update {
                        it.copy(draftsSaving = false, errorKind = AddTrackErrorKind.CreateSongFailed)
                    }
                }
            }
        }

        fun openJobDetails(
            jobId: Long,
            backTo: AddTrackStep = AddTrackStep.Choose,
        ) {
            jobDetailJob?.cancel()
            mutableState.update {
                it.copy(
                    step = AddTrackStep.JobDetails,
                    jobBackStep = backTo,
                    jobLoading = it.job?.id != jobId,
                    jobActionError = false,
                    deleteConfirmVisible = false,
                    actionInFlight = false,
                    magnetInput = "",
                )
            }
            jobDetailJob =
                viewModelScope.launch {
                    while (isActive) {
                        try {
                            val summary = repo.getTorrentJob(jobId)
                            mutableState.update { it.copy(job = summary ?: it.job, jobLoading = false) }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            mutableState.update { it.copy(jobLoading = false, jobActionError = true) }
                        }
                        delay(JOB_POLL_MS)
                    }
                }
        }

        fun toggleJobPause() {
            val job = mutableState.value.job ?: return
            if (mutableState.value.jobBusy) return
            mutableState.update { it.copy(jobBusy = true, jobActionError = false) }
            viewModelScope.launch {
                try {
                    if (job.isPaused) repo.resumeTorrentJob(job.id) else repo.pauseTorrentJob(job.id)
                    val updated = repo.getTorrentJob(job.id)
                    mutableState.update { it.copy(job = updated ?: it.job, jobBusy = false) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(jobBusy = false, jobActionError = true) }
                }
            }
        }

        fun requestDeleteJob() = mutableState.update { it.copy(deleteConfirmVisible = true) }

        fun cancelDeleteJob() = mutableState.update { it.copy(deleteConfirmVisible = false) }

        fun confirmDeleteJob() {
            val job = mutableState.value.job ?: return
            if (mutableState.value.jobBusy) return
            mutableState.update { it.copy(jobBusy = true, deleteConfirmVisible = false) }
            viewModelScope.launch {
                try {
                    repo.deleteTorrentJob(job.id)
                    refreshJobsNow()
                    mutableState.update { it.copy(jobBusy = false, job = null, step = AddTrackStep.Choose) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(jobBusy = false, jobActionError = true) }
                }
            }
        }

        private suspend fun createOneDraftSong(
            key: String,
            fileId: Long,
        ): Boolean {
            val draft = mutableState.value.drafts.firstOrNull { it.key == key } ?: return true
            return try {
                val songId = repo.createSong(draft.title.trim(), draft.artists.map { it.uuid }, fileId)
                updateDraft(key) { it.copy(songId = songId) }
                true
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
        }

        suspend fun loadMagnetForCopy(): String? {
            val jobId = mutableState.value.job?.id ?: return null
            return runCatching { repo.getTorrentMagnet(jobId) }.getOrNull()
        }

        private fun loadTorrentSearchAvailability() {
            viewModelScope.launch {
                val status =
                    runCatching { repo.torrentSearchAvailability() }.getOrDefault(
                        TorrentSearchAvailability.UNSPECIFIED,
                    )
                mutableState.update { it.copy(searchAvailability = status) }
            }
        }

        private fun startJobsPolling() {
            jobsPollJob?.cancel()
            jobsPollJob =
                viewModelScope.launch {
                    while (isActive && dialogActive) {
                        refreshJobsNow()
                        delay(JOBS_POLL_MS)
                    }
                }
        }

        private suspend fun refreshJobsNow() {
            try {
                val list = repo.listTorrentJobs()
                mutableState.update { it.copy(jobs = list, jobsLoading = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(jobsLoading = false) }
            }
        }

        private fun discardPendingTorrent() {
            val id = mutableState.value.pendingUploadId ?: return
            mutableState.update { it.copy(pendingUploadId = null) }
            viewModelScope.launch {
                runCatching { repo.discardTorrentFile(id) }
            }
        }

        private fun cancelBackgroundJobs() {
            jobsPollJob?.cancel()
            resolveTorrentJob?.cancel()
            searchJob?.cancel()
            uploadAudioJob?.cancel()
            jobDetailJob?.cancel()
            artistSearchJobs.values.forEach { it.cancel() }
            artistSearchJobs.clear()
        }

        private fun updateDraft(
            key: String,
            transform: (AudioDraftUi) -> AudioDraftUi,
        ) {
            mutableState.update { state ->
                state.copy(drafts = state.drafts.map { if (it.key == key) transform(it) else it })
            }
        }

        private fun Exception.toErrorKind(fallback: AddTrackErrorKind): AddTrackErrorKind =
            when ((this as? AddTrackException)?.httpStatus) {
                429 -> AddTrackErrorKind.UploadLimit
                else -> fallback
            }

        private companion object {
            const val MAX_TORRENT_BYTES = 10 * 1024 * 1024
            const val SEARCH_POLL_MS = 1500L
            const val RESOLVE_POLL_MS = 2000L
            const val JOBS_POLL_MS = 3500L
            const val JOB_POLL_MS = 3000L
        }
    }

internal fun String.removeSuffixIgnoreCase(suffix: String): String =
    if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this
