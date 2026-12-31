package ru.zpotify.core.network

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.AddSongToPlaylist
import ru.zpotify.api.grpc.AlbumTag
import ru.zpotify.api.grpc.AlbumTagKind
import ru.zpotify.api.grpc.AlbumVersionMetadata
import ru.zpotify.api.grpc.ArtistBase
import ru.zpotify.api.grpc.DeleteSong
import ru.zpotify.api.grpc.FollowPlaylist
import ru.zpotify.api.grpc.GetPlaylist
import ru.zpotify.api.grpc.ListPlaylists
import ru.zpotify.api.grpc.ListSongs
import ru.zpotify.api.grpc.Me
import ru.zpotify.api.grpc.Playlist
import ru.zpotify.api.grpc.PlaylistKind
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.api.grpc.UnfollowPlaylist
import ru.zpotify.api.grpc.UserData

class GrpcPlaylistRepositoryTest {
    private class FakeApi : FavoritesApi {
        var getResponse = GetPlaylist.Response.getDefaultInstance()
        var songsResponse = ListSongs.Response.getDefaultInstance()
        var libraryResponse = ListPlaylists.Response.getDefaultInstance()
        var getRequest: GetPlaylist.Request? = null
        val songRequests = mutableListOf<ListSongs.Request>()
        val follows = mutableListOf<FollowPlaylist.Request>()
        val unfollows = mutableListOf<UnfollowPlaylist.Request>()
        val likes = mutableListOf<AddSongToPlaylist.Request>()
        val unlikes = mutableListOf<DeleteSong.Request>()

        override suspend fun me(): Me.Response =
            Me.Response
                .newBuilder()
                .setUserData(
                    UserData.newBuilder().setUsername("Alex").setLikedPlaylistId("likes"),
                ).build()

        override suspend fun listSongs(request: ListSongs.Request): ListSongs.Response {
            songRequests += request
            return songsResponse
        }

        override suspend fun listPlaylists(request: ListPlaylists.Request): ListPlaylists.Response = libraryResponse

        override suspend fun deleteSong(request: DeleteSong.Request) {
            unlikes += request
        }

        override suspend fun getPlaylist(request: GetPlaylist.Request): GetPlaylist.Response {
            getRequest = request
            return getResponse
        }

        override suspend fun followPlaylist(request: FollowPlaylist.Request) {
            follows += request
        }

        override suspend fun unfollowPlaylist(request: UnfollowPlaylist.Request) {
            unfollows += request
        }

        override suspend fun addSong(request: AddSongToPlaylist.Request) {
            likes += request
        }
    }

    private val config = NetworkConfig("example.com", 443, true)

    @Test
    fun mapsMetadataPresenceTagsAndArtistBasedType() =
        runTest {
            val version =
                AlbumVersionMetadata
                    .newBuilder()
                    .setVersionKind(AlbumVersionMetadata.VersionKind.VERSION_KIND_DELUXE)
                    .setParentPlaylistUuid("parent")
                    .build()
            val tag =
                AlbumTag
                    .newBuilder()
                    .setKind(AlbumTagKind.ALBUM_TAG_KIND_GENRE)
                    .setValue("synthwave")
                    .setAlbumVersion(version)
                    .build()
            val source =
                Playlist
                    .newBuilder()
                    .setUuid("playlist")
                    .setName("Night Drive")
                    .setDescription("Late-night synths")
                    .setIsPublic(false)
                    .addArtists(ArtistBase.newBuilder().setUuid("artist").setName("Aurora"))
                    .setSongCount(102)
                    .setCoverFilePath("cover.jpg")
                    .setYear(2025)
                    .setCanEdit(true)
                    .setIsSaved(true)
                    .setOwnerUsername("alex")
                    .setKind(PlaylistKind.PLAYLIST_KIND_SINGLE)
                    .addTags(tag)
                    .build()
            val api =
                FakeApi().apply {
                    getResponse =
                        GetPlaylist.Response
                            .newBuilder()
                            .setPlaylist(source)
                            .build()
                }

            val result = GrpcPlaylistRepository(api, config).playlist("playlist")

            assertEquals("playlist", api.getRequest?.uuid)
            assertEquals("Night Drive", result.name)
            assertFalse(result.isPublic)
            assertTrue(result.artists.isNotEmpty())
            assertEquals(true, result.canEdit)
            assertEquals(true, result.isSaved)
            assertEquals("alex", result.ownerUsername)
            assertEquals(PlaylistKind.PLAYLIST_KIND_SINGLE_VALUE, result.kind)
            assertEquals("synthwave", result.tags.single().value)
            assertEquals(
                AlbumVersionMetadata.VersionKind.VERSION_KIND_DELUXE_VALUE,
                result.tags.single().versionKind,
            )
            assertEquals("parent", result.tags.single().parentPlaylistUuid)
        }

