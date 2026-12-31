package ru.zpotify

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.ArtistRepository
import ru.zpotify.core.data.CacheSettingsStore
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoritesRepository
import ru.zpotify.core.data.FavoritesUser
import ru.zpotify.core.data.HomeSectionOrder
import ru.zpotify.core.data.PlaylistCacheController
import ru.zpotify.core.data.PlaylistRepository
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.ServerConfigStore
import javax.inject.Inject

data class DrawerUiState(
    val loading: Boolean = true,
    val playlists: List<FavoritePlaylist> = emptyList(),
    val artists: List<FavoriteArtist> = emptyList(),
    val error: Boolean = false,
    val creating: Boolean = false,
    val createError: Boolean = false,
    val createdPlaylistUuid: String? = null,
)

@HiltViewModel
class LibraryDrawerViewModel
    @Inject
    constructor(
        private val favorites: FavoritesRepository,
        private val playlists: PlaylistRepository,
        private val sessionState: PlaylistSessionState,
        private val artistRepository: ArtistRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(DrawerUiState())
        val state: StateFlow<DrawerUiState> = mutableState.asStateFlow()

        init {
            refresh()
            viewModelScope.launch {
                sessionState.libraryVersion.drop(1).collect { refresh() }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun refresh() {
            viewModelScope.launch {
                mutableState.update { it.copy(loading = it.playlists.isEmpty(), error = false) }
                try {
                    val items = favorites.playlists().filter { it.artists.isEmpty() }
                    val artists =
                        runCatching {
                            artistRepository.listLikedArtists(
                                DRAWER_ARTISTS_LIMIT,
                            )
                        }.getOrDefault(emptyList())
                    mutableState.update {
                        it.copy(
                            loading = false,
                            playlists = items,
                            artists = artists,
                            error = false,
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(loading = false, error = it.playlists.isEmpty()) }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun createPlaylist(
            name: String,
            description: String,
            isPublic: Boolean,
        ) {
            val trimmed = name.trim()
            if (trimmed.isEmpty() || mutableState.value.creating) return
            mutableState.update { it.copy(creating = true, createError = false) }
            viewModelScope.launch {
                try {
                    val uuid = playlists.createPlaylist(trimmed, description, isPublic)
                    sessionState.invalidateLibrary()
                    mutableState.update { it.copy(creating = false, createdPlaylistUuid = uuid) }
                    refresh()
                } catch (error: CancellationException) {
                    mutableState.update { it.copy(creating = false) }
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(creating = false, createError = true) }
                }
            }
        }

        fun artworkUrl(path: String?): String? = favorites.artworkUrl(path)

        fun consumeCreatedPlaylist() {
            mutableState.update { it.copy(createdPlaylistUuid = null) }
        }
    }

data class SettingsUiState(
    val maxCachedCollections: Int = 30,
    val cachedCount: Int = 0,
    val clearing: Boolean = false,
    val serverOrigin: String = "",
    val user: FavoritesUser? = null,
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val cacheSettings: CacheSettingsStore,
        private val cacheController: PlaylistCacheController,
        serverConfigStore: ServerConfigStore,
        playlists: PlaylistRepository,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val clearingState = MutableStateFlow(false)
        private val userState = MutableStateFlow<FavoritesUser?>(null)
        val state: StateFlow<SettingsUiState> =
            combine(
                cacheSettings.maxCachedCollections,
                cacheController.cachedCount,
                clearingState,
                serverConfigStore.config,
                userState,
            ) { max, count, clearing, server, user ->
                SettingsUiState(
                    maxCachedCollections = max,
                    cachedCount = count,
                    clearing = clearing,
                    serverOrigin = server.origin(),
                    user = user,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = SettingsUiState(),
            )

        init {
            viewModelScope.launch {
                userState.value = runCatching { playlists.user() }.getOrNull()
            }
        }

        fun resetHomeOrder() {
            HomeSectionOrder.reset(context.getSharedPreferences(HomeSectionOrder.PREFS_NAME, Context.MODE_PRIVATE))
        }

        fun setMaxCached(value: Int) {
            cacheSettings.setMaxCachedCollections(value)
            viewModelScope.launch { cacheController.pruneToLimit() }
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun clearCache() {
            if (clearingState.value) return
            viewModelScope.launch {
                clearingState.value = true
                try {
                    cacheController.clearCache()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                } finally {
                    clearingState.value = false
                }
            }
        }
    }

private const val DRAWER_ARTISTS_LIMIT = 50
