package ru.zpotify.core.data

import java.io.InputStream

enum class TorrentSearchAvailability {
    UNSPECIFIED,
    DISABLED,
    UNREACHABLE,
    AVAILABLE,
}

data class TorrentJobFileProgress(
    val path: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
)

data class TorrentImportedFileInfo(
    val torrentPath: String,
    val fileId: Long,
    val status: String,
    val error: String,
    val filePath: String,
)

data class TorrentJobSummary(
    val id: Long,
    val name: String,
    val folderName: String,
    val status: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val error: String,
    val files: List<TorrentJobFileProgress>,
    val imported: List<TorrentImportedFileInfo>,
)

val TorrentJobSummary.isTerminal: Boolean
    get() = status in setOf("done", "failed", "canceled", "seeding")

val TorrentJobSummary.isPaused: Boolean
    get() = status == "paused"

data class AddTorrentResult(
    val uploadId: String? = null,
    val existingJobId: Long? = null,
)

data class TorrentFileItem(
    val path: String,
    val sizeBytes: Long,
    val supported: Boolean,
)

data class TorrentFileList(
    val torrentName: String,
    val isResolving: Boolean,
    val entries: List<TorrentFileItem>,
)

data class TorrentSearchHit(
    val id: String,
    val title: String,
    val sizeBytes: Long,
    val indexer: String,
    val publishedAtMillis: Long,
    val alreadyImported: Boolean,
)

data class TorrentSearchResultPage(
    val results: List<TorrentSearchHit>,
    val refreshing: Boolean,
)

open class AddTrackException(
    message: String,
    val httpStatus: Int? = null,
    val existingJobId: Long? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

class TorrentSearchUnavailableException(
    cause: Throwable? = null,
) : AddTrackException("Torrent search is unavailable right now", httpStatus = 412, cause = cause)

@Suppress("TooManyFunctions")
interface AddTrackRepository {
    suspend fun torrentSearchAvailability(): TorrentSearchAvailability

    suspend fun listTorrentJobs(): List<TorrentJobSummary>

    suspend fun addMagnet(magnetUri: String): AddTorrentResult

    suspend fun uploadTorrentFile(
        fileName: String,
        bytes: ByteArray,
    ): AddTorrentResult

    suspend fun uploadAudioFile(
        fileName: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
        onProgress: (Int) -> Unit,
    ): Long

    suspend fun createSong(
        title: String,
        artistUuids: List<String>,
        fileId: Long,
    ): Long

    suspend fun getTorrentFile(id: String): TorrentFileList

    suspend fun submitTorrentFile(
        id: String,
        folderName: String,
        selectedPaths: List<String>,
    ): Long

    suspend fun discardTorrentFile(id: String)

    suspend fun searchTorrents(query: String): TorrentSearchResultPage

    suspend fun addTorrentSearchResult(id: String): AddTorrentResult

    suspend fun getTorrentJob(jobId: Long): TorrentJobSummary?

    suspend fun pauseTorrentJob(jobId: Long)

    suspend fun resumeTorrentJob(jobId: Long)

    suspend fun deleteTorrentJob(jobId: Long)

    suspend fun getTorrentMagnet(jobId: Long): String
}