    @Test
    fun missingOptionalFieldsRemainNull() =
        runTest {
            val source =
                Playlist
                    .newBuilder()
                    .setUuid("playlist")
                    .setName("Night Drive")
                    .build()
            val api =
                FakeApi().apply {
                    getResponse =
                        GetPlaylist.Response
                            .newBuilder()
                            .setPlaylist(source)
                            .build()
                }

            val result = GrpcPlaylistRepository(api, config).playlist("playlist")

            assertNull(result.description)
            assertNull(result.songCount)
            assertNull(result.coverPath)
            assertNull(result.year)
            assertNull(result.canEdit)
            assertNull(result.isSaved)
            assertNull(result.ownerUsername)
            assertFalse(result.isPublic)
        }

    @Test
    fun songsPreserveInt64IdsUnsignedTotalAndPageArguments() =
        runTest {
            val longId = Long.MAX_VALUE
            val api =
                FakeApi().apply {
                    songsResponse =
                        ListSongs.Response
                            .newBuilder()
                            .addSongs(
                                SongBase
                                    .newBuilder()
                                    .setId(longId)
                                    .setTitle("Track")
                                    .setDurationSec(61),
                            ).setTotal(-1)
                            .build()
                }

            val result = GrpcPlaylistRepository(api, config).songs("playlist", offset = 100, limit = 100)

            assertEquals(
                100L,
                api.songRequests
                    .single()
                    .paging.offset,
            )
            assertEquals(
                100L,
                api.songRequests
                    .single()
                    .paging.limit,
            )
            assertEquals(longId, result.songs.single().id)
            assertEquals(61, result.songs.single().durationSec)
            assertEquals(4_294_967_295L, result.total)
        }

    @Test
    fun likedMembershipUsesOneCompleteRequestAndDeduplicatesIds() =
        runTest {
            val api =
                FakeApi().apply {
                    songsResponse =
                        ListSongs.Response
                            .newBuilder()
                            .addSongs(SongBase.newBuilder().setId(1))
                            .addSongs(SongBase.newBuilder().setId(1))
                            .addSongs(SongBase.newBuilder().setId(2))
                            .setTotal(3)
                            .build()
                }

            val ids = GrpcPlaylistRepository(api, config).likedSongIds("likes")

            assertEquals(setOf(1L, 2L), ids)
            assertEquals(
                10_000L,
                api.songRequests
                    .single()
                    .paging.limit,
            )
            assertEquals(
                0L,
                api.songRequests
                    .single()
                    .paging.offset,
            )
            assertEquals("likes", api.songRequests.single().playlistUuid)
        }

    @Test
    fun mutationRequestsUseExistingContracts() =
        runTest {
            val api = FakeApi()
            val repository = GrpcPlaylistRepository(api, config)

            repository.follow("playlist")
            repository.unfollow("playlist")
            repository.like("likes", 42)
            repository.unlike("likes", 42)

            assertEquals("playlist", api.follows.single().playlistUuid)
            assertEquals("playlist", api.unfollows.single().playlistUuid)
            assertEquals("likes", api.likes.single().playlistUuid)
            assertEquals(42, api.likes.single().songId)
            assertEquals("likes", api.unlikes.single().playlistUuid)
            assertEquals(42, api.unlikes.single().songId)
            val failure = runCatching { repository.like("likes", Int.MAX_VALUE + 1L) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertEquals(1, api.likes.size)
        }
}
