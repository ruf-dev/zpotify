@file:Suppress("MagicNumber")

package ru.zpotify.core.network

import io.grpc.ManagedChannel
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import ru.zpotify.api.grpc.AddTorrentMagnet
import ru.zpotify.api.grpc.AddTorrentSearchResult
import ru.zpotify.api.grpc.CreateSong
import ru.zpotify.api.grpc.DeleteTorrentJob
import ru.zpotify.api.grpc.DiscardTorrentFile
import ru.zpotify.api.grpc.GetTorrentFile
import ru.zpotify.api.grpc.GetTorrentJob
import ru.zpotify.api.grpc.GetTorrentMagnet
import ru.zpotify.api.grpc.ListTorrentJobs
import ru.zpotify.api.grpc.PauseTorrentJob
import ru.zpotify.api.grpc.ResumeTorrentJob
import ru.zpotify.api.grpc.SearchTorrents
import ru.zpotify.api.grpc.SongAPIGrpcKt.SongAPICoroutineStub
import ru.zpotify.api.grpc.SubmitTorrentFile
import ru.zpotify.api.grpc.TorrentAPIGrpcKt.TorrentAPICoroutineStub
import ru.zpotify.api.grpc.TorrentFileEntry
import ru.zpotify.api.grpc.TorrentJob
import ru.zpotify.api.grpc.UserAPIGrpcKt.UserAPICoroutineStub
import ru.zpotify.core.data.AddTorrentResult
import ru.zpotify.core.data.AddTrackException
import ru.zpotify.core.data.AddTrackRepository
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.TorrentFileItem
import ru.zpotify.core.data.TorrentFileList
import ru.zpotify.core.data.TorrentImportedFileInfo
import ru.zpotify.core.data.TorrentJobFileProgress
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchAvailability
import ru.zpotify.core.data.TorrentSearchHit
import ru.zpotify.core.data.TorrentSearchResultPage
import ru.zpotify.core.data.TorrentSearchUnavailableException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

