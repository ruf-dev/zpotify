@file:Suppress("MagicNumber")

package ru.zpotify.feature.artist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.ArtistPageData
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.uuidToSeed

@Composable
fun ArtistScreen(
    state: ArtistUiState,
    playbackState: PlaybackUiState,
    artworkUrl: (String?) -> String?,
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    onPlayFeature: (Int) -> Unit,
    onToggleLike: () -> Unit,
    onOpenEdit: () -> Unit,
    onDismissEdit: () -> Unit,
    onEditNameChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true }
                .testTag("artistScreen"),
    ) {
        when {
            state.loading && state.page == null -> {
                ArtistLoadingSkeleton()
            }

            state.error || state.page == null -> {
                ArtistErrorContent(onRetry)
            }

            else -> {
                ArtistContent(
                    page = state.page,
                    playbackState = playbackState,
                    artworkUrl = artworkUrl,
                    onAlbum = onAlbum,
                    onPlayFeature = onPlayFeature,
                    onToggleLike = onToggleLike,
                    onOpenEdit = onOpenEdit,
                    likeInFlight = state.likeInFlight,
                )
            }
        }
        ArtistBackOverlay(onBack)
    }

    if (state.editVisible) {
        AlertDialog(
            onDismissRequest = onDismissEdit,
            containerColor = BrandColors.ColorBgSecondary,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.artist_edit_title), color = BrandColors.ColorFgPrimary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = state.editName,
                        onValueChange = onEditNameChange,
                        label = { Text(stringResource(R.string.artist_name_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        enabled = !state.editSaving,
                        modifier = Modifier.fillMaxWidth().testTag("artistEditNameField"),
                    )
                    if (state.editError) {
                        Text(
                            text = stringResource(R.string.artist_load_error),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = BrandSpacing.Space2),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onSaveEdit,
                    enabled = state.editName.isNotBlank() && !state.editSaving,
                    modifier = Modifier.testTag("artistEditSave"),
                ) {
                    if (state.editSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.artist_save), color = BrandColors.ColorFgAccent)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissEdit, enabled = !state.editSaving) {
                    Text(stringResource(R.string.artist_cancel), color = BrandColors.ColorFgSecondary)
                }
            },
        )
    }
}

@Composable
private fun ArtistContent(
    page: ArtistPageData,
    playbackState: PlaybackUiState,
    artworkUrl: (String?) -> String?,
    onAlbum: (String) -> Unit,
    onPlayFeature: (Int) -> Unit,
    onToggleLike: () -> Unit,
    onOpenEdit: () -> Unit,
    likeInFlight: Boolean,
) {
    val artist = page.artist
    val bannerHeight = (LocalConfiguration.current.screenWidthDp.dp * 5f / 16f).coerceAtLeast(112.dp)
    val avatarSize = 96.dp

    LazyColumn(modifier = Modifier.fillMaxSize().testTag("artistContent")) {
        item(key = "hero") {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth().height(bannerHeight)) {
                        CoverWithFallback(
                            coverUrl = artworkUrl(artist.backgroundCoverPath ?: artist.avatarPath),
                            seed = uuidToSeed(artist.uuid),
                            name = artist.name,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.45f to Color.Transparent,
                                            1f to BrandColors.ColorBgBase,
                                        ),
                                    ),
                        )
                    }
                    Spacer(modifier = Modifier.height(avatarSize / 2))
                    Column(modifier = Modifier.padding(horizontal = BrandSpacing.Space4)) {
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = BrandColors.ColorFgPrimary,
                            modifier = Modifier.testTag("artistName"),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                            modifier = Modifier.padding(top = BrandSpacing.Space2),
                        ) {
                            IconButton(
                                onClick = onToggleLike,
                                enabled = !likeInFlight,
                                modifier = Modifier.testTag("artistLike"),
                            ) {
                                Icon(
                                    imageVector =
                                        if (artist.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription =
                                        stringResource(
                                            if (artist.liked) R.string.artist_unlike else R.string.artist_like,
                                        ),
                                    tint =
                                        if (artist.liked) {
                                            BrandColors.ColorFgAccent
                                        } else {
                                            BrandColors.ColorFgSecondary
                                        },
                                )
                            }
                            if (artist.canEdit) {
                                IconButton(onClick = onOpenEdit, modifier = Modifier.testTag("artistEdit")) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = stringResource(R.string.artist_edit),
                                        tint = BrandColors.ColorFgSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .padding(start = BrandSpacing.Space4, top = bannerHeight - avatarSize / 2)
                            .size(avatarSize)
                            .clip(CircleShape)
                            .background(BrandColors.ColorBgBase)
                            .padding(4.dp),
                ) {
                    CoverWithFallback(
                        coverUrl = artworkUrl(artist.avatarPath),
                        seed = uuidToSeed(artist.uuid),
                        name = artist.name,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .testTag("artistAvatar"),
                    )
                }
            }
        }

        if (page.albums.isNotEmpty()) {
            item(key = "albums_header") { SectionTitle(stringResource(R.string.artist_albums)) }
            item(key = "albums_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = BrandSpacing.Space4),
                    horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space3),
                ) {
                    items(page.albums, key = { "album-${it.uuid}" }) { item ->
                        ReleaseCard(
                            item = item,
                            coverUrl = artworkUrl(item.coverPath),
                            artistSubtitle = item.artists.joinToString(", ") { it.name },
                            onClick = { onAlbum(item.uuid) },
                            tag = "artistAlbum-${item.uuid}",
                        )
                    }
                }
            }
        }

        if (page.singles.isNotEmpty()) {
            item(key = "singles_header") { SectionTitle(stringResource(R.string.artist_singles)) }
            item(key = "singles_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = BrandSpacing.Space4),
                    horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space3),
                ) {
                    items(page.singles, key = { "single-${it.uuid}" }) { item ->
                        ReleaseCard(
                            item = item,
                            coverUrl = artworkUrl(item.coverPath),
                            artistSubtitle = item.artists.joinToString(", ") { it.name },
                            onClick = { onAlbum(item.uuid) },
                            tag = "artistSingle-${item.uuid}",
                        )
                    }
                }
            }
        }

        if (page.features.isNotEmpty()) {
            item(key = "features_header") { SectionTitle(stringResource(R.string.artist_features)) }
            itemsIndexed(page.features, key = { _, item -> "feature-${item.id}" }) { index, song ->
                FeatureRow(
                    song = song,
                    coverUrl = artworkUrl(song.coverPath),
                    isCurrent = playbackState.currentSong?.id == song.id,
                    isPlaying = playbackState.currentSong?.id == song.id && playbackState.isPlaying,
                    onClick = { onPlayFeature(index) },
                )
            }
        }

        if (page.albums.isEmpty() && page.singles.isEmpty() && page.features.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.artist_empty),
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(BrandSpacing.Space4).testTag("artistEmpty"),
                )
            }
        }
        item(key = "bottom_space") { Spacer(modifier = Modifier.height(96.dp)) }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = BrandColors.ColorFgPrimary,
        modifier = Modifier.padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space3),
    )
}

