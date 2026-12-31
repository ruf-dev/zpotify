package ru.zpotify.feature.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun DownloadsRoute(
    onHome: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    modifier: Modifier = Modifier,
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DownloadsScreen(
        state = state,
        onBack = onBack,
        onPlayOrToggle = viewModel::playOrToggle,
        onRemove = viewModel::remove,
        onHome = onHome,
        onSearch = onSearch,
        onLogout = onLogout,
        loggingOut = loggingOut,
        modifier = modifier,
        onDownloads = onDownloads,
        bottomAccessory = bottomAccessory,
    )
}
