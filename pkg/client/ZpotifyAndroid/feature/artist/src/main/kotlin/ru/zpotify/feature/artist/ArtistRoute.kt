package ru.zpotify.feature.artist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.PlaybackUiState

@Composable
fun ArtistRoute(
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    playbackController: PlaybackController? = null,
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playbackState =
        if (playbackController != null) {
            playbackController.state.collectAsStateWithLifecycle().value
        } else {
            PlaybackUiState()
        }
    val features = state.page?.features.orEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        ArtistScreen(
            state = state,
            playbackState = playbackState,
            artworkUrl = viewModel::artworkUrl,
            onBack = onBack,
            onAlbum = onAlbum,
            onPlayFeature = { index ->
                playbackController?.selectTrack(
                    sourceId = "artist-features-${state.page?.artist?.uuid.orEmpty()}",
                    tracks = features,
                    index = index,
                    fallbackCoverPath = state.page?.artist?.avatarPath,
                )
            },
            onToggleLike = viewModel::toggleLike,
            onOpenEdit = viewModel::openEdit,
            onDismissEdit = viewModel::dismissEdit,
            onEditNameChange = viewModel::onEditNameChange,
            onSaveEdit = viewModel::saveEdit,
            onRetry = viewModel::retry,
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
        ) {
            bottomAccessory()
        }
    }
}
