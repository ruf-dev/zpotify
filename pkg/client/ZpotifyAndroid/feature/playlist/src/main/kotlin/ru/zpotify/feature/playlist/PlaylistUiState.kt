package ru.zpotify.feature.playlist

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.PlaylistPlayerSelection

const val PLAYLIST_UUID_ARGUMENT = "playlistUuid"
const val TRACK_ID_ARGUMENT = "trackId"

enum class PlaylistMetadataStatus {
    Loading,
    Content,
    NotFound,
    Error,
}

enum class PlaylistSongsStatus {
    Loading,
    Content,
    Error,
}

enum class LikedMembershipStatus {
    Loading,
    Known,
    Error,
}

data class PlaylistUiState(
    val metadata: FavoritePlaylist? = null,
    val metadataStatus: PlaylistMetadataStatus = PlaylistMetadataStatus.Loading,
    val songs: List<FavoriteSong> = emptyList(),
    val songsStatus: PlaylistSongsStatus = PlaylistSongsStatus.Loading,
    val total: Long? = null,
    val nextOffset: Long = 0,
    val appendLoading: Boolean = false,
    val appendError: Boolean = false,
    val isListEnded: Boolean = false,
    val allTracksLoaded: Boolean = false,
    val user: FavoritesUser? = null,
    val membershipStatus: LikedMembershipStatus = LikedMembershipStatus.Loading,
    val likedSongIds: Set<Long> = emptySet(),
    val legacyLibraryIds: Set<String>? = null,
    val saveOverride: Boolean? = null,
    val savePending: Boolean = false,
    val saveError: Boolean = false,
    val pendingLikeIds: Set<Long> = emptySet(),
    val likeErrorIds: Set<Long> = emptySet(),
    val downloadedIds: Set<Long> = emptySet(),
    val activeDownloadIds: Set<Long> = emptySet(),
    val downloadError: Boolean = false,
    val currentPlayingSongId: Long? = null,
    val isPlaybackActive: Boolean = false,
    val managementPending: Boolean = false,
    val managementError: Boolean = false,
    val managementSuccessTick: Int = 0,
    val addingSongIds: Set<Long> = emptySet(),
    val pendingRemoveIds: Set<Long> = emptySet(),
    val addCandidates: List<FavoriteSong> = emptyList(),
    val addCandidatesLoading: Boolean = false,
    val addCandidatesError: Boolean = false,
    val pickerPlaylists: List<FavoritePlaylist> = emptyList(),
    val pickerLoading: Boolean = false,
    val pickerError: Boolean = false,
    val actionNotice: String? = null,
    val actionError: Boolean = false,
    val selectedAddIds: Set<Long> = emptySet(),
    val batchAddingTracks: Boolean = false,
    val downloadAllPending: Boolean = false,
    val reorderPending: Boolean = false,
    val reorderEnabled: Boolean = false,
    val artistSuggestions: List<FavoriteArtist> = emptyList(),
    val artistSuggestionsLoading: Boolean = false,
    val feedbackMessageRes: Int? = null,
    val sendingTelegramIds: Set<Long> = emptySet(),
    val artistAvatarPaths: Map<String, String> = emptyMap(),
)

internal val PlaylistUiState.isSaved: Boolean
    get() {
        saveOverride?.let { return it }
        metadata?.isSaved?.let { return it }
        val uuid = metadata?.uuid ?: return false
        return legacyLibraryIds?.contains(uuid) == true
    }

internal val PlaylistUiState.saveVisible: Boolean
    get() {
        val playlist = metadata ?: return false
        if (isSaved) return true
        if (!playlist.isPublic) return false
        val owned =
            playlist.canEdit == true &&
                !playlist.ownerUsername.isNullOrBlank() &&
                playlist.ownerUsername == user?.username
        return !owned
    }

internal val PlaylistUiState.totalTracks: Long?
    get() = total ?: metadata?.songCount?.toLong() ?: if (allTracksLoaded) songs.size.toLong() else null

internal val PlaylistUiState.totalMinutes: Long?
    get() = if (allTracksLoaded) songs.sumOf { it.durationSec.coerceAtLeast(0).toLong() } / SECONDS_PER_MINUTE else null

internal val PlaylistUiState.hasMorePages: Boolean
    get() = songsStatus == PlaylistSongsStatus.Content && !isListEnded

internal fun PlaylistUiState.playerSelection(songId: Long): PlaylistPlayerSelection? {
    val playlist = metadata ?: return null
    val index = songs.indexOfFirst { it.id == songId }
    if (index < 0) return null
    return PlaylistPlayerSelection(
        sourceId = playlist.uuid,
        orderedTracks = songs,
        selectedEntry = songs[index],
        selectedIndex = index,
        remainingPages = hasMorePages,
        fallbackCoverPath = playlist.coverPath,
    )
}

internal fun Throwable.isPlaylistNotFound(): Boolean =
    when (this) {
        is StatusException -> status.code == Status.Code.NOT_FOUND
        is StatusRuntimeException -> status.code == Status.Code.NOT_FOUND
        else -> false
    }

private const val SECONDS_PER_MINUTE = 60

internal val PlaylistUiState.canManagePlaylist: Boolean
    get() = metadata?.canEdit == true
