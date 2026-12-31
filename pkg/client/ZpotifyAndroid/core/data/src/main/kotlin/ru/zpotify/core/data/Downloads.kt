package ru.zpotify.core.data

import kotlinx.coroutines.flow.StateFlow

data class DownloadedSong(
    val song: FavoriteSong,
    val localFilePath: String,
    val localCoverPath: String? = null,
    val sourcePlaylistName: String? = null,
    val downloadedAtEpochMs: Long = System.currentTimeMillis(),
)

interface DownloadRepository {
    val downloads: StateFlow<List<DownloadedSong>>
    val activeSongIds: StateFlow<Set<Long>>

    fun localFileFor(songId: Long): String?

    fun localCoverFor(songId: Long): String?

    suspend fun download(
        song: FavoriteSong,
        sourcePlaylistName: String? = null,
    )

    suspend fun remove(songId: Long)
}
