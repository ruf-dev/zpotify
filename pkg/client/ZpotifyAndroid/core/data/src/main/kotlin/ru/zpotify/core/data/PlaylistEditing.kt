package ru.zpotify.core.data

interface PlaylistEditingRepository {
    suspend fun changeSongsOrder(
        playlistUuid: String,
        songIds: List<Long>,
    ): Unit = throw UnsupportedOperationException("changeSongsOrder is not supported")

    suspend fun addSongs(
        playlistUuid: String,
        songIds: List<Long>,
    ): Unit = throw UnsupportedOperationException("addSongs is not supported")

    suspend fun updateSong(
        songId: Long,
        title: String,
        artistUuids: List<String>,
    ): Unit = throw UnsupportedOperationException("updateSong is not supported")

    suspend fun sendSongToTelegram(songId: Long): Unit =
        throw UnsupportedOperationException("sendSongToTelegram is not supported")

    suspend fun searchArtists(
        query: String,
        limit: Int = 20,
    ): List<FavoriteArtist> = emptyList()

    @Suppress("LongParameterList")
    suspend fun updatePlaylistMetadata(
        uuid: String,
        name: String,
        description: String,
        isPublic: Boolean,
        year: Int?,
        artistUuids: List<String> = emptyList(),
    ): Unit = throw UnsupportedOperationException("updatePlaylistMetadata is not supported")
}
