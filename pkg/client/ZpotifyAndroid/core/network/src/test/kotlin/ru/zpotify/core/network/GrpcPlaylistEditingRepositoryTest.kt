package ru.zpotify.core.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.AddSongsToPlaylist
import ru.zpotify.api.grpc.ArtistBase
import ru.zpotify.api.grpc.ChangeSongsOrder
import ru.zpotify.api.grpc.ListArtist
import ru.zpotify.api.grpc.SendSongToTelegram
import ru.zpotify.api.grpc.UpdatePlaylist
import ru.zpotify.api.grpc.UpdateSong
import ru.zpotify.core.data.FavoriteArtist

class GrpcPlaylistEditingRepositoryTest {
    private val api = RecordingApi()
    private val repository = GrpcPlaylistEditingRepository(api)

    @Test
    fun changeOrderPreservesIds() =
        runBlocking {
            repository.changeSongsOrder("playlist", listOf(9L, 3L, 7L))
            assertEquals("playlist", api.order!!.playlistUuid)
            assertEquals(listOf(9L, 3L, 7L), api.order!!.songIdsList)
        }

    @Test
    fun addSongsConvertsIds() =
        runBlocking {
            repository.addSongs("playlist", listOf(9L, 3L))
            assertEquals("playlist", api.add!!.playlistUuid)
            assertEquals(listOf(9, 3), api.add!!.songIdsList)
        }

    @Test
    fun updateSongPassesFieldsWithoutTags() =
        runBlocking {
            repository.updateSong(42L, "Title", listOf("a", "b"))
            assertEquals(42L, api.song!!.id)
            assertEquals("Title", api.song!!.title)
            assertEquals(listOf("a", "b"), api.song!!.artistUuidsList)
            assertTrue(api.song!!.tagsList.isEmpty())
        }

    @Test
    fun sendSongPassesId() =
        runBlocking {
            repository.sendSongToTelegram(42L)
            assertEquals(42L, api.telegram!!.id)
        }

    @Test
    fun searchTrimsAndMapsArtists() =
        runBlocking {
            assertTrue(repository.searchArtists("  ").isEmpty())
            assertEquals(null, api.search)
            api.artists =
                ListArtist.Response
                    .newBuilder()
                    .addArtists(
                        ArtistBase
                            .newBuilder()
                            .setUuid("id")
                            .setName("Name")
                            .build(),
                    ).build()
            assertEquals(listOf(FavoriteArtist("id", "Name")), repository.searchArtists("  name  ", 12))
            assertEquals("name", api.search!!.filters.search)
            assertEquals(12L, api.search!!.paging.limit)
            assertEquals(0L, api.search!!.paging.offset)
        }

    @Test
    fun metadataIncludesOptionalFieldsOnlyWhenProvided() =
        runBlocking {
            repository.updatePlaylistMetadata("id", "Name", "Description", true, 2020, listOf("artist"))
            val populated = api.playlist!!
            assertEquals("id", populated.uuid)
            assertEquals("Name", populated.name)
            assertEquals("Description", populated.description)
            assertTrue(populated.isPublic)
            assertTrue(populated.hasYear())
            assertEquals(2020, populated.year)
            assertEquals(listOf("artist"), populated.artistUuidsList)
            repository.updatePlaylistMetadata("id", "Name", "", false, null, emptyList())
            assertFalse(api.playlist!!.hasYear())
            assertTrue(api.playlist!!.artistUuidsList.isEmpty())
        }

    private class RecordingApi : PlaylistEditingApi {
        var order: ChangeSongsOrder.Request? = null
        var add: AddSongsToPlaylist.Request? = null
        var song: UpdateSong.Request? = null
        var telegram: SendSongToTelegram.Request? = null
        var search: ListArtist.Request? = null
        var playlist: UpdatePlaylist.Request? = null
        var artists: ListArtist.Response = ListArtist.Response.getDefaultInstance()

        override suspend fun changeSongsOrder(request: ChangeSongsOrder.Request) {
            order = request
        }

        override suspend fun addSongs(request: AddSongsToPlaylist.Request) {
            add = request
        }

        override suspend fun updateSong(request: UpdateSong.Request) {
            song = request
        }

        override suspend fun sendSongToTelegram(request: SendSongToTelegram.Request) {
            telegram = request
        }

        override suspend fun listArtists(request: ListArtist.Request): ListArtist.Response {
            search = request
            return artists
        }

        override suspend fun updatePlaylist(request: UpdatePlaylist.Request) {
            playlist = request
        }
    }
}
