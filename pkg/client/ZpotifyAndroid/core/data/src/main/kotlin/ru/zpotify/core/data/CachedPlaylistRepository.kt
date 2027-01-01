package ru.zpotify.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Properties

interface PlaylistCacheController {
    val cachedCount: StateFlow<Int>

    suspend fun clearCache()

    suspend fun pruneToLimit()
}

@Suppress("TooManyFunctions")
class CachedPlaylistRepository(
    private val delegate: PlaylistRepository,
    private val cacheDir: File,
    private val settings: CacheSettingsStore,
) : PlaylistRepository,
    PlaylistCacheController {
    private data class Entry(
        var playlist: FavoritePlaylist? = null,
        var songs: List<FavoriteSong> = emptyList(),
        var total: Long = 0L,
        var hasSongs: Boolean = false,
        var lastAccess: Long = 0L,
    )

    private val lock = Any()
    private var tick = 0L
    private val entries = mutableMapOf<String, Entry>()
    private val mutex = Mutex()

    private val mutableCachedCount = MutableStateFlow(0)
    override val cachedCount: StateFlow<Int> = mutableCachedCount.asStateFlow()

    init {
        cacheDir.mkdirs()
        loadAll()
        pruneLocked()
    }

    override suspend fun playlist(uuid: String): FavoritePlaylist {
        val fresh = delegate.playlist(uuid)
        withContext(Dispatchers.IO) {
            mutex.withLock {
                synchronized(lock) {
                    val entry = entries.getOrPut(uuid) { Entry() }
                    entry.playlist = fresh
                    entry.lastAccess = nextAccessLocked()
                    writeEntryLocked(uuid, entry)
                    evictLocked()
                    publishCountLocked()
                }
            }
        }
        return fresh
    }

    override suspend fun songs(
        uuid: String,
        offset: Long,
        limit: Long,
    ): PlaylistSongPage {
        val page = delegate.songs(uuid, offset, limit)
        if (offset == 0L) {
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    synchronized(lock) {
                        val entry = entries.getOrPut(uuid) { Entry() }
                        entry.songs = page.songs
                        entry.total = page.total
                        entry.hasSongs = true
                        entry.lastAccess = nextAccessLocked()
                        writeEntryLocked(uuid, entry)
                        evictLocked()
                        publishCountLocked()
                    }
                }
            }
        }
        return page
    }

    override fun cachedPlaylist(uuid: String): FavoritePlaylist? =
        synchronized(lock) {
            val entry = entries[uuid] ?: return null
            entry.lastAccess = nextAccessLocked()
            entry.playlist
        }

    override suspend fun cachedSongs(
        uuid: String,
        limit: Long,
    ): PlaylistSongPage? =
        synchronized(lock) {
            val entry = entries[uuid] ?: return null
            if (!entry.hasSongs) return null
            entry.lastAccess = nextAccessLocked()
            PlaylistSongPage(songs = entry.songs.take(limit.coerceAtLeast(1L).toInt()), total = entry.total)
        }

    override suspend fun updatePlaylist(
        uuid: String,
        name: String,
        description: String,
        isPublic: Boolean,
        year: Int?,
    ) {
        delegate.updatePlaylist(uuid, name, description, isPublic, year)
        invalidateMetadata(uuid)
    }

    override suspend fun addSong(
        playlistUuid: String,
        songId: Long,
    ) {
        delegate.addSong(playlistUuid, songId)
        invalidateSongs(playlistUuid)
    }

    override suspend fun removeSong(
        playlistUuid: String,
        songId: Long,
    ) {
        delegate.removeSong(playlistUuid, songId)
        invalidateSongs(playlistUuid)
    }

    override suspend fun createPlaylist(
        name: String,
        description: String,
        isPublic: Boolean,
    ): String = delegate.createPlaylist(name, description, isPublic)

    override suspend fun editablePlaylists(): List<FavoritePlaylist> = delegate.editablePlaylists()

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                synchronized(lock) {
                    entries.clear()
                    cacheDir.listFiles()?.forEach { it.delete() }
                    publishCountLocked()
                }
            }
        }
    }

    private fun invalidateMetadata(uuid: String) {
        synchronized(lock) {
            entries[uuid]?.playlist = null
        }
        runCatching { fileFor(uuid).delete() }
        synchronized(lock) {
            entries.remove(uuid)
            publishCountLocked()
        }
    }

    private fun invalidateSongs(uuid: String) {
        synchronized(lock) {
            val entry = entries[uuid] ?: return
            entry.songs = emptyList()
            entry.hasSongs = false
        }
        writeEntrySnapshot(uuid)
    }

    private fun writeEntrySnapshot(uuid: String) {
        val snapshot: Entry
        synchronized(lock) {
            val e = entries[uuid] ?: return
            snapshot = e.copy()
        }
        runCatching { writeEntryFile(fileFor(uuid), snapshot) }
    }

    override suspend fun user(): FavoritesUser = delegate.user()

    override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> = delegate.likedSongIds(likedPlaylistId)

    override suspend fun libraryMembership(): Set<String> = delegate.libraryMembership()

    override suspend fun follow(uuid: String) {
        delegate.follow(uuid)
        invalidateMetadata(uuid)
    }

    override suspend fun unfollow(uuid: String) {
        delegate.unfollow(uuid)
        invalidateMetadata(uuid)
    }

    override suspend fun like(
        likedPlaylistId: String,
        songId: Long,
    ) = delegate.like(likedPlaylistId, songId)

    override suspend fun unlike(
        likedPlaylistId: String,
        songId: Long,
    ) = delegate.unlike(likedPlaylistId, songId)

    override fun artworkUrl(path: String?): String? = delegate.artworkUrl(path)

    override suspend fun pruneToLimit() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                synchronized(lock) {
                    evictLocked()
                    publishCountLocked()
                }
            }
        }
    }

    @Suppress("MagicNumber")
    private fun nextAccessLocked(): Long {
        val base = System.currentTimeMillis() * 1000L
        tick = maxOf(base, tick + 1L)
        return tick
    }

    private fun evictLocked() {
        val limit = settings.maxCachedCollections.value.coerceAtLeast(1)
        if (entries.size <= limit) return
        val sorted = entries.entries.sortedBy { it.value.lastAccess }
        val toRemove = entries.size - limit
        sorted.take(toRemove).forEach { (key, _) ->
            entries.remove(key)
            fileFor(key).delete()
        }
    }

    private fun publishCountLocked() {
        mutableCachedCount.value = entries.count { it.value.playlist != null }
    }

    private fun pruneLocked() {
        synchronized(lock) {
            evictLocked()
            publishCountLocked()
        }
    }

    private fun loadAll() {
        val files = cacheDir.listFiles() ?: return
        synchronized(lock) {
            for (f in files) {
                if (!f.isFile || !f.name.endsWith(".properties")) continue
                val uuid = f.name.removeSuffix(".properties")
                runCatching {
                    val props = Properties()
                    f.inputStream().use { props.load(it) }
                    entries[uuid] = readEntry(props)
                }
            }
        }
    }

    private fun readEntry(props: Properties): Entry {
        val e =
            Entry(
                total = props.getProperty("total")?.toLongOrNull() ?: 0L,
                hasSongs = props.getProperty("hasSongs") == "true",
                lastAccess = props.getProperty("lastAccess")?.toLongOrNull() ?: 0L,
            )
        val name = props.getProperty("name")
        if (name != null) {
            e.playlist =
                FavoritePlaylist(
                    uuid = props.getProperty("uuid") ?: "",
                    name = name,
                    artists = decodeArtists(props.getProperty("artists").orEmpty()),
                    description = props.getProperty("desc")?.takeIf { it.isNotEmpty() },
                    songCount = props.getProperty("songCount")?.toIntOrNull(),
                    coverPath = props.getProperty("coverPath")?.takeIf { it.isNotEmpty() },
                    year = props.getProperty("year")?.toIntOrNull(),
                    kind = props.getProperty("kind")?.toIntOrNull() ?: 0,
                    isPublic = props.getProperty("isPublic") != "false",
                    canEdit = props.getProperty("canEdit")?.toBooleanStrictOrNull(),
                    isSaved = props.getProperty("isSaved")?.toBooleanStrictOrNull(),
                    ownerUsername = props.getProperty("ownerUsername")?.takeIf { it.isNotEmpty() },
                )
        }
        val count = props.getProperty("trackCount")?.toIntOrNull() ?: 0
        val tracks = ArrayList<FavoriteSong>(count)
        for (i in 0 until count) {
            val p = "t$i."
            tracks +=
                FavoriteSong(
                    id = props.getProperty(p + "id")?.toLongOrNull() ?: 0L,
                    title = props.getProperty(p + "title").orEmpty(),
                    artists = decodeArtists(props.getProperty(p + "artists").orEmpty()),
                    durationSec = props.getProperty(p + "dur")?.toIntOrNull() ?: 0,
                    filePath = props.getProperty(p + "file").orEmpty(),
                    fileId = props.getProperty(p + "fid")?.toLongOrNull() ?: 0L,
                    coverPath = props.getProperty(p + "cover")?.takeIf { it.isNotEmpty() },
                )
        }
        e.songs = tracks
        return e
    }

    private fun writeEntryLocked(
        uuid: String,
        entry: Entry,
    ) {
        writeEntryFile(fileFor(uuid), entry.copy())
    }

    private fun writeEntryFile(
        file: File,
        e: Entry,
    ) {
        cacheDir.mkdirs()
        val props = Properties()
        val p = e.playlist
        if (p != null) {
            props.setProperty("uuid", p.uuid)
            props.setProperty("name", p.name)
            props.setProperty("artists", encodeArtists(p.artists))
            props.setProperty("desc", p.description.orEmpty())
            p.songCount?.let { props.setProperty("songCount", it.toString()) }
            props.setProperty("coverPath", p.coverPath.orEmpty())
            p.year?.let { props.setProperty("year", it.toString()) }
            props.setProperty("kind", p.kind.toString())
            props.setProperty("isPublic", p.isPublic.toString())
            p.canEdit?.let { props.setProperty("canEdit", it.toString()) }
            p.isSaved?.let { props.setProperty("isSaved", it.toString()) }
            props.setProperty("ownerUsername", p.ownerUsername.orEmpty())
        }
        props.setProperty("total", e.total.toString())
        props.setProperty("hasSongs", e.hasSongs.toString())
        props.setProperty("lastAccess", e.lastAccess.toString())
        props.setProperty("trackCount", e.songs.size.toString())
        e.songs.forEachIndexed { i, s ->
            val prefix = "t$i."
            props.setProperty(prefix + "id", s.id.toString())
            props.setProperty(prefix + "title", s.title)
            props.setProperty(prefix + "artists", encodeArtists(s.artists))
            props.setProperty(prefix + "dur", s.durationSec.toString())
            props.setProperty(prefix + "file", s.filePath)
            props.setProperty(prefix + "fid", s.fileId.toString())
            props.setProperty(prefix + "cover", s.coverPath.orEmpty())
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { props.store(it, null) }
        tmp.renameTo(file)
    }

    private fun fileFor(uuid: String): File = File(cacheDir, uuid.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".properties")

    private companion object {
        const val ITEM_SEP = "\u001F"
        const val FIELD_SEP = "\u001E"

        fun encodeArtists(list: List<FavoriteArtist>): String =
            list.joinToString(ITEM_SEP) { "${it.uuid}$FIELD_SEP${it.name}$FIELD_SEP${it.avatarPath.orEmpty()}" }

        fun decodeArtists(raw: String): List<FavoriteArtist> =
            raw
                .split(ITEM_SEP)
                .filter { it.isNotBlank() }
                .map { item ->
                    val parts = item.split(FIELD_SEP, limit = 3)
                    FavoriteArtist(
                        parts.getOrElse(0) {
                            ""
                        },
                        parts.getOrElse(1) { parts.getOrElse(0) { "" } },
                        parts.getOrNull(2)?.takeIf(String::isNotBlank),
                    )
                }
    }
}
