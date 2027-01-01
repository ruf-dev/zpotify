@file:Suppress("ktlint:standard:max-line-length", "MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.designsystem.CollectionEntryRegistry
import ru.zpotify.designsystem.CoverFlightRegistry
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.LocalBackGestureProgress
import ru.zpotify.designsystem.LocalCoverCardFlightEnabled
import ru.zpotify.designsystem.LocalIsBackPreview
import ru.zpotify.designsystem.LocalOpenCoverProgress
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.LocalSharedCoverEnabled
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.sharedPlaylistCover
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography
import ru.zpotify.designsystem.uuidToSeed
import kotlin.math.roundToInt

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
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
    collectionUuid: String = "",
    onArtistClick: (String) -> Unit = {},
    entryKey: String? = null,
) {
    var editOpen by rememberSaveable { mutableStateOf(false) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val onEdit: () -> Unit = { editOpen = true }
    val onAdd: () -> Unit = { addOpen = true }
    val closeProgress = LocalBackGestureProgress.current
    val reducedMotion = LocalReducedMotion.current
    val isPreview = LocalIsBackPreview.current
    val resolvedEntryKey =
        entryKey ?: remember {
            java.util.UUID
                .randomUUID()
                .toString()
        }
    val alreadyEntered = isPreview || CollectionEntryRegistry.entered.contains(resolvedEntryKey)
    val textEnter = remember { Animatable(if (reducedMotion || alreadyEntered) 1f else 0f) }
    val controlsEnter = remember { Animatable(if (reducedMotion || alreadyEntered) 1f else 0f) }
    LaunchedEffect(resolvedEntryKey, reducedMotion, isPreview) {
        if (reducedMotion || isPreview || alreadyEntered) {
            textEnter.snapTo(1f)
            controlsEnter.snapTo(1f)
        } else {
            textEnter.snapTo(0f)
            controlsEnter.snapTo(0f)
            launch { controlsEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS)) }
            textEnter.animateTo(1f, tween(PlaylistMotion.COVER_TRANSITION_MS, delayMillis = 210))
            CollectionEntryRegistry.entered.add(resolvedEntryKey)
        }
    }
    if (editOpen && state.metadata != null) EditPlaylistDialog(state, actions, onDismiss = { editOpen = false })
    if (addOpen) AddTracksDialog(state, actions, onDismiss = { addOpen = false })

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PlaylistHeroStage(
                state = state,
                coverHeight = coverHeight,
                phaseProgress = phaseProgress,
                artworkUrl = artworkUrl,
                coverUuid = collectionUuid.ifEmpty { state.metadata?.uuid.orEmpty() },
                bodyContent = {
                    val playlist = state.metadata
                    when {
                        playlist != null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space4),
                                modifier =
                                    Modifier.fillMaxWidth().graphicsLayer {
                                        alpha = (textEnter.value * (1f - closeProgress.value)).coerceIn(0f, 1f)
                                        translationY =
                                            (1f - textEnter.value) * 26.dp.toPx() + closeProgress.value * 24.dp.toPx()
                                    },
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
                                    modifier = Modifier.weight(1f, fill = false),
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
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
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
                                    if (!isAlbum) {
                                        Text(
                                            text =
                                                stringResource(
                                                    R.string.playlist_author,
                                                    playlist.ownerUsername ?: stringResource(R.string.unknown),
                                                ),
                                            color = BrandColors.ColorFgAccent,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    PlaylistMeta(state, isAlbum)
                                }
                                if (playlist.artists.isNotEmpty()) {
                                    ArtistBadge(
                                        artists = playlist.artists,
                                        avatarModel = { artist ->
                                            CoverFlightRegistry.artistAvatarUrls[artist.uuid]
                                                ?: artworkUrl(state.artistAvatarPaths[artist.uuid] ?: artist.avatarPath)
                                        },
                                        onClick = onArtistClick,
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
                                verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
                                modifier =
                                    Modifier.graphicsLayer {
                                        alpha = (controlsEnter.value * (1f - closeProgress.value)).coerceIn(0f, 1f)
                                        translationY =
                                            (1f - controlsEnter.value) * 28.dp.toPx() +
                                            closeProgress.value * 44.dp.toPx()
                                    },
                            ) {
                                if (state.songs.any { it.filePath.isNotBlank() }) {
                                    Button(
                                        onClick = onPlayAll,
                                        modifier = Modifier.heightIn(min = PlaylistSizes.TouchTarget),
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                        Text(stringResource(R.string.play))
                                    }
                                    IconButton(
                                        onClick = actions.onShufflePlay,
                                        modifier = Modifier.size(PlaylistSizes.TouchTarget).testTag("playlistShuffle"),
                                    ) {
                                        Icon(
                                            Icons.Filled.Shuffle,
                                            contentDescription = stringResource(R.string.shuffle_play),
                                            tint = BrandColors.ColorFgPrimary,
                                        )
                                    }
                                }
                                if (state.saveVisible) SaveButton(state, onToggleSave)
                                IconButton(
                                    onClick = actions.onDownloadAll,
                                    enabled = !state.downloadAllPending,
                                    modifier = Modifier.size(PlaylistSizes.TouchTarget).testTag("playlistDownloadAll"),
                                ) {
                                    if (state.downloadAllPending) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(PlaylistSizes.Progress),
                                            strokeWidth = 2.dp,
                                            color = BrandColors.ColorFgAccent,
                                        )
                                    } else {
                                        val allDownloaded =
                                            state.songs.isNotEmpty() && state.songs.all { it.id in state.downloadedIds }
                                        Icon(
                                            imageVector =
                                                if (allDownloaded) {
                                                    Icons.Filled.Check
                                                } else {
                                                    Icons.Filled.Download
                                                },
                                            contentDescription =
                                                stringResource(
                                                    if (allDownloaded) {
                                                        R.string.remove_all_downloads
                                                    } else {
                                                        R.string.download_all
                                                    },
                                                ),
                                            tint =
                                                if (allDownloaded) {
                                                    BrandColors.ColorFgAccent
                                                } else {
                                                    BrandColors.ColorFgPrimary
                                                },
                                        )
                                    }
                                }
                                Box {
                                    var menuOpen by remember { mutableStateOf(false) }
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = Modifier.testTag("playlistOverflow"),
                                    ) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription =
                                                stringResource(
                                                    if (isAlbum) R.string.album_options else R.string.playlist_options,
                                                ),
                                            tint = BrandColors.ColorFgPrimary,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                        shape = RoundedCornerShape(BrandShape.BorderRadiusMd),
                                        containerColor = BrandColors.ColorBgSecondary,
                                        modifier = Modifier.semantics { testTagsAsResourceId = true },
                                    ) {
                                        androidx.activity.compose.BackHandler(onBack = { menuOpen = false })
                                        if (state.canManagePlaylist) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.edit_playlist)) },
                                                leadingIcon = { MenuIcon(Icons.Filled.Edit) },
                                                onClick = {
                                                    menuOpen = false
                                                    onEdit()
                                                },
                                                modifier = Modifier.testTag("menuEditPlaylist"),
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.add_tracks)) },
                                                leadingIcon = { MenuIcon(Icons.Filled.Add) },
                                                onClick = {
                                                    menuOpen = false
                                                    onAdd()
                                                },
                                                modifier = Modifier.testTag("menuAddTracks"),
                                            )
                                        }
                                        if (state.saveVisible) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            if (state.isSaved) {
                                                                R.string.unsave_playlist
                                                            } else {
                                                                R.string.save_playlist
                                                            },
                                                        ),
                                                    )
                                                },
                                                leadingIcon = {
                                                    MenuIcon(
                                                        if (state.isSaved) {
                                                            Icons.Filled.Favorite
                                                        } else {
                                                            Icons.Filled.FavoriteBorder
                                                        },
                                                    )
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    actions.onToggleSave()
                                                },
                                                modifier = Modifier.testTag("menuToggleSave"),
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.share_link)) },
                                            leadingIcon = { MenuIcon(Icons.Filled.Share) },
                                            onClick = {
                                                menuOpen = false
                                                val url = actions.onShareUrl()
                                                if (url.isNotBlank()) {
                                                    val intent =
                                                        android.content
                                                            .Intent(
                                                                android.content.Intent.ACTION_SEND,
                                                            ).apply {
                                                                type = "text/plain"
                                                                putExtra(android.content.Intent.EXTRA_TEXT, url)
                                                            }
                                                    context.startActivity(
                                                        android.content.Intent.createChooser(
                                                            intent,
                                                            context.getString(R.string.share_link),
                                                        ),
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("menuShare"),
                                        )
                                    }
                                }
                            }
                        }

                        state.metadataStatus == PlaylistMetadataStatus.Loading -> {
                            Box(Modifier.height(150.dp))
                        }

                        else -> {
                            PlaylistMetadataError(state.metadataStatus, onRetryMetadata, isAlbum)
                        }
                    }
                },
            )

            val statusBarTopPx = WindowInsets.statusBars.getTop(LocalDensity.current)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(LocalDensity.current.run { (statusBarTopPx + 72.dp.toPx()).toDp() })
                        .graphicsLayer { alpha = (phaseProgress * (1f - closeProgress.value)).coerceIn(0f, 1f) }
                        .background(
                            Brush.verticalGradient(
                                listOf(BrandColors.ColorBgBase.copy(alpha = 0.65f), Color.Transparent),
                            ),
                        ),
            )
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 12.dp, top = 8.dp)
                        .graphicsLayer { alpha = (1f - closeProgress.value).coerceIn(0f, 1f) },
            ) {
                PlaylistBackButton(onBack)
            }
        }

        val playlist = state.metadata
        if (playlist != null && state.saveError) {
            Text(
                text = stringResource(R.string.save_error),
                color = BrandColors.ColorError,
                style = MaterialTheme.typography.bodySmall,
                modifier =
                    Modifier
                        .padding(horizontal = PlaylistSizes.HeroHorizontal, vertical = BrandSpacing.Space1)
                        .testTag("saveError"),
            )
        }
        if (playlist != null) {
            AnimatedVisibility(
                visible = phaseProgress < 0.5f,
                enter = expandVertically(tween(140)) + fadeIn(tween(120)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(100)),
            ) {
                Column(
                    modifier =
                        Modifier
                            .padding(horizontal = PlaylistSizes.HeroHorizontal)
                            .padding(top = PlaylistSizes.HeroGap)
                            .graphicsLayer {
                                alpha = (1f - closeProgress.value).coerceIn(0f, 1f)
                                translationY = closeProgress.value * 40.dp.toPx()
                            },
                    verticalArrangement = Arrangement.spacedBy(PlaylistSizes.HeroGap),
                ) {
                    PlaylistTags(playlist)
                    PlaylistDescription(playlist)
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
private fun PlaylistHeroStage(
    state: PlaylistUiState,
    coverHeight: Dp,
    phaseProgress: Float,
    artworkUrl: (String?) -> String?,
    coverUuid: String,
    bodyContent: @Composable () -> Unit,
) {
    val closeProgress = LocalBackGestureProgress.current
    val openProgress = LocalOpenCoverProgress.current
    val isPreview = LocalIsBackPreview.current
    val cardFlightAllowed = LocalCoverCardFlightEnabled.current
    val density = LocalDensity.current
    val p = phaseProgress.coerceIn(0f, 1f)
    val gapPx = with(density) { 8.dp.toPx() }
    val compactBottomPadPx = with(density) { 10.dp.toPx() }
    val compactMinStagePx = with(density) { 230.dp.toPx() }
    val compactTopPadPx = with(density) { 16.dp.toPx() }
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val horizontalPaddingPx = with(density) { PlaylistSizes.HeroHorizontal.toPx() }.roundToInt()
    val playlist = state.metadata
    val coverModel = CoverFlightRegistry.cardArtUrls[coverUuid] ?: artworkUrl(playlist?.coverPath)

    val coverContent: @Composable () -> Unit = {
        Box(
            modifier =
                Modifier
                    .size(coverHeight)
                    .onGloballyPositioned { coords ->
                        val canMeasure = !isPreview && closeProgress.value <= 0.001f && openProgress.value >= 0.999f
                        if (canMeasure && coords.size.width > 0) {
                            CoverFlightRegistry.heroRestRect.value = coords.boundsInWindow()
                        }
                    }.graphicsLayer {
                        val closeT = closeProgress.value.coerceIn(0f, 1f)
                        val t = maxOf(closeT, 1f - openProgress.value).coerceIn(0f, 1f)
                        val r0 = CoverFlightRegistry.heroRestRect.value
                        val r1 = CoverFlightRegistry.cardRects[coverUuid]
                        transformOrigin = TransformOrigin(0f, 0f)
                        val canFlyToCard = cardFlightAllowed && r1 != null && r0.width > 0f && r0.height > 0f
                        if (t > 0.0005f && !canFlyToCard) {
                            alpha =
                                if (closeT > 0f) {
                                    (1f - closeT).coerceIn(0f, 1f)
                                } else {
                                    openProgress.value.coerceIn(0f, 1f)
                                }
                        } else if (t > 0.0005f && canFlyToCard) {
                            val w = r0.width
                            val h = r0.height
                            scaleX = 1f + (r1.width / w - 1f) * t
                            scaleY = 1f + (r1.height / h - 1f) * t
                            translationX = (r1.left - r0.left) * t
                            translationY = (r1.top - r0.top) * t
                            alpha = 1f
                        } else {
                            alpha = 1f
                            scaleX = 1f
                            scaleY = 1f
                            translationX = 0f
                            translationY = 0f
                        }
                    }.clip(RoundedCornerShape(PlaylistSizes.CoverRadius))
                    .background(BrandColors.ColorBgBase, RoundedCornerShape(PlaylistSizes.CoverRadius)),
        ) {
            CoverWithFallback(
                coverUrl = coverModel,
                seed = uuidToSeed(coverUuid),
                name = playlist?.name.orEmpty(),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(PlaylistSizes.CoverRadius))
                        .testTag("playlistCover"),
                avatarUrl =
                    state.user?.pictureUrl?.takeIf {
                        playlist != null &&
                            state.user.likedPlaylistId == playlist.uuid
                    },
                avatarLabel = playlist?.name,
                centerSquare = false,
                collectionUuid = coverUuid,
                preferAvatar = true,
            )
            if (p > 0.002f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (p * (1f - closeProgress.value)).coerceIn(0f, 1f) }
                        .background(
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0f to Color.Transparent,
                                        0.40f to Color.Transparent,
                                        0.68f to BrandColors.ColorBgBase.copy(alpha = 0.78f),
                                        1f to BrandColors.ColorBgBase.copy(alpha = 0.98f),
                                    ),
                            ),
                        ),
                )
            }
        }
    }

    androidx.compose.ui.layout.Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            coverContent()
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PlaylistSizes.HeroHorizontal),
                verticalArrangement = Arrangement.spacedBy(PlaylistSizes.HeroGap),
            ) {
                bodyContent()
            }
        },
    ) { measurables, constraints ->
        val coverPlaceable = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val bodyConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val bodyPlaceable = measurables[1].measure(bodyConstraints)
        val bodyHeightPx = bodyPlaceable.height.toFloat()
        val coverHeightPx = coverPlaceable.height.toFloat()
        val compactStageHeightPx =
            maxOf((bodyHeightPx + compactTopPadPx + compactBottomPadPx).coerceAtMost(coverHeightPx), compactMinStagePx)
        val bodyStartTopPx = statusBarTopPx + coverHeightPx + gapPx
        val bodyEndTopPx = (compactStageHeightPx - bodyHeightPx - compactBottomPadPx).coerceAtLeast(compactTopPadPx)
        val bodyTopPx = bodyStartTopPx + (bodyEndTopPx - bodyStartTopPx) * p
        val layoutHeightPx =
            (bodyStartTopPx + bodyHeightPx + (compactStageHeightPx - (bodyStartTopPx + bodyHeightPx)) * p).roundToInt()
        val coverStartTopPx = statusBarTopPx
        val coverEndTopPx = compactStageHeightPx - coverHeightPx
        val coverTopPx = (coverStartTopPx + (coverEndTopPx - coverStartTopPx) * p).roundToInt()
        val bodyStartX = ((constraints.maxWidth - bodyPlaceable.width) / 2).coerceAtLeast(horizontalPaddingPx)
        layout(constraints.maxWidth, layoutHeightPx) {
            coverPlaceable.placeRelative((constraints.maxWidth - coverPlaceable.width) / 2, coverTopPx)
            bodyPlaceable.placeRelative(bodyStartX, bodyTopPx.roundToInt())
        }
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

@Composable
private fun MenuIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(icon, contentDescription = null, tint = BrandColors.ColorFgPrimary, modifier = Modifier.size(20.dp))
}

@Composable
private fun ArtistBadge(
    artists: List<FavoriteArtist>,
    avatarModel: (FavoriteArtist) -> String?,
    onClick: (String) -> Unit,
) {
    val shown = artists.take(2)
    Row(
        modifier =
            Modifier
                .widthIn(max = 200.dp)
                .testTag("playlistArtistBadge")
                .clickable { onClick(shown.first().uuid) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(if (shown.size > 1) 68.dp else 42.dp).height(42.dp)) {
            shown.forEachIndexed { index, artist ->
                Box(
                    modifier =
                        Modifier
                            .offset(x = (index * 26).dp)
                            .size(42.dp)
                            .zIndex(if (index == 0) 1f else 0f)
                            .border(2.dp, BrandColors.ColorBgBase, CircleShape)
                            .padding(2.dp),
                ) {
                    CoverWithFallback(
                        coverUrl = avatarModel(artist),
                        seed = uuidToSeed(artist.uuid),
                        name = artist.name,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text =
                shown.joinToString(", ") {
                    it.name
                },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = BrandColors.ColorFgPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .weight(
                        1f,
                        fill = false,
                    ),
        )
    }
}
