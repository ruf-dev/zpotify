@file:Suppress("ktlint:standard:max-line-length", "MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.sharedPlaylistCover
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography
import ru.zpotify.designsystem.uuidToSeed

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PlaylistHero(
    state: PlaylistUiState,
    isAlbum: Boolean,
    onPlayAll: () -> Unit,
    coverHeight: Dp,
    phaseProgress: Float,
    actions: PlaylistActions,
    artworkUrl: (String?) -> String?,
    onBack: () -> Unit,
    onRetryMetadata: () -> Unit,
    onToggleSave: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    var editOpen by rememberSaveable { mutableStateOf(false) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    if (editOpen && state.metadata != null) EditPlaylistDialog(state, actions, onDismiss = { editOpen = false })
    if (addOpen) AddTracksDialog(state, actions, onDismiss = { addOpen = false })
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = PlaylistSizes.HeroBottom),
        verticalArrangement = Arrangement.spacedBy(PlaylistSizes.HeroGap),
    ) {
        when {
            state.metadata != null -> {
                PlaylistHeroContent(
                    state,
                    isAlbum,
                    onPlayAll,
                    coverHeight,
                    phaseProgress,
                    artworkUrl,
                    onBack,
                    onToggleSave,
                    actions,
                    { editOpen = true },
                    { addOpen = true },
                    sharedTransitionScope,
                    animatedVisibilityScope,
                )
            }

            state.metadataStatus == PlaylistMetadataStatus.Loading -> {
                PlaylistBackButton(onBack)
                PlaylistHeroSkeleton(coverHeight)
            }

            else -> {
                PlaylistBackButton(onBack)
                PlaylistMetadataError(state.metadataStatus, onRetryMetadata, isAlbum)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
@Suppress("CyclomaticComplexMethod")
private fun PlaylistHeroContent(
    state: PlaylistUiState,
    isAlbum: Boolean,
    onPlayAll: () -> Unit,
    coverHeight: Dp,
    phaseProgress: Float,
    artworkUrl: (String?) -> String?,
    onBack: () -> Unit,
    onToggleSave: () -> Unit,
    actions: PlaylistActions,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val playlist = requireNotNull(state.metadata)
    val reducedMotion = LocalReducedMotion.current
    val textEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val controlsEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(playlist.uuid) {
        textEnter.snapTo(if (reducedMotion) 1f else 0f)
        controlsEnter.snapTo(if (reducedMotion) 1f else 0f)
        textEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS, delayMillis = 40))
        controlsEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS, delayMillis = 95))
    }
    Box(Modifier.fillMaxWidth().height(coverHeight)) {
        CoverWithFallback(
            coverUrl = artworkUrl(playlist.coverPath),
            seed = uuidToSeed(playlist.uuid),
            name = playlist.name,
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fadeStart = 0.78f - 0.43f * phaseProgress
                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    0f to Color.Black,
                                    fadeStart to Color.Black,
                                    1f to Color.Transparent,
                                ),
                            blendMode = BlendMode.DstIn,
                        )
                    }.clip(RoundedCornerShape(PlaylistSizes.CoverRadius))
                    .sharedPlaylistCover(playlist.uuid, sharedTransitionScope, animatedVisibilityScope)
                    .testTag("playlistCover"),
            avatarUrl = state.user?.pictureUrl?.takeIf { state.user.likedPlaylistId == playlist.uuid },
            avatarLabel = playlist.name,
            centerSquare = true,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, BrandColors.ColorBgBase.copy(alpha = 0.45f))),
            ),
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(68.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.48f), Color.Transparent),
                    ),
                ),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = PlaylistSizes.HeroHorizontal, vertical = BrandSpacing.Space2)
                    .graphicsLayer { translationY = 24.dp.toPx() * (1f - phaseProgress) },
            verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
                modifier =
                    Modifier.graphicsLayer {
                        alpha = textEnter.value
                        translationY = (1f - textEnter.value) * 26.dp.toPx()
                    },
            ) {
                Text(
                    text =
                        stringResource(
                            if (isAlbum) {
                                if (playlist.kind ==
                                    2
                                ) {
                                    R.string.single_type
                                } else {
                                    R.string.album_type
                                }
                            } else {
                                R.string.playlist_type
                            },
                        ),
                    color = BrandColors.ColorFgTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = PlaylistTypography.TypeLetterSpacing,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = playlist.name,
                        color = BrandColors.ColorFgPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!playlist.isPublic) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.private_playlist),
                            tint = BrandColors.ColorFgTertiary,
                            modifier =
                                Modifier
                                    .padding(start = BrandSpacing.Space2)
                                    .size(PlaylistSizes.SmallIcon),
                        )
                    }
                }
                Text(
                    text =
                        if (isAlbum) {
                            playlist.artists
                                .firstOrNull()
                                ?.name
                                .orEmpty()
                        } else {
                            stringResource(
                                R.string.playlist_author,
                                playlist.ownerUsername ?: stringResource(R.string.unknown),
                            )
                        },
                    color = BrandColors.ColorFgAccent,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                PlaylistMeta(state, isAlbum)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.graphicsLayer {
                        alpha = controlsEnter.value
                        translationY = (1f - controlsEnter.value) * 32.dp.toPx()
                    },
            ) {
                if (state.songs.any { it.filePath.isNotBlank() }) {
                    Button(onClick = onPlayAll, modifier = Modifier.heightIn(min = PlaylistSizes.TouchTarget)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(stringResource(R.string.play))
                    }
                }
                if (state.saveVisible) SaveButton(state, onToggleSave)
                if (state.canManagePlaylist || state.saveVisible) {
                    Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("playlistOverflow")) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription =
                                    stringResource(
                                        if (isAlbum) R.string.album_options else R.string.playlist_options,
                                    ),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = {
                                menuOpen = false
                            },
                            shape =
                                RoundedCornerShape(
                                    BrandShape.BorderRadiusMd,
                                ),
                            containerColor = BrandColors.ColorBgSecondary,
                        ) {
                            if (state.canManagePlaylist) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.edit_playlist)) }, onClick = {
                                    menuOpen =
                                        false
                                    ; onEdit()
                                }, modifier = Modifier.testTag("menuEditPlaylist"))
                                DropdownMenuItem(text = { Text(stringResource(R.string.add_tracks)) }, onClick = {
                                    menuOpen = false
                                    onAdd()
                                }, modifier = Modifier.testTag("menuAddTracks"))
                            }
                            if (state.saveVisible) {
                                DropdownMenuItem(text = {
                                    Text(
                                        stringResource(
                                            if (state.isSaved) R.string.unsave_playlist else R.string.save_playlist,
                                        ),
                                    )
                                }, onClick = {
                                    menuOpen =
                                        false
                                    ; actions.onToggleSave()
                                })
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopStart).padding(start = 32.dp, top = 32.dp)) { PlaylistBackButton(onBack) }
    }
    Column(
        modifier = Modifier.padding(horizontal = PlaylistSizes.HeroHorizontal),
        verticalArrangement = Arrangement.spacedBy(PlaylistSizes.HeroGap),
    ) {
        PlaylistTags(playlist)
        if (state.saveError) {
            Text(
                text = stringResource(R.string.save_error),
                color = BrandColors.ColorError,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("saveError"),
            )
        }
        PlaylistDescription(playlist)
    }
}

