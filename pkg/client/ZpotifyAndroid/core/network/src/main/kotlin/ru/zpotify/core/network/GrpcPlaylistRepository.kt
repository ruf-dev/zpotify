package ru.zpotify.core.network

import io.grpc.ManagedChannel
import ru.zpotify.api.grpc.AddSongToPlaylist
import ru.zpotify.api.grpc.CreatePlaylist
import ru.zpotify.api.grpc.DeleteSong
import ru.zpotify.api.grpc.FollowPlaylist
import ru.zpotify.api.grpc.GetPlaylist
import ru.zpotify.api.grpc.ListPlaylists
import ru.zpotify.api.grpc.ListSongs
import ru.zpotify.api.grpc.Paging
import ru.zpotify.api.grpc.UnfollowPlaylist
import ru.zpotify.api.grpc.UpdatePlaylist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.LIKED_MEMBERSHIP_PAGE_SIZE
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSongPage

@Suppress("TooManyFunctions")
class GrpcPlaylistRepository internal constructor(
    private val api: FavoritesApi,
    config: NetworkConfig,
    currentConfig: (() -> NetworkConfig)? = null,
) : PlaylistRepository {
    private val favorites = GrpcFavoritesRepository(api, config, currentConfig)

    constructor(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        currentConfig: (() -> NetworkConfig)? = null,
    ) : this(GrpcFavoritesApi(channel, call), config, currentConfig)

    override suspend fun user(): FavoritesUser = favorites.user()

    override suspend fun playlist(uuid: String): FavoritePlaylist {
        require(uuid.isNotBlank())
        val request =
            GetPlaylist.Request
                .newBuilder()
                .setUuid(uuid)
                .build()
        val response = api.getPlaylist(request)
        require(response.hasPlaylist())
        return response.playlist.toFavoritePlaylist()
    }

    override suspend fun songs(
        uuid: String,
        offset: Long,
        limit: Long,
    ): PlaylistSongPage {
        require(uuid.isNotBlank())
        require(offset >= 0)
        require(limit in 1..LIKED_MEMBERSHIP_PAGE_SIZE)
        val paging =
            Paging
                .newBuilder()
                .setLimit(limit)
                .setOffset(offset)
                .build()
        val request =
            ListSongs.Request
                .newBuilder()
                .setPlaylistUuid(uuid)
                .setPaging(paging)
                .build()
        val response = api.listSongs(request)
        return PlaylistSongPage(
            songs = response.songsList.map { it.toFavoriteSong() },
            total = Integer.toUnsignedLong(response.total),
        )
    }

    override suspend fun likedSongIds(likedPlaylistId: String): Set<Long> {
        val page = songs(likedPlaylistId, offset = 0, limit = LIKED_MEMBERSHIP_PAGE_SIZE)
        return page.songs.mapTo(linkedSetOf(), FavoriteSong::id)
    }

    override suspend fun libraryMembership(): Set<String> =
        fetchLibraryPlaylists().mapTo(linkedSetOf(), FavoritePlaylist::uuid)

    override suspend fun editablePlaylists(): List<FavoritePlaylist> =
        fetchLibraryPlaylists().filter { it.canEdit != false && !it.isAlbumItem() }

    private fun FavoritePlaylist.isAlbumItem(): Boolean = artists.isNotEmpty() && kind != 1

    override suspend fun updatePlaylist(
        uuid: String,
        name: String,
        description: String,
        isPublic: Boolean,
        year: Int?,
    ) {
        require(uuid.isNotBlank())
        val builder =
            UpdatePlaylist.Request
                .newBuilder()
                .setUuid(uuid)
                .setName(name)
                .setDescription(description)
                .setIsPublic(isPublic)
        year?.let { builder.setYear(it) }
        api.updatePlaylist(builder.build())
    }

    override suspend fun addSong(
        playlistUuid: String,
        songId: Long,
    ) {
        require(playlistUuid.isNotBlank())
        require(songId in 0..Int.MAX_VALUE.toLong())
        val request =
            AddSongToPlaylist.Request
                .newBuilder()
                .setPlaylistUuid(playlistUuid)
                .setSongId(songId.toInt())
                .build()
        api.addSong(request)
    }

    override suspend fun removeSong(
        playlistUuid: String,
        songId: Long,
    ) {
        require(playlistUuid.isNotBlank())
        require(songId in 0..Int.MAX_VALUE.toLong())
        val request =
            DeleteSong.Request
                .newBuilder()
                .setPlaylistUuid(playlistUuid)
                .setSongId(songId.toInt())
                .build()
        api.deleteSong(request)
    }

    override suspend fun createPlaylist(
        name: String,
        description: String,
        isPublic: Boolean,
    ): String {
        require(name.isNotBlank())
        val request =
            CreatePlaylist.Request
                .newBuilder()
                .setName(name)
                .setDescription(description)
                .setIsPublic(isPublic)
                .build()
        val response = api.createPlaylist(request)
        require(response.uuid.isNotBlank())
        return response.uuid
    }

    private suspend fun fetchLibraryPlaylists(): List<FavoritePlaylist> {
        val items = linkedMapOf<String, FavoritePlaylist>()
        var offset = 0L
        var pageCount = 0
        while (offset < MAX_LIBRARY_ITEMS && pageCount < MAX_LIBRARY_PAGES) {
            val limit = minOf(LIBRARY_PAGE_SIZE, MAX_LIBRARY_ITEMS - offset)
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
            pageCount++
            val pageItems = response.playlistsList.map { it.toFavoritePlaylist() }
            pageItems.forEach { items[it.uuid] = it }
            offset += response.playlistsCount
            if (response.playlistsCount == 0 || pageItems.isEmpty() ||
                offset >= Integer.toUnsignedLong(response.total)
            ) {
                break
            }
        }
        return items.values.toList()
    }

    override suspend fun follow(uuid: String) {
        require(uuid.isNotBlank())
        val request =
            FollowPlaylist.Request
                .newBuilder()
                .setPlaylistUuid(uuid)
                .build()
        api.followPlaylist(request)
    }

    override suspend fun unfollow(uuid: String) {
        require(uuid.isNotBlank())
        val request =
            UnfollowPlaylist.Request
                .newBuilder()
                .setPlaylistUuid(uuid)
                .build()
        api.unfollowPlaylist(request)
    }

    override suspend fun like(
        likedPlaylistId: String,
        songId: Long,
    ) {
        require(likedPlaylistId.isNotBlank())
        require(songId in 0..Int.MAX_VALUE.toLong())
        val request =
            AddSongToPlaylist.Request
                .newBuilder()
                .setPlaylistUuid(likedPlaylistId)
                .setSongId(songId.toInt())
                .build()
        api.addSong(request)
    }

    override suspend fun unlike(
        likedPlaylistId: String,
        songId: Long,
    ) = favorites.unlike(likedPlaylistId, songId)

    override fun artworkUrl(path: String?): String? = favorites.artworkUrl(path)

    private companion object {
        const val LIBRARY_PAGE_SIZE = 50L
        const val MAX_LIBRARY_ITEMS = 200L
        const val MAX_LIBRARY_PAGES = 4
    }
}
