package ru.zpotify.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties

private const val MIN_EXT_LEN = 2
private const val MAX_EXT_LEN = 4
private const val CONNECT_TIMEOUT_MS = 20_000
private const val READ_TIMEOUT_MS = 60_000
private const val HTTP_OK_MIN = 200
private const val HTTP_OK_MAX = 299
private const val MANIFEST_SPLIT_LIMIT = 2

class FileDownloadRepository(
    private val downloadsDir: File,
    private val mediaUrlResolver: (String?) -> String?,
    private val fetchToFile: suspend (url: String, destination: File) -> Unit = ::downloadHttpFile,
) : DownloadRepository {
    private val lock = Any()
    private val manifestFile = File(downloadsDir, "manifest.properties")
    private val entries = mutableMapOf<Long, DownloadedSong>()
    private val mutex = Mutex()

    private val mutableDownloads = MutableStateFlow<List<DownloadedSong>>(emptyList())
    override val downloads = mutableDownloads.asStateFlow()

    private val mutableActive = MutableStateFlow<Set<Long>>(emptySet())
    override val activeSongIds = mutableActive.asStateFlow()

    init {
        downloadsDir.mkdirs()
        loadManifest()
        pruneMissingFiles()
        publish()
    }

    override fun localFileFor(songId: Long): String? =
        synchronized(lock) {
            entries[songId]?.localFilePath?.let { path -> if (File(path).exists()) path else null }
        }

    override fun localCoverFor(songId: Long): String? =
        synchronized(lock) {
            entries[songId]?.localCoverPath?.let { path -> if (File(path).exists()) path else null }
        }

    @Suppress("RethrowCaughtException")
    override suspend fun download(
        song: FavoriteSong,
        sourcePlaylistName: String?,
    ) {
        if (song.id <= 0 || song.filePath.isBlank()) return
        if (localFileFor(song.id) != null) return
        val alreadyActive = synchronized(lock) { !mutableActive.value.contains(song.id) }.not()
        if (alreadyActive) return
        mutableActive.update { it + song.id }
        try {
            mutex.withLock {
                val audioUrl = mediaUrlResolver(song.filePath) ?: return
                val ext =
                    song.filePath
                        .substringAfterLast('.', "")
                        .lowercase()
                        .takeIf { it.length in MIN_EXT_LEN..MAX_EXT_LEN && it.all(Char::isLetterOrDigit) }
                        ?: "audio"
                val target = File(downloadsDir, "${song.id}.$ext")
                val partial = File(downloadsDir, "${song.id}.part")
                partial.delete()
                try {
                    fetchToFile(audioUrl, partial)
                    require(partial.length() > 0L) { "Downloaded file is empty" }
                    partial.renameTo(target)
                    val coverLocal = downloadCoverIfAvailable(song)
                    val entry =
                        DownloadedSong(
                            song = song,
                            localFilePath = target.absolutePath,
                            localCoverPath = coverLocal,
                            sourcePlaylistName = sourcePlaylistName,
                        )
                    synchronized(lock) {
                        entries[song.id] = entry
                        saveManifestLocked()
                    }
                    publish()
                } finally {
                    if (partial.exists()) partial.delete()
                }
            }
        } catch (error: CancellationException) {
            throw error
        } finally {
            mutableActive.update { it - song.id }
        }
    }

    override suspend fun remove(songId: Long) =
        withContext(Dispatchers.IO) {
            val removed: DownloadedSong?
            synchronized(lock) {
                removed = entries.remove(songId)
                saveManifestLocked()
            }
            removed?.localFilePath?.let { File(it).delete() }
            removed?.localCoverPath?.let { File(it).delete() }
            publish()
        }

    private suspend fun downloadCoverIfAvailable(song: FavoriteSong): String? {
        val url = mediaUrlResolver(song.coverPath) ?: return null
        val target = File(downloadsDir, "${song.id}.cover")
        val partial = File(downloadsDir, "${song.id}.cover.part")
        return runCatching {
            fetchToFile(url, partial)
            if (partial.length() > 0L) partial.renameTo(target) else false
        }.getOrDefault(false).let { ok ->
            partial.delete()
            if (ok && target.exists()) target.absolutePath else null
        }
    }

    private fun pruneMissingFiles() {
        synchronized(lock) {
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                if (!File(iterator.next().value.localFilePath).exists()) iterator.remove()
            }
            saveManifestLocked()
        }
    }

    @Suppress("LoopWithTooManyJumpStatements", "MagicNumber")
    private fun loadManifest() {
        if (!manifestFile.exists()) return
        runCatching {
            val props = Properties()
            manifestFile.inputStream().use { props.load(it) }
            val ids =
                props.stringPropertyNames().mapNotNull { key ->
                    key.removePrefix("id.").toLongOrNull().takeIf { key.startsWith("id.") }
                }
            synchronized(lock) {
                for (id in ids) {
                    val filePath = props.getProperty("path.$id") ?: continue
                    val title = props.getProperty("title.$id") ?: continue
                    val artists =
                        props
                            .getProperty("artists.$id")
                            .orEmpty()
                            .split('\u001F')
                            .filter { it.isNotBlank() }
                            .map { raw ->
                                val parts = raw.split('\u001E', limit = MANIFEST_SPLIT_LIMIT)
                                FavoriteArtist(parts.getOrNull(0).orEmpty(), parts.getOrElse(1) { parts[0] })
                            }
                    entries[id] =
                        DownloadedSong(
                            song =
                                FavoriteSong(
                                    id = id,
                                    title = title,
                                    artists = artists,
                                    durationSec = props.getProperty("duration.$id")?.toIntOrNull() ?: 0,
                                    filePath = props.getProperty("filePath.$id").orEmpty(),
                                    fileId = props.getProperty("fileId.$id")?.toLongOrNull() ?: 0L,
                                    coverPath = props.getProperty("coverPath.$id")?.takeIf { it.isNotBlank() },
                                ),
                            localFilePath = filePath,
                            localCoverPath = props.getProperty("cover.$id")?.takeIf { it.isNotBlank() },
                            sourcePlaylistName = props.getProperty("source.$id")?.takeIf { it.isNotBlank() },
                            downloadedAtEpochMs = props.getProperty("time.$id")?.toLongOrNull() ?: 0L,
                        )
                }
            }
        }
    }

    private fun saveManifestLocked() {
        downloadsDir.mkdirs()
        val props = Properties()
        for ((id, e) in entries) {
            props.setProperty("id.$id", id.toString())
            props.setProperty("path.$id", e.localFilePath)
            props.setProperty("title.$id", e.song.title)
            props.setProperty(
                "artists.$id",
                e.song.artists.joinToString("\u001F") { "${it.uuid}\u001E${it.name}" },
            )
            props.setProperty("duration.$id", e.song.durationSec.toString())
            props.setProperty("filePath.$id", e.song.filePath)
            props.setProperty("fileId.$id", e.song.fileId.toString())
            e.song.coverPath?.let { props.setProperty("coverPath.$id", it) }
            e.localCoverPath?.let { props.setProperty("cover.$id", it) }
            e.sourcePlaylistName?.let { props.setProperty("source.$id", it) }
            props.setProperty("time.$id", e.downloadedAtEpochMs.toString())
        }
        val tmp = File(downloadsDir, "manifest.properties.tmp")
        FileOutputStream(tmp).use { props.store(it, null) }
        tmp.renameTo(manifestFile)
    }

    private fun publish() {
        mutableDownloads.value =
            synchronized(lock) {
                entries.values.sortedByDescending { it.downloadedAtEpochMs }
            }
    }
}

private suspend fun downloadHttpFile(
    url: String,
    destination: File,
): Unit =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in HTTP_OK_MIN..HTTP_OK_MAX) error("Download failed with HTTP $code")
            connection.inputStream.use { input -> destination.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }
