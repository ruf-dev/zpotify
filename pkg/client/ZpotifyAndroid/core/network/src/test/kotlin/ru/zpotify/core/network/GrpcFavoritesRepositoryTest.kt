package ru.zpotify.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.AddSongToPlaylist
import ru.zpotify.api.grpc.ArtistBase
import ru.zpotify.api.grpc.DeleteSong
import ru.zpotify.api.grpc.FollowPlaylist
import ru.zpotify.api.grpc.GetPlaylist
import ru.zpotify.api.grpc.ListPlaylists
import ru.zpotify.api.grpc.ListSongs
import ru.zpotify.api.grpc.Me
import ru.zpotify.api.grpc.Playlist
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.api.grpc.UnfollowPlaylist
import ru.zpotify.api.grpc.UserData
import java.io.IOException

class GrpcFavoritesRepositoryTest {
    private class FakeFavoritesApi : FavoritesApi {
        var meHandler: suspend () -> Me.Response = {
            Me.Response
                .newBuilder()
                .setUserData(
                    UserData
                        .newBuilder()
                        .setUsername("Alex")
                        .setPictureUrl("avatar.jpg")
                        .setLikedPlaylistId("likes"),
                ).build()
        }
        var songsHandler: suspend (ListSongs.Request) -> ListSongs.Response = {
            ListSongs.Response.getDefaultInstance()
        }
        var playlistsHandler: suspend (ListPlaylists.Request) -> ListPlaylists.Response = {
            ListPlaylists.Response.getDefaultInstance()
        }
        val deleted = mutableListOf<DeleteSong.Request>()

        override suspend fun me(): Me.Response = meHandler()

        override suspend fun listSongs(request: ListSongs.Request): ListSongs.Response = songsHandler(request)

        override suspend fun listPlaylists(request: ListPlaylists.Request): ListPlaylists.Response =
            playlistsHandler(request)

        override suspend fun deleteSong(request: DeleteSong.Request) {
            deleted += request
        }

        override suspend fun getPlaylist(request: GetPlaylist.Request): GetPlaylist.Response = error("Not used")

        override suspend fun followPlaylist(request: FollowPlaylist.Request) = error("Not used")

        override suspend fun unfollowPlaylist(request: UnfollowPlaylist.Request) = error("Not used")

        override suspend fun addSong(request: AddSongToPlaylist.Request) = error("Not used")
    }

    private val config = NetworkConfig("example.com", 443, true)

    @Test
    fun songsUseRawOffsetsAndRemoveDuplicates() =
        runTest {
            val api = FakeFavoritesApi()
            val offsets = mutableListOf<Long>()
            api.songsHandler = { request ->
                offsets += request.paging.offset
                when (request.paging.offset) {
                    0L -> songsResponse(listOf(song(1), song(2)), total = 4)
                    2L -> songsResponse(listOf(song(2), song(3)), total = 4)
                    else -> error("Unexpected offset")
                }
            }

            val songs = GrpcFavoritesRepository(api, config).songs("likes")

            assertEquals(listOf(1L, 2L, 3L), songs.map { it.id })
            assertEquals(listOf(0L, 2L), offsets)
        }

    @Test
    fun repeatedServerPageTerminatesWithoutDuplicates() =
        runTest {
            val api = FakeFavoritesApi()
            var calls = 0
            api.songsHandler = {
                calls++
                songsResponse(listOf(song(1), song(1)), total = 1_000)
            }

            val songs = GrpcFavoritesRepository(api, config).songs("likes")

            assertEquals(listOf(1L), songs.map { it.id })
            assertEquals(2, calls)
        }