@Composable
private fun ReleaseCard(
    item: FavoritePlaylist,
    coverUrl: String?,
    artistSubtitle: String,
    onClick: () -> Unit,
    tag: String,
) {
    Column(
        modifier =
            Modifier
                .width(152.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrandColors.ColorBgCard)
                .clickable(onClick = onClick)
                .padding(8.dp)
                .testTag(tag),
    ) {
        CoverWithFallback(
            coverUrl = coverUrl,
            seed = uuidToSeed(item.uuid),
            collectionUuid = item.uuid,
            name = item.name,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp)),
        )
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = BrandColors.ColorFgPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (artistSubtitle.isNotBlank()) {
            Text(
                text = artistSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = BrandColors.ColorFgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun FeatureRow(
    song: FavoriteSong,
    coverUrl: String?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                .testTag("artistFeature-${song.id}"),
    ) {
        Box {
            CoverWithFallback(
                coverUrl = coverUrl,
                seed = song.id.hashCode(),
                name = song.title,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
            )
            if (isCurrent) {
                Box(
                    modifier =
                        Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = BrandColors.ColorFgPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = BrandSpacing.Space3)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) BrandColors.ColorFgAccent else BrandColors.ColorFgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artists.joinToString(", ") { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = BrandColors.ColorFgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatDuration(song.durationSec),
            style = MaterialTheme.typography.bodySmall,
            color = BrandColors.ColorFgTertiary,
            modifier = Modifier.padding(start = BrandSpacing.Space2),
        )
    }
}

internal fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "0:00"
    val minutes = seconds / 60
    val secs = seconds % 60
    return "$minutes:${secs.toString().padStart(2, '0')}"
}

@Composable
private fun ArtistBackOverlay(onBack: () -> Unit) {
    Box(
        modifier =
            Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(BrandColors.ColorBgBase.copy(alpha = 0.72f))
                .clickable(onClick = onBack)
                .testTag("artistBack"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.artist_back),
            tint = BrandColors.ColorFgPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ArtistLoadingSkeleton() {
    Column(modifier = Modifier.fillMaxSize().testTag("artistLoading")) {
        ShimmerBlock(modifier = Modifier.fillMaxWidth().height(140.dp))
        Row(modifier = Modifier.padding(BrandSpacing.Space4)) {
            ShimmerBlock(modifier = Modifier.size(88.dp).clip(CircleShape))
            Spacer(modifier = Modifier.width(BrandSpacing.Space3))
            ShimmerBlock(modifier = Modifier.width(180.dp).height(28.dp).align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun ArtistErrorContent(onRetry: () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(BrandSpacing.Space4)
                .testTag("artistError"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.artist_load_error),
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onRetry, modifier = Modifier.padding(top = BrandSpacing.Space3).testTag("artistRetry")) {
            Text(stringResource(R.string.artist_retry))
        }
    }
}
