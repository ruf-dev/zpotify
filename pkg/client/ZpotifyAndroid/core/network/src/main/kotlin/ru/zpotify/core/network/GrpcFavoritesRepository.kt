package ru.zpotify.core.network

import io.grpc.ManagedChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import ru.zpotify.api.grpc.AddSongToPlaylist
import ru.zpotify.api.grpc.AlbumTag
import ru.zpotify.api.grpc.CreatePlaylist
import ru.zpotify.api.grpc.DeleteSong
import ru.zpotify.api.grpc.FollowPlaylist
import ru.zpotify.api.grpc.GetPlaylist
import ru.zpotify.api.grpc.ListPlaylists
import ru.zpotify.api.grpc.ListSongs
import ru.zpotify.api.grpc.Me
import ru.zpotify.api.grpc.Paging
import ru.zpotify.api.grpc.Playlist
import ru.zpotify.api.grpc.PlaylistAPIGrpcKt.PlaylistAPICoroutineStub
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.api.grpc.UnfollowPlaylist
import ru.zpotify.api.grpc.UpdatePlaylist
import ru.zpotify.api.grpc.UserAPIGrpcKt.UserAPICoroutineStub
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoriteTag
import ru.zpotify.core.data.FavoriteTrackPreview
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import java.net.URI

internal interface FavoritesApi {
    suspend fun me(): Me.Response

    suspend fun listSongs(request: ListSongs.Request): ListSongs.Response

    suspend fun listPlaylists(request: ListPlaylists.Request): ListPlaylists.Response

    suspend fun deleteSong(request: DeleteSong.Request)

    suspend fun getPlaylist(request: GetPlaylist.Request): GetPlaylist.Response

    suspend fun followPlaylist(request: FollowPlaylist.Request)

    suspend fun unfollowPlaylist(request: UnfollowPlaylist.Request)

    suspend fun addSong(request: AddSongToPlaylist.Request)

    suspend fun updatePlaylist(request: UpdatePlaylist.Request): UpdatePlaylist.Response =
        throw UnsupportedOperationException("updatePlaylist is not used in this test fake")

    suspend fun createPlaylist(request: CreatePlaylist.Request): CreatePlaylist.Response =
        throw UnsupportedOperationException("createPlaylist is not used in this test fake")
}

internal class GrpcFavoritesApi(
    channel: ManagedChannel,
    private val call: AuthenticatedCall,
) : FavoritesApi {
    private val users = UserAPICoroutineStub(channel)
    private val playlists = PlaylistAPICoroutineStub(channel)

    override suspend fun me(): Me.Response {
        val request = Me.Request.getDefaultInstance()
        return call.execute(users, request) { client, req, headers ->
            client.me(req, headers)
        }
    }

    override suspend fun listSongs(request: ListSongs.Request): ListSongs.Response =
        call.execute(playlists, request) { client, req, headers ->
            client.listSongs(req, headers)
        }

    override suspend fun listPlaylists(request: ListPlaylists.Request): ListPlaylists.Response =
        call.execute(playlists, request) { client, req, headers ->
            client.listPlaylists(req, headers)
        }

    override suspend fun deleteSong(request: DeleteSong.Request) {
        call.execute(playlists, request) { client, req, headers ->
            client.deleteSong(req, headers)
        }
    }

    override suspend fun getPlaylist(request: GetPlaylist.Request): GetPlaylist.Response =
        call.execute(playlists, request) { client, req, headers ->
            client.getPlaylist(req, headers)
        }

    override suspend fun followPlaylist(request: FollowPlaylist.Request) {
        call.execute(playlists, request) { client, req, headers ->
            client.followPlaylist(req, headers)
        }
    }

    override suspend fun unfollowPlaylist(request: UnfollowPlaylist.Request) {
        call.execute(playlists, request) { client, req, headers ->
            client.unfollowPlaylist(req, headers)
        }
    }

    override suspend fun addSong(request: AddSongToPlaylist.Request) {
        call.execute(playlists, request) { client, req, headers ->
            client.addSongToPlaylist(req, headers)
        }
    }

    override suspend fun updatePlaylist(request: UpdatePlaylist.Request): UpdatePlaylist.Response =
        call.execute(playlists, request) { client, req, headers ->
            client.updatePlaylist(req, headers)
        }

    override suspend fun createPlaylist(request: CreatePlaylist.Request): CreatePlaylist.Response =
        call.execute(playlists, request) { client, req, headers ->
            client.createPlaylist(req, headers)
        }
}