@Composable
private fun PlaylistMeta(
    state: PlaylistUiState,
    isAlbum: Boolean,
) {
    val parts = mutableListOf<String>()
    state.metadata?.year?.let { parts += it.toString() }
    state.totalTracks?.takeUnless { isAlbum && state.metadata?.kind == 2 }?.let { count ->
        parts += pluralStringResource(R.plurals.playlist_track_count, count.toInt(), count)
    }
    state.totalMinutes?.let { minutes ->
        parts += pluralStringResource(R.plurals.playlist_minutes, minutes.toInt(), minutes)
    }
    if (parts.isNotEmpty()) {
        Text(
            text = parts.joinToString(" · "),
            color = BrandColors.ColorFgDisabled,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaylistTags(playlist: FavoritePlaylist) {
    if (playlist.tags.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
        verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
    ) {
        playlist.tags.forEach { tag ->
            Text(
                text = tag.value,
                modifier =
                    Modifier
                        .border(
                            width = PlaylistSizes.Hairline,
                            color = BrandColors.ColorBorderLight,
                            shape = RoundedCornerShape(BrandShape.BorderRadiusPill),
                        ).background(BrandColors.ColorBgSecondary, RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .padding(
                            horizontal = PlaylistSizes.TagHorizontal,
                            vertical = PlaylistSizes.TagVertical,
                        ),
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SaveButton(
    state: PlaylistUiState,
    onToggleSave: () -> Unit,
) {
    val saved = state.isSaved
    IconButton(
        onClick = onToggleSave,
        enabled = !state.savePending,
        modifier = Modifier.size(PlaylistSizes.TouchTarget).testTag("playlistSave"),
    ) {
        if (state.savePending) {
            CircularProgressIndicator(
                modifier = Modifier.size(PlaylistSizes.Progress),
                color = BrandColors.ColorFgAccent,
            )
        } else {
            Icon(
                imageVector = if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = stringResource(if (saved) R.string.unsave_playlist else R.string.save_playlist),
                tint = if (saved) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
                modifier = Modifier.size(PlaylistSizes.ActionIcon),
            )
        }
    }
}

@Composable
private fun PlaylistDescription(playlist: FavoritePlaylist) {
    val description = playlist.description?.takeIf(String::isNotBlank) ?: return
    var expanded by rememberSaveable(playlist.uuid) { mutableStateOf(false) }
    val reducedMotion = LocalReducedMotion.current
    Column(
        modifier = Modifier.animateContentSize(motionSpec(reducedMotion, PlaylistMotion.DESCRIPTION_TRANSITION_MS)),
    ) {
        Text(
            text = stringResource(R.string.about),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = PlaylistTypography.LabelLetterSpacing,
        )
        Spacer(Modifier.height(BrandSpacing.Space2))
        Text(
            text = description,
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = PlaylistTypography.DescriptionLineHeight),
            maxLines = if (expanded) Int.MAX_VALUE else DESCRIPTION_COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(
            onClick = { expanded = !expanded },
            modifier =
                Modifier
                    .align(Alignment.Start)
                    .heightIn(min = PlaylistSizes.TouchTarget)
                    .testTag("descriptionToggle"),
        ) {
            Text(
                text = stringResource(if (expanded) R.string.show_less else R.string.read_more),
                color = BrandColors.ColorFgAccent,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PlaylistHeroSkeleton(coverHeight: Dp) {
    ShimmerBlock(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(coverHeight)
                .clip(RoundedCornerShape(PlaylistSizes.CoverRadius)),
    )
    Column(verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space2)) {
        ShimmerBlock(Modifier.fillMaxWidth(0.2f).height(BrandTypography.FontSizeXs.value.dp))
        ShimmerBlock(Modifier.fillMaxWidth(0.65f).height(BrandTypography.FontSize3xl.value.dp))
        ShimmerBlock(Modifier.fillMaxWidth(0.4f).height(BrandTypography.FontSizeMd.value.dp))
        ShimmerBlock(Modifier.fillMaxWidth(0.5f).height(BrandTypography.FontSizeSm.value.dp))
    }
    ShimmerBlock(Modifier.fillMaxWidth(0.55f).height(PlaylistSizes.ActionIcon))
}

@Composable
private fun PlaylistMetadataError(
    status: PlaylistMetadataStatus,
    onRetry: () -> Unit,
    isAlbum: Boolean,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PlaylistSizes.ErrorMinHeight)
                .padding(BrandSpacing.Space4)
                .background(BrandColors.ColorBgSecondary, RoundedCornerShape(PlaylistSizes.CoverRadius))
                .padding(BrandSpacing.Space4),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text =
                stringResource(
                    if (status ==
                        PlaylistMetadataStatus.NotFound
                    ) {
                        if (isAlbum) R.string.album_not_found_title else R.string.playlist_not_found
                    } else {
                        if (isAlbum) R.string.album_load_error else R.string.playlist_load_error
                    },
                ),
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.titleMedium,
        )
        if (isAlbum && status == PlaylistMetadataStatus.NotFound) {
            Text(
                stringResource(R.string.album_not_found_body),
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        TextButton(
            onClick = onRetry,
            modifier =
                Modifier
                    .padding(top = BrandSpacing.Space4)
                    .heightIn(min = PlaylistSizes.TouchTarget)
                    .testTag("playlistMetadataRetry"),
        ) {
            Text(stringResource(R.string.retry))
        }
    }
}

private const val DESCRIPTION_COLLAPSED_LINES = 4
