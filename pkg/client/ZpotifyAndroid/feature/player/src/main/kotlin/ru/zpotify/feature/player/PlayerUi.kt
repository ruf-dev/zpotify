@file:Suppress("ktlint:standard:max-line-length", "MagicNumber")

package ru.zpotify.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.core.data.PlaybackRepeatMode
import ru.zpotify.core.data.PlaybackUiState
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.uuidToSeed

@Composable
fun MiniPlayerBar(
    state: PlaybackUiState,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.currentSong
    if (song == null) {
        Box(modifier.height(0.dp))
        return
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(
                54.dp,
            ).testTag("miniPlayer")
            .background(BrandColors.ColorBgBase)
            .clickable(onClick = onExpand),
    ) {
        Box(
            Modifier
                .fillMaxWidth(
                    state.bufferedFraction.coerceIn(0f, 1f),
                ).fillMaxHeight()
                .background(BrandColors.ColorBgAccent),
        )
        Box(Modifier.fillMaxWidth(progress(state)).fillMaxHeight().background(BrandColors.ColorAccentDimHover))
        Box(Modifier.fillMaxWidth().height(1.dp).background(BrandColors.ColorBorder))
        Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverWithFallback(
                state.coverUrl,
                uuidToSeed(song.id.toString()),
                song.title,
                Modifier.size(34.dp).clip(RoundedCornerShape(4.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    song.title,
                    color =
                        if (state.isPlaying ||
                            state.isBuffering
                        ) {
                            BrandColors.ColorFgAccent
                        } else {
                            BrandColors.ColorFgPrimary
                        },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artists.joinToString(", ") {
                        it.name
                    },
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Controls(state, onToggle, onNext, onPrevious, false)
        }
    }
}

@Suppress("LongParameterList", "LongMethod")
@Composable
fun ExpandedPlayerOverlay(
    state: PlaybackUiState,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isCurrentLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    onArtistClick: () -> Unit = {},
    onTrackClick: () -> Unit = {},
    crossPlayState: CrossPlayUiState = CrossPlayUiState(),
    crossPlayActions: CrossPlayUiActions = CrossPlayUiActions(),
) {
    BackHandler(onBack = onClose)
    var devicesDialogOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(devicesDialogOpen) {
        if (devicesDialogOpen) crossPlayActions.onRefresh()
    }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 120.dp.toPx() }
    val velocityThreshold = with(density) { 500.dp.toPx() }
    val reduced = LocalReducedMotion.current
    var drag by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    var lastTime by remember { mutableLongStateOf(0L) }
    Column(
        modifier
            .fillMaxSize()
            .graphicsLayer { translationY = offset.value }
            .background(BrandColors.ColorBgBase)
            .pointerInput(threshold, velocityThreshold, reduced) {
                detectVerticalDragGestures(onDragStart = {
                    drag = 0f
                    velocity = 0f
                    lastTime = 0L
                }, onDragEnd = {
                    if (drag > threshold || velocity > velocityThreshold) onClose()
                    scope.launch { if (reduced) offset.snapTo(0f) else offset.animateTo(0f, spring()) }
                }, onVerticalDrag = { change, amount ->
                    val elapsed = change.uptimeMillis - lastTime
                    if (lastTime != 0L && elapsed > 0) velocity = amount * 1000f / elapsed
                    lastTime = change.uptimeMillis
                    drag = (drag + amount).coerceAtLeast(0f)
                    scope.launch { offset.snapTo(drag) }
                    change.consume()
                })
            }.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .width(43.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(BrandColors.ColorBorderBright),
        )
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.Start)) {
            Icon(
                Icons.Filled.KeyboardArrowDown,
                stringResource(R.string.player_close),
                tint = BrandColors.ColorFgPrimary,
            )
        }
        if (crossPlayState.enabled) {
            IconButton(
                onClick = { devicesDialogOpen = true },
                modifier = Modifier.align(Alignment.End).testTag("crossplayDevicesButton"),
            ) {
                Icon(
                    Icons.Filled.Devices,
                    stringResource(R.string.crossplay_devices_button),
                    tint = BrandColors.ColorFgPrimary,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        state.currentSong?.let { song ->
            CoverWithFallback(
                state.coverUrl,
                uuidToSeed(song.id.toString()),
                song.title,
                Modifier
                    .fillMaxWidth(0.8f)
                    .widthIn(max = 288.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(13.dp)),
            )
            Spacer(Modifier.height(22.dp))
            Text(
                song.title,
                modifier = Modifier.testTag("playerTrackTitle").clickable(onClick = onTrackClick),
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                song.artists.joinToString(", ") {
                    it.name
                },
                modifier = Modifier.testTag("playerArtist").clickable(onClick = onArtistClick),
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.weight(1f))
        if (state.error) {
            Text(
                stringResource(R.string.player_error),
                color = BrandColors.ColorError,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Progress(state, onSeekFraction)
        Spacer(Modifier.height(8.dp))
        Controls(state, onToggle, onNext, onPrevious, true)
        SecondaryControls(state, isCurrentLiked, onToggleShuffle, onToggleLike, onToggleRepeat, onTrackClick)
    }
    if (devicesDialogOpen && crossPlayState.enabled) {
        CrossPlayDevicesDialog(
            state = crossPlayState,
            onDismiss = { devicesDialogOpen = false },
            actions = crossPlayActions,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun SecondaryControls(
    state: PlaybackUiState,
    liked: Boolean,
    onShuffle: () -> Unit,
    onLike: () -> Unit,
    onRepeat: () -> Unit,
    onSource: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = onShuffle, modifier = Modifier.testTag("playerShuffle")) {
            Icon(
                Icons.Filled.Shuffle,
                stringResource(if (state.shuffleEnabled) R.string.player_shuffle_on else R.string.player_shuffle),
                tint = if (state.shuffleEnabled) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
            )
        }
        IconButton(onClick = onLike, modifier = Modifier.testTag("playerLike")) {
            Icon(
                if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                stringResource(if (liked) R.string.player_unlike else R.string.player_like),
                tint = if (liked) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
            )
        }
        IconButton(onClick = onRepeat, modifier = Modifier.testTag("playerRepeat")) {
            val mode = state.repeatMode
            val description =
                when (mode) {
                    PlaybackRepeatMode.OFF -> R.string.player_repeat
                    PlaybackRepeatMode.ALL -> R.string.player_repeat_all
                    PlaybackRepeatMode.ONE -> R.string.player_repeat_one
                }
            Icon(
                if (mode == PlaybackRepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                stringResource(description),
                tint =
                    if (mode ==
                        PlaybackRepeatMode.OFF
                    ) {
                        BrandColors.ColorFgSecondary
                    } else {
                        BrandColors.ColorFgAccent
                    },
            )
        }
        IconButton(onClick = onSource, modifier = Modifier.testTag("playerSourceButton")) {
            Icon(Icons.Filled.QueueMusic, stringResource(R.string.player_source), tint = BrandColors.ColorFgSecondary)
        }
    }
}

@Composable
private fun Controls(
    state: PlaybackUiState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    expanded: Boolean,
) {
    val playing = state.isPlaying || state.isBuffering
    Row(
        horizontalArrangement = if (expanded) Arrangement.spacedBy(24.dp) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPrevious,
            modifier = Modifier.testTag(if (expanded) "expandedPrevious" else "miniPrevious"),
        ) {
            Icon(
                Icons.Filled.SkipPrevious,
                stringResource(R.string.player_previous),
                tint = BrandColors.ColorFgSecondary,
            )
        }
        IconButton(
            onClick = onToggle,
            modifier =
                Modifier
                    .size(
                        if (expanded) 56.dp else 48.dp,
                    ).testTag(if (expanded) "expandedPlayToggle" else "miniPlayToggle"),
        ) {
            Box(
                Modifier.size(if (expanded) 54.dp else 34.dp).clip(CircleShape).background(BrandColors.ColorFgAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(if (playing) R.string.player_pause else R.string.player_play),
                    tint = BrandColors.ColorBgBase,
                )
            }
        }
        IconButton(onClick = onNext, modifier = Modifier.testTag(if (expanded) "expandedNext" else "miniNext")) {
            Icon(Icons.Filled.SkipNext, stringResource(R.string.player_next), tint = BrandColors.ColorFgSecondary)
        }
    }
}

@Composable
private fun Progress(
    state: PlaybackUiState,
    onSeek: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(20.dp).pointerInput(onSeek) {
                detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(BrandColors.ColorBorderLight),
            )
            Box(
                Modifier
                    .fillMaxWidth(
                        state.bufferedFraction.coerceIn(0f, 1f),
                    ).height(4.dp)
                    .clip(CircleShape)
                    .background(BrandColors.ColorFgDisabled),
            )
            Box(
                Modifier
                    .fillMaxWidth(
                        progress(state),
                    ).height(4.dp)
                    .clip(CircleShape)
                    .background(BrandColors.ColorFgAccent),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatTime(state.positionMs),
                color = BrandColors.ColorFgDisabled,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                formatTime(state.durationMs),
                color = BrandColors.ColorFgDisabled,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private fun progress(state: PlaybackUiState): Float =
    if (state.durationMs >
        0
    ) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

private fun formatTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return if (seconds >=
        3600
    ) {
        "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    } else {
        "%d:%02d".format(
            seconds / 60,
            seconds % 60,
        )
    }
}
