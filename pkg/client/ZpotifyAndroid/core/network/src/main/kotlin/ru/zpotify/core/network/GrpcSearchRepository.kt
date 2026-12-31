package ru.zpotify.core.network

import io.grpc.ManagedChannel
import ru.zpotify.api.grpc.ListSearchHistory
import ru.zpotify.api.grpc.Paging
import ru.zpotify.api.grpc.RecordSearchFinding
import ru.zpotify.api.grpc.RecordSearchQuery
import ru.zpotify.api.grpc.Search
import ru.zpotify.api.grpc.SearchAPIGrpcKt.SearchAPICoroutineStub
import ru.zpotify.api.grpc.SearchFilters
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchRepository
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.SearchTrack

internal interface SearchApi {
    suspend fun search(request: Search.Request): Search.Response

    suspend fun recordQuery(request: RecordSearchQuery.Request)

    suspend fun recordFinding(request: RecordSearchFinding.Request)

    suspend fun listSearchHistory(request: ListSearchHistory.Request): ListSearchHistory.Response
}

internal class GrpcSearchApi(
    channel: ManagedChannel,
    private val call: AuthenticatedCall,
) : SearchApi {
    private val stub = SearchAPICoroutineStub(channel)

    override suspend fun search(request: Search.Request): Search.Response =
        call.execute(stub, request) { client, req, headers ->
            client.search(req, headers)
        }

    override suspend fun recordQuery(request: RecordSearchQuery.Request) {
        call.execute(stub, request) { client, req, headers ->
            client.recordSearchQuery(req, headers)
        }
    }

    override suspend fun recordFinding(request: RecordSearchFinding.Request) {
        call.execute(stub, request) { client, req, headers ->
            client.recordSearchFinding(req, headers)
        }
    }

    override suspend fun listSearchHistory(request: ListSearchHistory.Request): ListSearchHistory.Response =
        call.execute(stub, request) { client, req, headers ->
            client.listSearchHistory(req, headers)
        }
}

class GrpcSearchRepository internal constructor(
    private val api: SearchApi,
    private val config: NetworkConfig,
    private val currentConfig: (() -> NetworkConfig)? = null,
) : SearchRepository {
    constructor(
        channel: ManagedChannel,
        call: AuthenticatedCall,
        config: NetworkConfig,
        currentConfig: (() -> NetworkConfig)? = null,
    ) : this(GrpcSearchApi(channel, call), config, currentConfig)

    override suspend fun search(query: String): SearchResults {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchResults()
        val paging =
            Paging
                .newBuilder()
                .setLimit(SEARCH_PAGE_LIMIT)
                .setOffset(0L)
                .build()
        val request =
            Search.Request
                .newBuilder()
                .setQuery(trimmed)
                .setPaging(paging)
                .setFilters(SearchFilters.getDefaultInstance())
                .build()
        val response = api.search(request)
        return SearchResults(
            tracks = response.tracksList.map { it.toSearchTrack() },
            artists =
                response.artistsList.map { result ->
                    val artist = result.artist
                    SearchArtist(
                        uuid = artist.uuid,
                        name = artist.name,
                        avatarPath = artist.avatarFilePath.takeIf { artist.hasAvatarFilePath() && it.isNotBlank() },
                        liked = artist.liked,
                    )
                },
            albums = response.albumsList.map { it.playlist.toFavoritePlaylist() },
            playlists = response.playlistsList.map { it.playlist.toFavoritePlaylist() },
        )
    }

    override suspend fun recordQuery(query: String) {
        val request =
            RecordSearchQuery.Request
                .newBuilder()
                .setQuery(query.trim())
                .build()
        api.recordQuery(request)
    }

    override suspend fun recordFinding(
        query: String,
        findingType: String,
        findingId: String,
        name: String,
        coverPath: String?,
    ) {
        val request =
            RecordSearchFinding.Request
                .newBuilder()
                .setQuery(query.trim())
                .setFindingType(findingType)
                .setFindingId(findingId)
                .setFindingName(name)
                .setFindingCoverUrl(
                    resolveArtworkUrl(currentConfig?.invoke() ?: config, coverPath) ?: coverPath.orEmpty(),
                ).build()
        api.recordFinding(request)
    }

    override suspend fun history(): List<SearchHistoryItem> {
        val response = api.listSearchHistory(ListSearchHistory.Request.getDefaultInstance())
        return response.entriesList.map { entry ->
            SearchHistoryItem(
                query = entry.query,
                findingType = entry.findingType.takeIf(String::isNotBlank),
                findingId = entry.findingId.takeIf(String::isNotBlank),
                findingName = entry.findingName.takeIf(String::isNotBlank),
                findingCoverPath = entry.findingCoverUrl.takeIf(String::isNotBlank),
            )
        }
    }

    override fun artworkUrl(path: String?): String? = resolveArtworkUrl(currentConfig?.invoke() ?: config, path)

    private fun Search.TrackResult.toSearchTrack(): SearchTrack {
        val container = if (hasContainerPlaylist()) containerPlaylist else null
        return SearchTrack(
            song = song.toFavoriteSong(),
            containerUuid = container?.uuid?.takeIf(String::isNotBlank),
            containerName = container?.name?.takeIf(String::isNotBlank),
            isAlbumContainer = container?.isAlbum ?: false,
        )
    }

    private companion object {
        const val SEARCH_PAGE_LIMIT = 20L
    }
}
