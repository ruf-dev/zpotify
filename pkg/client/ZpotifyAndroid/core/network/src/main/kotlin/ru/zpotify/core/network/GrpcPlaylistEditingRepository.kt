package ru.zpotify.core.network

import io.grpc.ManagedChannel
import ru.zpotify.api.grpc.AddSongsToPlaylist
import ru.zpotify.api.grpc.ArtistsAPIGrpcKt.ArtistsAPICoroutineStub
import ru.zpotify.api.grpc.ChangeSongsOrder
import ru.zpotify.api.grpc.ListArtist
import ru.zpotify.api.grpc.Paging
import ru.zpotify.api.grpc.PlaylistAPIGrpcKt.PlaylistAPICoroutineStub
import ru.zpotify.api.grpc.SendSongToTelegram
import ru.zpotify.api.grpc.SongAPIGrpcKt.SongAPICoroutineStub
import ru.zpotify.api.grpc.UpdatePlaylist
import ru.zpotify.api.grpc.UpdateSong
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.PlaylistEditingRepository

internal interface PlaylistEditingApi {
    suspend fun changeSongsOrder(request: ChangeSongsOrder.Request): Unit = throw UnsupportedOperationException()

    suspend fun addSongs(request: AddSongsToPlaylist.Request): Unit = throw UnsupportedOperationException()

    suspend fun updateSong(request: UpdateSong.Request): Unit = throw UnsupportedOperationException()

    suspend fun sendSongToTelegram(request: SendSongToTelegram.Request): Unit = throw UnsupportedOperationException()

    suspend fun listArtists(request: ListArtist.Request): ListArtist.Response = throw UnsupportedOperationException()

    suspend fun updatePlaylist(request: UpdatePlaylist.Request): Unit = throw UnsupportedOperationException()
}

internal class GrpcPlaylistEditingApi(
    channel: ManagedChannel,
    private val call: AuthenticatedCall,
) : PlaylistEditingApi {
    private val playlists = PlaylistAPICoroutineStub(channel)
    private val songs = SongAPICoroutineStub(channel)
    private val artists = ArtistsAPICoroutineStub(channel)

    override suspend fun changeSongsOrder(request: ChangeSongsOrder.Request) {
        call.execute(playlists, request) { client, req, headers -> client.changeSongsOrder(req, headers) }
    }

    override suspend fun addSongs(request: AddSongsToPlaylist.Request) {
        call.execute(playlists, request) { client, req, headers -> client.addSongsToPlaylist(req, headers) }
    }

    override suspend fun updateSong(request: UpdateSong.Request) {
        call.execute(songs, request) { client, req, headers -> client.updateSong(req, headers) }
    }

    override suspend fun sendSongToTelegram(request: SendSongToTelegram.Request) {
        call.execute(songs, request) { client, req, headers -> client.sendSongToTelegram(req, headers) }
    }

    override suspend fun listArtists(request: ListArtist.Request): ListArtist.Response =
        call.execute(artists, request) { client, req, headers -> client.listArtist(req, headers) }

    override suspend fun updatePlaylist(request: UpdatePlaylist.Request) {
        call.execute(playlists, request) { client, req, headers -> client.updatePlaylist(req, headers) }
    }
}

class GrpcPlaylistEditingRepository internal constructor(
    private val api: PlaylistEditingApi,
) : PlaylistEditingRepository {
    constructor(channel: ManagedChannel, call: AuthenticatedCall) : this(GrpcPlaylistEditingApi(channel, call))

    override suspend fun changeSongsOrder(
        playlistUuid: String,
        songIds: List<Long>,
    ) {
        require(playlistUuid.isNotBlank())
        require(songIds.isNotEmpty())
        val request =
            ChangeSongsOrder.Request
                .newBuilder()
                .setPlaylistUuid(playlistUuid)
                .addAllSongIds(songIds)
                .build()
        api.changeSongsOrder(request)
    }

    override suspend fun addSongs(
        playlistUuid: String,
        songIds: List<Long>,
    ) {
        require(playlistUuid.isNotBlank())
        require(songIds.all { it in 0..Int.MAX_VALUE.toLong() })
        val request =
            AddSongsToPlaylist.Request
                .newBuilder()
                .setPlaylistUuid(playlistUuid)
                .addAllSongIds(songIds.map { it.toInt() })
                .build()
        api.addSongs(request)
    }

    override suspend fun updateSong(
        songId: Long,
        title: String,
        artistUuids: List<String>,
    ) {
        val request =
            UpdateSong.Request
                .newBuilder()
                .setId(
                    songId,
                ).setTitle(title)
                .addAllArtistUuids(artistUuids)
                .build()
        api.updateSong(request)
    }

    override suspend fun sendSongToTelegram(songId: Long) {
        val request =
            SendSongToTelegram.Request
                .newBuilder()
                .setId(songId)
                .build()
        api.sendSongToTelegram(request)
    }

    override suspend fun searchArtists(
        query: String,
        limit: Int,
    ): List<FavoriteArtist> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val paging =
            Paging
                .newBuilder()
                .setLimit(limit.toLong())
                .setOffset(0L)
                .build()
        val filters =
            ListArtist.Filters
                .newBuilder()
                .setSearch(trimmed)
                .build()
        val request =
            ListArtist.Request
                .newBuilder()
                .setPaging(paging)
                .setFilters(filters)
                .build()
        return api.listArtists(request).artistsList.map { FavoriteArtist(it.uuid, it.name) }
    }

    override suspend fun updatePlaylistMetadata(
        uuid: String,
        name: String,
        description: String,
        isPublic: Boolean,
        year: Int?,
        artistUuids: List<String>,
    ) {
        val builder =
            UpdatePlaylist.Request
                .newBuilder()
                .setUuid(uuid)
                .setName(name)
                .setDescription(description)
                .setIsPublic(isPublic)
        if (year != null) builder.setYear(year)
        if (artistUuids.isNotEmpty()) builder.addAllArtistUuids(artistUuids)
        api.updatePlaylist(builder.build())
    }
}
