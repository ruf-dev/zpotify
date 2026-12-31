package ru.zpotify.core.data

data class SearchTrack(
    val song: FavoriteSong,
    val containerUuid: String? = null,
    val containerName: String? = null,
    val isAlbumContainer: Boolean = false,
)

data class SearchArtist(
    val uuid: String,
    val name: String,
    val avatarPath: String? = null,
    val liked: Boolean = false,
)

data class SearchResults(
    val tracks: List<SearchTrack> = emptyList(),
    val artists: List<SearchArtist> = emptyList(),
    val albums: List<FavoritePlaylist> = emptyList(),
    val playlists: List<FavoritePlaylist> = emptyList(),
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

data class SearchHistoryItem(
    val query: String,
    val findingType: String? = null,
    val findingId: String? = null,
    val findingName: String? = null,
    val findingCoverPath: String? = null,
)

interface SearchRepository {
    suspend fun search(query: String): SearchResults

    suspend fun recordQuery(query: String)

    suspend fun recordFinding(
        query: String,
        findingType: String,
        findingId: String,
        name: String,
        coverPath: String?,
    )

    suspend fun history(): List<SearchHistoryItem>

    fun artworkUrl(path: String?): String?
}

enum class SearchSectionFilter {
    Tracks,
    Artists,
    Albums,
    Playlists,
}
