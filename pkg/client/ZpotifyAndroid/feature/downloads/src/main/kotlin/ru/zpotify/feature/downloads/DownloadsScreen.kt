package ru.zpotify.feature.downloads

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.zpotify.core.data.DownloadedSong
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.ZpotifyTheme
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.uuidToSeed
import java.io.File

private object DownloadsSizes {
    val TouchTarget = 48.dp
    val Cover = 56.dp
    val IndicatorIcon = 24.dp
    val Zero = 0.dp
}

@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    onBack: () -> Unit,
    onPlayOrToggle: (DownloadedSong) -> Unit,
    onRemove: (Long) -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    modifier: Modifier = Modifier,
    onDownloads: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
) {
    var pendingRemoval by remember { mutableStateOf<DownloadedSong?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val removedMessage = stringResource(R.string.removed_from_downloads)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true }
                .testTag("downloadsScreen"),
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DownloadsHeader(onBack = onBack)
                if (state.downloads.isEmpty()) {
                    DownloadsEmptyState()
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("downloadsList"),
                        contentPadding =
                            PaddingValues(
                                horizontal = BrandSpacing.Space4,
                                vertical = BrandSpacing.SpaceSm,
                            ),
                        verticalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceXs),
                    ) {
                        items(
                            items = state.downloads,
                            key = { it.song.id },
                            contentType = { "download" },
                        ) { item ->
                            DownloadedSongRow(
                                item = item,
                                isCurrent = item.song.id == state.currentSongId,
                                isPlaying = item.song.id == state.currentSongId && state.isPlaying,
                                onPlay = { onPlayOrToggle(item) },
                                onRemove = { pendingRemoval = item },
                            )
                        }
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = BrandColors.ColorBgAccent,
                    contentColor = BrandColors.ColorFgPrimary,
                    actionColor = BrandColors.ColorFgAccent,
                )
            }
        }
        bottomAccessory()
        SessionBottomBar(
            user = state.user,
            userLoading = state.userLoading,
            onLogout = onLogout,
            loggingOut = loggingOut,
            onHome = onHome,
            onSearch = onSearch,
            onDownloads = onDownloads,
        )
    }

    pendingRemoval?.let { item ->
        RemoveDownloadDialog(
            item = item,
            onConfirm = {
                pendingRemoval = null
                onRemove(item.song.id)
                scope.launch { snackbarHostState.showSnackbar(removedMessage) }
            },
            onDismiss = { pendingRemoval = null },
        )
    }
}

@Composable
private fun DownloadsHeader(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = BrandSpacing.SpaceSm, end = BrandSpacing.Space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier =
                    Modifier
                        .padding(start = BrandSpacing.Space2)
                        .size(DownloadsSizes.TouchTarget)
                        .testTag("downloadsBack"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = BrandColors.ColorFgPrimary,
                )
            }
            Text(
                text = stringResource(R.string.downloads_title),
                style = MaterialTheme.typography.headlineMedium,
                color = BrandColors.ColorFgPrimary,
                modifier = Modifier.padding(start = BrandSpacing.Space2),
            )
        }
        Text(
            text = stringResource(R.string.downloads_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = BrandColors.ColorFgSecondary,
            modifier =
                Modifier.padding(
                    horizontal = BrandSpacing.Space4,
                    vertical = BrandSpacing.SpaceSm,
                ),
        )
    }
}

@Composable
private fun DownloadsEmptyState() {
    Text(
        text = stringResource(R.string.downloads_empty),
        style = MaterialTheme.typography.bodyLarge,
        color = BrandColors.ColorFgSecondary,
        modifier =
            Modifier.padding(
                horizontal = BrandSpacing.Space4,
                vertical = BrandSpacing.SpaceLg,
            ),
    )
}

