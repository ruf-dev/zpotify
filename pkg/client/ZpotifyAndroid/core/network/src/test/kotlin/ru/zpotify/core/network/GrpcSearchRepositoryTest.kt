package ru.zpotify.core.network

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.ArtistBase
import ru.zpotify.api.grpc.ListSearchHistory
import ru.zpotify.api.grpc.Playlist
import ru.zpotify.api.grpc.RecordSearchFinding
import ru.zpotify.api.grpc.RecordSearchQuery
import ru.zpotify.api.grpc.Search
import ru.zpotify.api.grpc.SearchHistoryEntry
import ru.zpotify.api.grpc.SongBase
import ru.zpotify.core.data.SearchResults

class GrpcSearchRepositoryTest {
    private class FakeSearchApi : SearchApi {
        var searchCalls = 0
        var lastSearchRequest: Search.Request? = null
        var searchResponse: Search.Response = Search.Response.getDefaultInstance()
        val recordedQueries = mutableListOf<RecordSearchQuery.Request>()
        val recordedFindings = mutableListOf<RecordSearchFinding.Request>()
        var historyResponse: ListSearchHistory.Response = ListSearchHistory.Response.getDefaultInstance()

        override suspend fun search(request: Search.Request): Search.Response {
            searchCalls++
            lastSearchRequest = request
            return searchResponse
        }

        override suspend fun recordQuery(request: RecordSearchQuery.Request) {
            recordedQueries += request
        }

        override suspend fun recordFinding(request: RecordSearchFinding.Request) {
            recordedFindings += request
        }

        override suspend fun listSearchHistory(request: ListSearchHistory.Request): ListSearchHistory.Response =
            historyResponse
    }

    private val config = NetworkConfig("example.com", 8080, false)

    @Test
    fun blankQueryReturnsEmptyWithoutNetwork() =
        runTest {
            val api = FakeSearchApi()
            val repository = GrpcSearchRepository(api, config)

            assertEquals(SearchResults(), repository.search("   "))
            assertEquals(0, api.searchCalls)
        }

    @Test
    @Suppress("LongMethod")
    fun searchMapsAllSectionsAndPaging() =
        runTest {
            val api = FakeSearchApi()
            api.searchResponse =
                Search.Response
                    .newBuilder()
                    .addTracks(
                        Search.TrackResult
                            .newBuilder()
                            .setSong(
                                SongBase
                                    .newBuilder()
                                    .setId(7L)
                                    .setTitle("Track")
                                    .setFilePath("songs/7.mp3")
                                    .setDurationSec(185)
                                    .setCoverFilePath("covers/7.jpg")
                                    .addArtists(ArtistBase.newBuilder().setUuid("a1").setName("Band")),
                            ).setContainerPlaylist(
                                Search.ContainerPlaylist
                                    .newBuilder()
                                    .setUuid("album-1")
                                    .setName("Record")
                                    .setIsAlbum(true),
                            ),
                    ).addTracks(
                        Search.TrackResult
                            .newBuilder()
                            .setSong(SongBase.newBuilder().setId(8L).setTitle("Loose single")),
                    ).addArtists(
                        Search.ArtistResult.newBuilder().setArtist(
                            ArtistBase
                                .newBuilder()
                                .setUuid("artist-1")
                                .setName("Band")
                                .setLiked(true)
                                .setAvatarFilePath("avatars/band.jpg"),
                        ),
                    ).addArtists(
                        Search.ArtistResult.newBuilder().setArtist(
                            ArtistBase.newBuilder().setUuid("artist-2").setName("No avatar"),
                        ),
                    ).addAlbums(
                        Search.AlbumResult.newBuilder().setPlaylist(
                            Playlist
                                .newBuilder()
                                .setUuid("album-1")
                                .setName("Record")
                                .setCoverFilePath("covers/album.jpg")
                                .addArtists(ArtistBase.newBuilder().setUuid("artist-1").setName("Band")),
                        ),
                    ).addPlaylists(
                        Search.PlaylistResult.newBuilder().setPlaylist(
                            Playlist
                                .newBuilder()
                                .setUuid("playlist-1")
                                .setName("Mix")
                                .setSongCount(12),
                        ),
                    ).build()

            val repository = GrpcSearchRepository(api, config)
            val result = repository.search("  track  ")

            assertEquals("track", api.lastSearchRequest?.query)
            assertEquals(20L, api.lastSearchRequest?.paging?.limit)
            assertEquals(0L, api.lastSearchRequest?.paging?.offset)
            assertEquals(2, result.tracks.size)
            assertEquals("album-1", result.tracks[0].containerUuid)
            assertEquals("Record", result.tracks[0].containerName)
            assertTrue(result.tracks[0].isAlbumContainer)
            assertNull(result.tracks[1].containerUuid)
            assertEquals("covers/7.jpg", result.tracks[0].song.coverPath)
            assertEquals("http://example.com:8080/covers/7.jpg", repository.artworkUrl(result.tracks[0].song.coverPath))
            assertEquals(2, result.artists.size)
            assertEquals("avatars/band.jpg", result.artists[0].avatarPath)
            assertTrue(result.artists[0].liked)
            assertNull(result.artists[1].avatarPath)
            assertEquals(
                "Band",
                result.albums
                    .single()
                    .artists
                    .single()
                    .name,
            )
            assertEquals(12, result.playlists.single().songCount)
        }

    @Test
    fun recordAndHistoryUseResolvedCoverUrls() =
        runTest {
            val api = FakeSearchApi()
            api.historyResponse =
                ListSearchHistory.Response
                    .newBuilder()
                    .addEntries(
                        SearchHistoryEntry
                            .newBuilder()
                            .setQuery("radiohead"),
                    ).addEntries(
                        SearchHistoryEntry
                            .newBuilder()
                            .setQuery("ok computer")
                            .setFindingType("album")
                            .setFindingId("album-9")
                            .setFindingName("OK Computer")
                            .setFindingCoverUrl("https://cdn.example.com/cover.jpg"),
                    ).build()

            val repository = GrpcSearchRepository(api, config)
            repository.recordQuery("  radiohead ")
            repository.recordFinding("ok computer", "album", "album-9", "OK Computer", "covers/ok.jpg")
            repository.recordFinding("ok computer", "track", "1", "Song", null)
            val history = repository.history()

            assertEquals("radiohead", api.recordedQueries.single().query)
            assertEquals("http://example.com:8080/covers/ok.jpg", api.recordedFindings[0].findingCoverUrl)
            assertEquals("", api.recordedFindings[1].findingCoverUrl)
            assertEquals(2, history.size)
            assertNull(history[0].findingType)
            assertEquals("album", history[1].findingType)
            assertEquals("https://cdn.example.com/cover.jpg", history[1].findingCoverPath)
            assertEquals("https://cdn.example.com/cover.jpg", repository.artworkUrl(history[1].findingCoverPath))
        }
}