class GrpcFavoritesRepository internal constructor(
    private val api: FavoritesApi,
    private val config: NetworkConfig,
    private val currentConfig: (() -> NetworkConfig)? = null,
) : FavoritesRepository {
    constructor(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        currentConfig: (() -> NetworkConfig)? = null,
    ) : this(GrpcFavoritesApi(channel, call), config, currentConfig)

    override suspend fun user(): FavoritesUser {
        val response = api.me()
        require(response.hasUserData())
        val user = response.userData
        return FavoritesUser(
            username = user.username,
            pictureUrl = user.pictureUrl.takeIf { user.hasPictureUrl() && it.isNotBlank() },
            likedPlaylistId = user.likedPlaylistId,
        )
    }

    override suspend fun songs(playlistId: String): List<FavoriteSong> {
        require(playlistId.isNotBlank())
        return collectPages(
            maxItems = MAX_SONG_ITEMS,
            key = FavoriteSong::id,
        ) { offset, limit ->
            val paging =
                Paging
                    .newBuilder()
                    .setLimit(limit)
                    .setOffset(offset)
                    .build()
            val request =
                ListSongs.Request
                    .newBuilder()
                    .setPlaylistUuid(playlistId)
                    .setPaging(paging)
                    .build()
            val response = api.listSongs(request)
            Page(
                items = response.songsList.map { it.toFavoriteSong() },
                total = Integer.toUnsignedLong(response.total),
            )
        }
    }

    override suspend fun playlists(): List<FavoritePlaylist> {
        val library =
            collectPages(
                maxItems = MAX_LIBRARY_ITEMS,
                key = FavoritePlaylist::uuid,
            ) { offset, limit ->
                val paging =
                    Paging
                        .newBuilder()
                        .setLimit(limit)
                        .setOffset(offset)
                        .build()
                val request =
                    ListPlaylists.Request
                        .newBuilder()
                        .setByAuthedUser(true)
                        .setPaging(paging)
                        .build()
                val response = api.listPlaylists(request)
                Page(
                    items = response.playlistsList.map { it.toFavoritePlaylist() },
                    total = Integer.toUnsignedLong(response.total),
                )
            }
        return addPlaylistPreviews(library)
    }

    override suspend fun unlike(
        playlistId: String,
        songId: Long,
    ) {
        require(playlistId.isNotBlank())
        require(songId in 0..Int.MAX_VALUE.toLong())
        val request =
            DeleteSong.Request
                .newBuilder()
                .setPlaylistUuid(playlistId)
                .setSongId(songId.toInt())
                .build()
        api.deleteSong(request)
    }

    override fun artworkUrl(path: String?): String? = resolveArtworkUrl(currentConfig?.invoke() ?: config, path)

    private suspend fun addPlaylistPreviews(items: List<FavoritePlaylist>): List<FavoritePlaylist> =
        coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_PREVIEWS)
            items
                .map { item ->
                    async {
                        if (item.artists.isNotEmpty()) {
                            item
                        } else {
                            semaphore.withPermit { loadPreview(item) }
                        }
                    }
                }.awaitAll()
        }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun loadPreview(item: FavoritePlaylist): FavoritePlaylist {
        if (item.uuid.isBlank()) return item.copy(previewError = true)
        return try {
            val paging =
                Paging
                    .newBuilder()
                    .setLimit(PREVIEW_SIZE.toLong())
                    .setOffset(0)
                    .build()
            val request =
                ListSongs.Request
                    .newBuilder()
                    .setPlaylistUuid(item.uuid)
                    .setPaging(paging)
                    .build()
            val response = api.listSongs(request)
            item.copy(
                previews =
                    response.songsList
                        .distinctBy { it.id }
                        .take(PREVIEW_SIZE)
                        .map { it.toTrackPreview() },
                previewError = false,
            )
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            item.copy(previews = emptyList(), previewError = true)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            item.copy(previews = emptyList(), previewError = true)
        }
    }

    private suspend fun <T, K> collectPages(
        maxItems: Int,
        key: (T) -> K,
        fetch: suspend (offset: Long, limit: Long) -> Page<T>,
    ): List<T> {
        val result = mutableListOf<T>()
        val keys = mutableSetOf<K>()
        var offset = 0L
        var pageCount = 0
        while (offset < maxItems && pageCount < MAX_PAGE_COUNT) {
            val limit = minOf(PAGE_SIZE, maxItems - offset)
            val page = fetch(offset, limit)
            pageCount++
            val newItems = page.items.filter { keys.add(key(it)) }
            result += newItems.take(maxItems - result.size)
            offset += page.items.size
            if (page.items.isEmpty() || newItems.isEmpty() || offset >= page.total) break
        }
        return result
    }

    private data class Page<T>(
        val items: List<T>,
        val total: Long,
    )

    private companion object {
        const val PAGE_SIZE = 50L
        const val PREVIEW_SIZE = 5
        const val MAX_PAGE_COUNT = 200
        const val MAX_SONG_ITEMS = 10_000
        const val MAX_LIBRARY_ITEMS = 200
        const val MAX_CONCURRENT_PREVIEWS = 4
    }
}