    @Test
    fun libraryPaginationHasAnItemBound() =
        runTest {
            val api = FakeFavoritesApi()
            val offsets = mutableListOf<Long>()
            api.playlistsHandler = { request ->
                val offset = request.paging.offset.toInt()
                offsets += request.paging.offset
                val items =
                    (offset until offset + request.paging.limit.toInt()).map { index ->
                        playlist("album-$index", withArtist = true)
                    }
                ListPlaylists.Response
                    .newBuilder()
                    .addAllPlaylists(items)
                    .setTotal(1_000)
                    .build()
            }

            val items = GrpcFavoritesRepository(api, config).playlists()

            assertEquals(200, items.size)
            assertEquals(listOf(0L, 50L, 100L, 150L), offsets)
            assertEquals("album-0", items.first().uuid)
            assertEquals("album-199", items.last().uuid)
        }

    @Test
    fun previewsAreBoundedConcurrentAndFailIndependently() =
        runTest {
            val api = FakeFavoritesApi()
            val items = (0 until 6).map { index -> playlist("playlist-$index") }
            api.playlistsHandler = {
                ListPlaylists.Response
                    .newBuilder()
                    .addAllPlaylists(items)
                    .setTotal(items.size)
                    .build()
            }
            var active = 0
            var maxActive = 0
            var previewCalls = 0
            api.songsHandler = { request ->
                previewCalls++
                assertEquals(5L, request.paging.limit)
                assertEquals(0L, request.paging.offset)
                active++
                maxActive = maxOf(maxActive, active)
                try {
                    delay(50)
                    if (request.playlistUuid == "playlist-2") throw IOException("offline")
                    val songs = listOf(song(1, "First"), song(1, "Duplicate"), song(2, "Second"))
                    songsResponse(songs, total = 2)
                } finally {
                    active--
                }
            }

            val result = GrpcFavoritesRepository(api, config).playlists()

            assertEquals(6, result.size)
            assertEquals(6, previewCalls)
            assertTrue(maxActive in 1..4)
            assertFalse(result[0].previewError)
            assertEquals(listOf("First", "Second"), result[0].previews.map { it.title })
            assertTrue(result[2].previewError)
            assertTrue(result[2].previews.isEmpty())
            assertFalse(result[3].previewError)
        }

    @Test
    fun previewCancellationIsNotConvertedToPartialFailure() =
        runTest {
            val api = FakeFavoritesApi()
            api.playlistsHandler = {
                ListPlaylists.Response
                    .newBuilder()
                    .addPlaylists(playlist("playlist"))
                    .setTotal(1)
                    .build()
            }
            api.songsHandler = { throw CancellationException("cancelled") }

            val failure = runCatching { GrpcFavoritesRepository(api, config).playlists() }.exceptionOrNull()

            assertTrue(failure is CancellationException)
        }

    @Test
    fun userAndUnlikeUseExistingContracts() =
        runTest {
            val api = FakeFavoritesApi()
            val repository = GrpcFavoritesRepository(api, config)

            val user = repository.user()
            repository.unlike(user.likedPlaylistId, 42)

            assertEquals("Alex", user.username)
            assertEquals("avatar.jpg", user.pictureUrl)
            assertEquals("likes", api.deleted.single().playlistUuid)
            assertEquals(42, api.deleted.single().songId)
        }

    private fun song(
        id: Long,
        title: String = "Song $id",
    ): SongBase =
        SongBase
            .newBuilder()
            .setId(id)
            .setTitle(title)
            .addArtists(
                ArtistBase.newBuilder().setUuid("artist").setName("Neon Echo"),
            ).build()

    private fun playlist(
        uuid: String,
        withArtist: Boolean = false,
    ): Playlist {
        val builder =
            Playlist
                .newBuilder()
                .setUuid(uuid)
                .setName(uuid)
                .setSongCount(2)
        if (withArtist) {
            builder.addArtists(ArtistBase.newBuilder().setUuid("artist").setName("Neon Echo"))
        }
        return builder.build()
    }

    private fun songsResponse(
        songs: List<SongBase>,
        total: Int,
    ): ListSongs.Response =
        ListSongs.Response
            .newBuilder()
            .addAllSongs(songs)
            .setTotal(total)
            .build()
}
