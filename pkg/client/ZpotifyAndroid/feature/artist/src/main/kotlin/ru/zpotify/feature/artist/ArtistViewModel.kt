package ru.zpotify.feature.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.ArtistRepository
import javax.inject.Inject

data class ArtistUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val page: ArtistPageData? = null,
    val likeInFlight: Boolean = false,
    val editVisible: Boolean = false,
    val editName: String = "",
    val editSaving: Boolean = false,
    val editError: Boolean = false,
)

@HiltViewModel
class ArtistViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val artists: ArtistRepository,
    ) : ViewModel() {
        private val artistUuid: String =
            checkNotNull(savedStateHandle.get<String>(ARTIST_UUID_ARGUMENT)) { "artistUuid required" }

        private val mutableState = MutableStateFlow(ArtistUiState())
        val state: StateFlow<ArtistUiState> = mutableState.asStateFlow()

        init {
            load()
        }

        fun retry() = load()

        private fun load() {
            mutableState.update { it.copy(loading = it.page == null, error = false) }
            viewModelScope.launch {
                try {
                    val page = artists.page(artistUuid)
                    mutableState.update { it.copy(loading = false, error = false, page = page) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(loading = false, error = it.page == null) }
                }
            }
        }

        fun toggleLike() {
            val page = mutableState.value.page ?: return
            if (mutableState.value.likeInFlight) return
            val target = !page.artist.liked
            mutableState.update {
                it.copy(
                    likeInFlight = true,
                    page = page.copy(artist = page.artist.copy(liked = target)),
                )
            }
            viewModelScope.launch {
                try {
                    artists.setLiked(artistUuid, target)
                    mutableState.update { it.copy(likeInFlight = false) }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { current ->
                        val latest = current.page ?: return@update current.copy(likeInFlight = false)
                        current.copy(
                            likeInFlight = false,
                            page = latest.copy(artist = latest.artist.copy(liked = page.artist.liked)),
                        )
                    }
                }
            }
        }

        fun openEdit() {
            val page = mutableState.value.page ?: return
            mutableState.update { it.copy(editVisible = true, editName = page.artist.name, editError = false) }
        }

        fun dismissEdit() {
            if (!mutableState.value.editSaving) mutableState.update { it.copy(editVisible = false) }
        }

        fun onEditNameChange(value: String) {
            mutableState.update { it.copy(editName = value, editError = false) }
        }

        fun saveEdit() {
            val name = mutableState.value.editName.trim()
            if (name.isEmpty() || mutableState.value.editSaving) return
            mutableState.update { it.copy(editSaving = true, editError = false) }
            viewModelScope.launch {
                try {
                    val update = artists.updateArtist(artistUuid, name)
                    mutableState.update { current ->
                        val page = current.page
                        current.copy(
                            editSaving = false,
                            editVisible = false,
                            page =
                                page?.copy(
                                    artist =
                                        page.artist.copy(
                                            name = name,
                                            avatarPath = update.avatarPath ?: page.artist.avatarPath,
                                            backgroundCoverPath =
                                                update.backgroundCoverPath ?: page.artist.backgroundCoverPath,
                                        ),
                                ),
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(editSaving = false, editError = true) }
                }
            }
        }

        fun artworkUrl(path: String?): String? = artists.artworkUrl(path)
    }

const val ARTIST_UUID_ARGUMENT = "artistUuid"