fun resolveMediaUrl(
    config: NetworkConfig,
    path: String?,
): String? = resolveArtworkUrl(config, path)

internal fun resolveArtworkUrl(
    config: NetworkConfig,
    path: String?,
): String? {
    if (path.isNullOrBlank() || path.startsWith("generative:")) return null
    if (path.startsWith("https://") || path.startsWith("http://")) return path
    val scheme = if (config.useTls) "https" else "http"
    val pathOnly = path.substringBefore('?')
    val query = path.substringAfter('?', "").takeIf { '?' in path && it.isNotEmpty() }
    val relativePath = "/" + pathOnly.trimStart('/')
    val base = URI(scheme, null, config.host, config.port, relativePath, null, null).toASCIIString()
    return if (query != null) "$base?$query" else base
}

internal fun SongBase.toFavoriteSong(): FavoriteSong =
    FavoriteSong(
        id = id,
        title = title,
        artists =
            artistsList.map {
                FavoriteArtist(
                    it.uuid,
                    it.name,
                    if (it.hasAvatarFilePath()) it.avatarFilePath.takeIf(String::isNotBlank) else null,
                )
            },
        durationSec = durationSec,
        filePath = filePath,
        fileId = fileId,
        coverPath = coverFilePath.takeIf(String::isNotBlank),
    )

internal fun Playlist.toFavoritePlaylist(): FavoritePlaylist =
    FavoritePlaylist(
        uuid = uuid,
        name = name,
        artists =
            artistsList.map {
                FavoriteArtist(
                    it.uuid,
                    it.name,
                    if (it.hasAvatarFilePath()) it.avatarFilePath.takeIf(String::isNotBlank) else null,
                )
            },
        description = if (hasDescription()) description else null,
        songCount = if (hasSongCount()) songCount else null,
        coverPath = if (hasCoverFilePath()) coverFilePath.takeIf(String::isNotBlank) else null,
        year = if (hasYear()) year else null,
        kind = kindValue,
        isPublic = isPublic,
        tags = tagsList.map { it.toFavoriteTag() },
        canEdit = if (hasCanEdit()) canEdit else null,
        isSaved = if (hasIsSaved()) isSaved else null,
        ownerUsername = if (hasOwnerUsername()) ownerUsername else null,
    )

private fun AlbumTag.toFavoriteTag(): FavoriteTag =
    FavoriteTag(
        kind = kindValue,
        value = value,
        versionKind = if (hasAlbumVersion()) albumVersion.versionKindValue else null,
        parentPlaylistUuid =
            if (hasAlbumVersion()) {
                albumVersion.parentPlaylistUuid.takeIf(String::isNotBlank)
            } else {
                null
            },
    )

private fun SongBase.toTrackPreview(): FavoriteTrackPreview =
    FavoriteTrackPreview(
        title = title,
        artist = artistsList.joinToString(", ") { it.name },
    )
