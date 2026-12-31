package ru.zpotify.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaylistSongPage(
    val songs: List<FavoriteSong>,
    val total: Long,
)

@Suppress("TooManyFunctions")
interface PlaylistRepository {
    suspend fun user(): FavoritesUser

    suspend fun playlist(uuid: String): FavoritePlaylist

    suspend fun songs(
        uuid: String,
        offset: Long,
        limit: Long = PLAYLIST_PAGE_SIZE,
    ): PlaylistSongPage

    suspend fun likedSongIds(likedPlaylistId: String): Set<Long>

    suspend fun libraryMembership(): Set<String>

    suspend fun follow(uuid: String)

    suspend fun unfollow(uuid: String)

    suspend fun like(
        likedPlaylistId: String,
        songId: Long,
    )

    suspend fun unlike(
        likedPlaylistId: String,
        songId: Long,
    )

    fun artworkUrl(path: String?): String?

    suspend fun updatePlaylist(
        uuid: String,
        name: String,
        description: String,
        isPublic: Boolean,
        year: Int?,
    ): Unit = throw UnsupportedOperationException("updatePlaylist is not supported")

    suspend fun addSong(
        playlistUuid: String,
        songId: Long,
    ): Unit = throw UnsupportedOperationException("addSong is not supported")

    suspend fun removeSong(
        playlistUuid: String,
        songId: Long,
    ): Unit = throw UnsupportedOperationException("removeSong is not supported")

    suspend fun createPlaylist(
        name: String,
        description: String,
        isPublic: Boolean,
    ): String = throw UnsupportedOperationException("createPlaylist is not supported")

    suspend fun editablePlaylists(): List<FavoritePlaylist> = emptyList()

    fun cachedPlaylist(uuid: String): FavoritePlaylist? = null

    suspend fun cachedSongs(
        uuid: String,
        limit: Long = PLAYLIST_PAGE_SIZE,
    ): PlaylistSongPage? = null
}

const val PLAYLIST_PAGE_SIZE = 100L
const val LIKED_MEMBERSHIP_PAGE_SIZE = 10_000L

class PlaylistSessionState {
    private val mutableLibraryVersion = MutableStateFlow(0L)
    val libraryVersion: StateFlow<Long> = mutableLibraryVersion.asStateFlow()

    private val mutableLikedVersion = MutableStateFlow(0L)
    val likedVersion: StateFlow<Long> = mutableLikedVersion.asStateFlow()

    fun invalidateLibrary() {
        mutableLibraryVersion.value++
    }

    fun invalidateLiked() {
        mutableLikedVersion.value++
    }

    fun clear() {
        mutableLibraryVersion.value = 0
        mutableLikedVersion.value = 0
    }
}

data class PlaylistPlayerSelection(
    val sourceId: String,
    val orderedTracks: List<FavoriteSong>,
    val selectedEntry: FavoriteSong,
    val selectedIndex: Int,
    val remainingPages: Boolean,
    val fallbackCoverPath: String?,
)