@Composable
private fun DownloadedSongRow(
    item: DownloadedSong,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val background by animateColorAsState(
        targetValue = if (isCurrent) BrandColors.ColorAccentDim else Color.Transparent,
        animationSpec = motionSpec(reducedMotion, ZpotifyMotion.QUICK),
        label = "downloadRowBackground",
    )
    val localCoverModel =
        remember(item.localCoverPath) {
            item.localCoverPath
                ?.takeIf { it.isNotBlank() }
                ?.let { path -> Uri.fromFile(File(path)).toString() }
        }
    val artistNames = item.song.artists.joinToString(", ") { it.name }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("downloadRow-${item.song.id}")
                .clip(RoundedCornerShape(BrandShape.BorderRadiusMd))
                .background(background)
                .clickable(onClick = onPlay)
                .padding(
                    horizontal = BrandSpacing.SpaceMd,
                    vertical = BrandSpacing.SpaceSm,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
    ) {
        CoverWithFallback(
            coverUrl = localCoverModel,
            seed = uuidToSeed(item.song.id.toString()),
            name = item.song.title,
            modifier =
                Modifier
                    .size(DownloadsSizes.Cover)
                    .clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceXs),
        ) {
            Text(
                text = item.song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) BrandColors.ColorFgAccent else BrandColors.ColorFgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artistNames.isNotBlank()) {
                Text(
                    text = artistNames,
                    style = MaterialTheme.typography.bodySmall,
                    color = BrandColors.ColorFgSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.sourcePlaylistName?.takeIf { it.isNotBlank() }?.let { playlistName ->
                Text(
                    text = playlistName,
                    style = MaterialTheme.typography.labelSmall,
                    color = BrandColors.ColorFgTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = if (isCurrent && isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = if (isCurrent) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
            modifier = Modifier.size(DownloadsSizes.IndicatorIcon),
        )
        IconButton(
            onClick = onRemove,
            modifier =
                Modifier
                    .size(DownloadsSizes.TouchTarget)
                    .testTag("removeDownload-${item.song.id}"),
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.remove_song_content_description, item.song.title),
                tint = BrandColors.ColorFgSecondary,
            )
        }
    }
}

@Composable
private fun RemoveDownloadDialog(
    item: DownloadedSong,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.remove_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                color = BrandColors.ColorFgPrimary,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.remove_dialog_message, item.song.title),
                style = MaterialTheme.typography.bodyLarge,
                color = BrandColors.ColorFgSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = BrandColors.ColorError,
                        contentColor = BrandColors.ColorFgWhite,
                    ),
                modifier =
                    Modifier.sizeIn(
                        minWidth = DownloadsSizes.TouchTarget,
                        minHeight = DownloadsSizes.TouchTarget,
                    ),
            ) {
                Text(text = stringResource(R.string.remove_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier =
                    Modifier.sizeIn(
                        minWidth = DownloadsSizes.TouchTarget,
                        minHeight = DownloadsSizes.TouchTarget,
                    ),
            ) {
                Text(
                    text = stringResource(R.string.remove_dialog_cancel),
                    color = BrandColors.ColorFgSecondary,
                )
            }
        },
        containerColor = BrandColors.ColorBgSecondary,
        tonalElevation = DownloadsSizes.Zero,
        shape = RoundedCornerShape(BrandShape.BorderRadius),
    )
}

private fun previewSong(
    id: Long,
    title: String,
) = DownloadedSong(
    song =
        FavoriteSong(
            id = id,
            title = title,
            artists = listOf(FavoriteArtist(uuid = "artist-$id", name = "Offline Artist")),
            durationSec = 180,
            filePath = "tracks/$id.mp3",
            fileId = id,
            coverPath = null,
        ),
    localFilePath = "/data/downloads/$id.audio",
    localCoverPath = null,
    sourcePlaylistName = "Favorites",
    downloadedAtEpochMs = id * 1_000L,
)

@Preview(showBackground = true)
@Composable
fun DownloadsScreenPreview() {
    ZpotifyTheme(reducedMotion = true) {
        DownloadsScreen(
            state =
                DownloadsUiState(
                    downloads = listOf(previewSong(1L, "Night Drive"), previewSong(2L, "Offline Anthem")),
                    currentSongId = 1L,
                    isPlaying = true,
                    userLoading = false,
                ),
            onBack = {},
            onPlayOrToggle = {},
            onRemove = {},
            onHome = {},
            onSearch = {},
            onLogout = {},
            loggingOut = false,
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DownloadsEmptyPreview() {
    ZpotifyTheme(reducedMotion = true) {
        DownloadsScreen(
            state = DownloadsUiState(userLoading = false),
            onBack = {},
            onPlayOrToggle = {},
            onRemove = {},
            onHome = {},
            onSearch = {},
            onLogout = {},
            loggingOut = false,
        )
    }
}
