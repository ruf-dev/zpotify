package ru.zpotify.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.zpotify.core.data.CrossPlayController
import ru.zpotify.core.data.CrossPlayStreamUi
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.core.data.PlaybackController
import javax.inject.Inject

@HiltViewModel
class CrossPlayViewModel
    @Inject
    constructor(
        private val controller: CrossPlayController,
        playback: PlaybackController,
    ) : ViewModel() {
        val state: StateFlow<CrossPlayUiState> =
            combine(controller.state, playback.state) { crossPlay, local ->
                if (!crossPlay.enabled) {
                    crossPlay
                } else {
                    crossPlay.copy(
                        streams =
                            crossPlay.streams.map { stream ->
                                if (stream.isThisDevice && stream.fileId == local.currentSong?.fileId) {
                                    stream.copy(
                                        trackTitle = local.currentSong?.title ?: stream.trackTitle,
                                        durationMs = local.durationMs,
                                        positionMs = local.positionMs,
                                        isPlaying = local.isPlaying,
                                    )
                                } else {
                                    stream
                                }
                            },
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, controller.state.value)

        fun refresh() = controller.refresh()

        fun playPause(stream: CrossPlayStreamUi) = controller.playPause(stream)

        fun next(stream: CrossPlayStreamUi) = controller.next(stream)

        fun previous(stream: CrossPlayStreamUi) = controller.previous(stream)

        fun seek(
            stream: CrossPlayStreamUi,
            positionMs: Long,
        ) = controller.seek(stream, positionMs)

        fun playOnThisDevice(stream: CrossPlayStreamUi) = controller.playOnThisDevice(stream)

        fun dismissError() = controller.clearError()
    }
