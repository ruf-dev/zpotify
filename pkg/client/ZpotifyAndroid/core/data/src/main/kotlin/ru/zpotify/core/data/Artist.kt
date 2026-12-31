package ru.zpotify.core.data

data class ArtistDetails(
    val uuid: String,
    val name: String,
    val liked: Boolean,
    val avatarPath: String?,
    val backgroundCoverPath: String?,
    val canEdit: Boolean,
)

data class ArtistPageData(
    val artist: ArtistDetails,
    val albums: List<FavoritePlaylist>,
    val singles: List<FavoritePlaylist>,
    val features: List<FavoriteSong>,
)

data class ArtistMediaUpdate(
    val avatarPath: String?,
    val backgroundCoverPath: String?,
)

interface ArtistRepository {
    suspend fun page(uuid: String): ArtistPageData

    suspend fun setLiked(
        uuid: String,
        liked: Boolean,
    )

    suspend fun updateArtist(
        uuid: String,
        name: String,
        avatarFileId: Long? = null,
        backgroundFileId: Long? = null,
    ): ArtistMediaUpdate

    suspend fun listLikedArtists(limit: Int = 50): List<FavoriteArtist>

    fun artworkUrl(path: String?): String?
}
