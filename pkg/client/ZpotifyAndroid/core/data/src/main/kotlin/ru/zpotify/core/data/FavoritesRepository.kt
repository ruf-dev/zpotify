package ru.zpotify.core.data

data class FavoritesUser(
    val username: String,
    val pictureUrl: String?,
    val likedPlaylistId: String,
)

data class FavoriteArtist(
    val uuid: String,
    val name: String,
    val avatarPath: String? = null,
)

data class FavoriteSong(
    val id: Long,
    val title: String,
    val artists: List<FavoriteArtist>,
    val durationSec: Int,
    val filePath: String,
    val fileId: Long,
    val coverPath: String?,
)

data class FavoriteTrackPreview(
    val title: String,
    val artist: String,
)

data class FavoriteTag(
    val kind: Int,
    val value: String,
    val versionKind: Int? = null,
    val parentPlaylistUuid: String? = null,
)

data class FavoritePlaylist(
    val uuid: String,
    val name: String,
    val artists: List<FavoriteArtist>,
    val description: String?,
    val songCount: Int?,
    val coverPath: String?,
    val year: Int?,
    val kind: Int,
    val previews: List<FavoriteTrackPreview> = emptyList(),
    val previewError: Boolean = false,
    val isPublic: Boolean = true,
    val tags: List<FavoriteTag> = emptyList(),
    val canEdit: Boolean? = null,
    val isSaved: Boolean? = null,
    val ownerUsername: String? = null,
)

interface FavoritesRepository {
    suspend fun user(): FavoritesUser

    suspend fun songs(playlistId: String): List<FavoriteSong>

    suspend fun playlists(): List<FavoritePlaylist>

    suspend fun unlike(
        playlistId: String,
        songId: Long,
    )

    fun artworkUrl(path: String?): String?
}