@Suppress("TooManyFunctions")
class GrpcAddTrackRepository(
    channel: ManagedChannel,
    private val call: AuthenticatedCall,
    private val sessions: SessionRepository,
    private val serverConfigStore: ServerConfigStore,
    private val httpClient: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build(),
) : AddTrackRepository {
    private val torrents = TorrentAPICoroutineStub(channel)
    private val songs = SongAPICoroutineStub(channel)
    private val users = UserAPICoroutineStub(channel)
    private val binaryMediaType = "application/octet-stream".toMediaType()

    override suspend fun torrentSearchAvailability(): TorrentSearchAvailability {
        val request =
            ru.zpotify.api.grpc.GetUserSettings.Request
                .newBuilder()
                .build()
        val response = call.execute(users, request) { stub, req, headers -> stub.getUserSettings(req, headers) }
        return when (response.settings.torrentSearchStatusValue) {
            1 -> TorrentSearchAvailability.DISABLED
            2 -> TorrentSearchAvailability.UNREACHABLE
            3 -> TorrentSearchAvailability.AVAILABLE
            else -> TorrentSearchAvailability.UNSPECIFIED
        }
    }

    override suspend fun listTorrentJobs(): List<TorrentJobSummary> {
        val request = ListTorrentJobs.Request.newBuilder().build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.listTorrentJobs(req, headers) }
        return response.jobsList.map { it.toSummary() }
    }

    override suspend fun addMagnet(magnetUri: String): AddTorrentResult {
        val request =
            AddTorrentMagnet.Request
                .newBuilder()
                .setMagnetUri(magnetUri)
                .build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.addTorrentMagnet(req, headers) }
        return response.toResult()
    }

    override suspend fun uploadTorrentFile(
        fileName: String,
        bytes: ByteArray,
    ): AddTorrentResult {
        val body =
            MultipartBody
                .Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, bytes.toRequestBodyCompat())
                .build()
        val request =
            authorizedHttpBuilder("/wapi/torrents/files")
                .post(body)
                .build()
        return withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val existingJobId = if (response.code == 409) extractJsonId(text)?.toLongOrNull() else null
                    if (existingJobId != null) return@use AddTorrentResult(existingJobId = existingJobId)
                    throw AddTrackException(httpErrorMessage(response.code, text), httpStatus = response.code)
                }
                val id = extractJsonId(text) ?: throw AddTrackException("Torrent upload response missing id")
                AddTorrentResult(uploadId = id)
            }
        }
    }

    override suspend fun uploadAudioFile(
        fileName: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
        onProgress: (Int) -> Unit,
    ): Long {
        val fileBody =
            ProgressUploadBody(
                sizeBytes = sizeBytes,
                mediaType = binaryMediaType,
                openStream = openStream,
                onProgress = onProgress,
            )
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
        builder.addFormDataPart("file", fileName, fileBody)
        val request =
            authorizedHttpBuilder("/wapi/files/upload")
                .post(builder.build())
                .build()
        return withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (response.code == 429) {
                    throw AddTrackException("upload limit reached — remove a pending track first", httpStatus = 429)
                }
                if (!response.isSuccessful) {
                    throw AddTrackException(httpErrorMessage(response.code, text), httpStatus = response.code)
                }
                extractJsonId(text)?.toLongOrNull() ?: throw AddTrackException("Upload response missing file id")
            }
        }
    }

    override suspend fun createSong(
        title: String,
        artistUuids: List<String>,
        fileId: Long,
    ): Long {
        val request =
            CreateSong.Request
                .newBuilder()
                .setTitle(title)
                .addAllArtistUuids(artistUuids)
                .setFileId(fileId)
                .build()
        val response = call.execute(songs, request) { stub, req, headers -> stub.createSong(req, headers) }
        return response.id
    }

    override suspend fun getTorrentFile(id: String): TorrentFileList {
        val request =
            GetTorrentFile.Request
                .newBuilder()
                .setId(id)
                .build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.getTorrentFile(req, headers) }
        val file = response.file
        return TorrentFileList(
            torrentName = file.torrentName,
            isResolving = file.isResolving,
            entries = file.filesList.map { it.toItem() },
        )
    }

    override suspend fun submitTorrentFile(
        id: String,
        folderName: String,
        selectedPaths: List<String>,
    ): Long {
        val request =
            SubmitTorrentFile.Request
                .newBuilder()
                .setId(id)
                .setFolderName(folderName)
                .addAllSelectedPaths(selectedPaths)
                .build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.submitTorrentFile(req, headers) }
        return response.jobId
    }

    override suspend fun discardTorrentFile(id: String) {
        val request =
            DiscardTorrentFile.Request
                .newBuilder()
                .setId(id)
                .build()
        call.execute(torrents, request) { stub, req, headers -> stub.discardTorrentFile(req, headers) }
    }

    override suspend fun searchTorrents(query: String): TorrentSearchResultPage {
        val request =
            SearchTorrents.Request
                .newBuilder()
                .setQuery(query)
                .build()
        val response =
            try {
                call.execute(torrents, request) { stub, req, headers -> stub.searchTorrents(req, headers) }
            } catch (error: StatusException) {
                throw mapSearchError(error)
            } catch (error: StatusRuntimeException) {
                throw mapSearchError(error)
            }
        return TorrentSearchResultPage(
            results =
                response.resultsList.map { hit ->
                    TorrentSearchHit(
                        id = hit.id,
                        title = hit.title,
                        sizeBytes = hit.sizeBytes,
                        indexer = hit.indexer,
                        publishedAtMillis = if (hit.hasPublishedAt()) hit.publishedAt.seconds * 1000L else 0L,
                        alreadyImported = hit.isAlreadyImported,
                    )
                },
            refreshing = response.refreshing,
        )
    }

    override suspend fun addTorrentSearchResult(id: String): AddTorrentResult {
        val request =
            AddTorrentSearchResult.Request
                .newBuilder()
                .setId(id)
                .build()
        val response =
            call.execute(
                torrents,
                request,
            ) { stub, req, headers -> stub.addTorrentSearchResult(req, headers) }
        return response.toResult()
    }

    override suspend fun getTorrentJob(jobId: Long): TorrentJobSummary? {
        val request =
            GetTorrentJob.Request
                .newBuilder()
                .setJobId(jobId)
                .build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.getTorrentJob(req, headers) }
        return if (response.hasJob()) response.job.toSummary() else null
    }

    override suspend fun pauseTorrentJob(jobId: Long) {
        val request =
            PauseTorrentJob.Request
                .newBuilder()
                .setJobId(jobId)
                .build()
        call.execute(torrents, request) { stub, req, headers -> stub.pauseTorrentJob(req, headers) }
    }

    override suspend fun resumeTorrentJob(jobId: Long) {
        val request =
            ResumeTorrentJob.Request
                .newBuilder()
                .setJobId(jobId)
                .build()
        call.execute(torrents, request) { stub, req, headers -> stub.resumeTorrentJob(req, headers) }
    }

    override suspend fun deleteTorrentJob(jobId: Long) {
        val request =
            DeleteTorrentJob.Request
                .newBuilder()
                .setJobId(jobId)
                .build()
        call.execute(torrents, request) { stub, req, headers -> stub.deleteTorrentJob(req, headers) }
    }

    override suspend fun getTorrentMagnet(jobId: Long): String {
        val request =
            GetTorrentMagnet.Request
                .newBuilder()
                .setJobId(jobId)
                .build()
        val response = call.execute(torrents, request) { stub, req, headers -> stub.getTorrentMagnet(req, headers) }
        return response.magnetUri
    }

    private suspend fun authorizedHttpBuilder(path: String): Request.Builder =
        Request
            .Builder()
            .url(serverConfigStore.config.value.origin() + path)
            .header("authorization", sessions.accessToken())

    private fun mapSearchError(error: Exception): Exception {
        val code =
            when (error) {
                is StatusException -> error.status.code
                is StatusRuntimeException -> error.status.code
                else -> null
            }
        return if (code == Status.Code.FAILED_PRECONDITION || code == Status.Code.UNAVAILABLE) {
            TorrentSearchUnavailableException(error)
        } else {
            AddTrackException(error.message ?: "Search failed", cause = error)
        }
    }

    private fun AddTorrentMagnet.Response.toResult(): AddTorrentResult =
        when {
            hasUploadId() -> AddTorrentResult(uploadId = uploadId)
            hasExistingJobId() -> AddTorrentResult(existingJobId = existingJobId)
            else -> throw AddTrackException("Server returned empty torrent response")
        }

    private fun AddTorrentSearchResult.Response.toResult(): AddTorrentResult =
        when {
            hasUploadId() -> AddTorrentResult(uploadId = uploadId)
            hasExistingJobId() -> AddTorrentResult(existingJobId = existingJobId)
            else -> throw AddTrackException("Server returned empty torrent search result")
        }

    private fun TorrentJob.toSummary(): TorrentJobSummary =
        TorrentJobSummary(
            id = id,
            name = torrentName.ifBlank { folderName },
            folderName = folderName,
            status = status,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            error = error,
            files =
                filesList.map {
                    TorrentJobFileProgress(it.path, it.downloadedBytes, it.totalBytes)
                },
            imported =
                importedFilesList.map {
                    TorrentImportedFileInfo(it.torrentPath, it.fileId, it.status, it.error, it.filePath)
                },
        )

    private fun TorrentFileEntry.toItem(): TorrentFileItem =
        TorrentFileItem(path = path, sizeBytes = sizeBytes, supported = supported)

    private fun ByteArray.toRequestBodyCompat(): RequestBody = this.toRequestBody(binaryMediaType)

    private companion object {
        val JSON_ID_REGEX = Regex("\"id\"\\s*:\\s*(?:\"([^\"]+)\"|(\\d+))")

        fun extractJsonId(body: String): String? {
            val match = JSON_ID_REGEX.find(body) ?: return null
            return match.groupValues[1].ifBlank { match.groupValues[2] }.takeIf { it.isNotBlank() }
        }

        fun httpErrorMessage(
            code: Int,
            body: String,
        ): String {
            val clean = body.trim().take(180)
            return if (clean.isBlank()) "Upload failed (HTTP $code)" else "Upload failed (HTTP $code): $clean"
        }
    }
}

private class ProgressUploadBody(
    private val sizeBytes: Long,
    private val mediaType: okhttp3.MediaType,
    private val openStream: () -> InputStream?,
    private val onProgress: (Int) -> Unit,
) : RequestBody() {
    override fun contentType() = mediaType

    override fun contentLength(): Long = sizeBytes

    override fun writeTo(sink: BufferedSink) {
        val input = openStream() ?: throw IOException("Cannot open selected file")
        input.use { stream -> copyChunks(stream, sink) }
    }

    private fun copyChunks(
        stream: InputStream,
        sink: BufferedSink,
    ) {
        val buffer = ByteArray(64 * 1024)
        var written = 0L
        var lastPercent = -1
        var read = stream.read(buffer)
        while (read != -1) {
            sink.write(buffer, 0, read)
            written += read
            if (sizeBytes > 0L) {
                val pct = ((written * 100L) / sizeBytes).toInt().coerceIn(0, 100)
                if (pct != lastPercent) {
                    lastPercent = pct
                    onProgress(pct)
                }
            }
            read = stream.read(buffer)
        }
        onProgress(100)
    }
}
