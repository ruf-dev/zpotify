package ru.zpotify.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.CrossPlayBusyAction
import ru.zpotify.core.data.CrossPlayClientType
import ru.zpotify.core.data.CrossPlayError
import ru.zpotify.core.data.CrossPlayStreamUi
import ru.zpotify.core.data.CrossPlayUiState
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography

private val BusyIndicatorSize = 18.dp
private val BusyIndicatorStroke = 2.dp

data class CrossPlayUiActions(
    val onRefresh: () -> Unit = {},
    val onPlayPause: (CrossPlayStreamUi) -> Unit = {},
    val onNext: (CrossPlayStreamUi) -> Unit = {},
    val onPrevious: (CrossPlayStreamUi) -> Unit = {},
    val onSeek: (CrossPlayStreamUi, Long) -> Unit = { _, _ -> },
    val onPlayOnThisDevice: (CrossPlayStreamUi) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun CrossPlayDevicesDialog(
    state: CrossPlayUiState,
    onDismiss: () -> Unit,
    actions: CrossPlayUiActions = CrossPlayUiActions(),
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("crossplayDevicesDialog"),
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(BrandShape.BorderRadius),
        title = {
            Text(
                text = stringResource(R.string.crossplay_devices_title),
                color = BrandColors.ColorFgPrimary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("crossplayDismissDialog")) {
                Text(
                    text = stringResource(R.string.crossplay_dismiss),
                    color = BrandColors.ColorFgAccent,
                    style =
                        dialogBodyStyle(
                            fontSize = BrandTypography.FontSizeBase,
                            lineHeight = BrandTypography.FontSizeXl,
                        ),
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        text = {
            CrossPlayDevicesContent(state = state, actions = actions)
        },
    )
}

@Composable
fun CrossPlayDevicesContent(
    state: CrossPlayUiState,
    actions: CrossPlayUiActions = CrossPlayUiActions(),
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag("crossplayDevicesContent"),
    ) {
        val error = state.error
        if (error != null) {
            CrossPlayErrorBanner(error = error, onDismiss = actions.onDismissError)
            Spacer(Modifier.height(BrandSpacing.Space3))
        }
        if (state.streams.isEmpty()) {
            Text(
                text = stringResource(R.string.crossplay_empty),
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = BrandSpacing.Space2).testTag("crossplayEmpty"),
            )
        } else {
            state.streams.forEachIndexed { index, stream ->
                if (index > 0) Spacer(Modifier.height(BrandSpacing.Space3))
                CrossPlayStreamRow(
                    stream = stream,
                    state = state,
                    actions = actions,
                )
            }
        }
    }
}

@Composable
private fun CrossPlayErrorBanner(
    error: CrossPlayError,
    onDismiss: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                .background(BrandColors.ColorBgAccent)
                .padding(start = BrandSpacing.Space3)
                .testTag("crossplayErrorBanner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(crossPlayErrorMessage(error)),
            color = BrandColors.ColorError,
            style = dialogBodyStyle(),
            fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("crossplayDismissError")) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.crossplay_dismiss_error),
                tint = BrandColors.ColorFgSecondary,
                modifier = Modifier.size(BusyIndicatorSize),
            )
        }
    }
}

@Composable
private fun CrossPlayStreamRow(
    stream: CrossPlayStreamUi,
    state: CrossPlayUiState,
    actions: CrossPlayUiActions,
) {
    val controlsEnabled = state.busyStreamId == null
    val fallbackClientLabel = stringResource(crossPlayClientFallbackLabel(stream.clientType))
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                .background(BrandColors.ColorBgCard)
                .padding(BrandSpacing.Space3)
                .testTag("crossplayRow_${stream.streamId}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stream.deviceName.ifBlank { fallbackClientLabel },
                color = BrandColors.ColorFgPrimary,
                style =
                    dialogBodyStyle(
                        fontSize = BrandTypography.FontSizeLg,
                        lineHeight = BrandTypography.FontSize2xl,
                    ),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("crossplayDeviceName_${stream.streamId}"),
            )
            if (stream.isThisDevice) {
                Spacer(Modifier.width(BrandSpacing.Space2))
                Box(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                            .background(BrandColors.ColorAccentDim)
                            .padding(horizontal = BrandSpacing.Space2, vertical = BrandSpacing.Space1)
                            .testTag("crossplayThisDevice_${stream.streamId}"),
                ) {
                    Text(
                        text = stringResource(R.string.crossplay_this_device),
                        color = BrandColors.ColorFgAccent,
                        style = dialogBodyStyle(),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(BrandSpacing.Space2))
        Text(
            text = stream.trackTitle?.takeIf { it.isNotBlank() } ?: fallbackClientLabel,
            color = BrandColors.ColorFgSecondary,
            style = dialogBodyStyle(fontSize = BrandTypography.FontSizeMd, lineHeight = BrandTypography.FontSizeXl),
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("crossplayTrack_${stream.streamId}"),
        )
        Spacer(Modifier.height(BrandSpacing.Space1))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text =
                    stringResource(
                        if (stream.isPlaying) R.string.crossplay_status_playing else R.string.crossplay_status_paused,
                    ),
                color = if (stream.isPlaying) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
                style = dialogBodyStyle(),
                fontWeight = FontWeight.Medium,
            )
            if (!stream.isOnline) {
                Spacer(Modifier.width(BrandSpacing.Space2))
                Text(
                    text = stringResource(R.string.crossplay_status_offline),
                    color = BrandColors.ColorFgSecondary,
                    style = dialogBodyStyle(),
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        val rowDurationMs = stream.durationMs
        if (rowDurationMs != null && rowDurationMs > 0L) {
            Spacer(Modifier.height(BrandSpacing.Space1))
            CrossPlaySeekBar(
                stream = stream,
                durationMs = rowDurationMs,
                enabled = controlsEnabled,
                onSeek = { positionMs -> actions.onSeek(stream, positionMs) },
            )
        }
        Spacer(Modifier.height(BrandSpacing.Space1))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { actions.onPrevious(stream) },
                enabled = controlsEnabled,
                modifier = Modifier.testTag("crossplayPrevious_${stream.streamId}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                    tint = if (controlsEnabled) BrandColors.ColorFgPrimary else BrandColors.ColorFgDisabled,
                )
            }
            IconButton(
                onClick = { actions.onPlayPause(stream) },
                enabled = controlsEnabled,
                modifier = Modifier.testTag("crossplayPlayPause_${stream.streamId}"),
            ) {
                Icon(
                    imageVector = if (stream.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription =
                        stringResource(if (stream.isPlaying) R.string.player_pause else R.string.player_play),
                    tint = if (controlsEnabled) BrandColors.ColorFgPrimary else BrandColors.ColorFgDisabled,
                )
            }
            IconButton(
                onClick = { actions.onNext(stream) },
                enabled = controlsEnabled,
                modifier = Modifier.testTag("crossplayNext_${stream.streamId}"),
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                    tint = if (controlsEnabled) BrandColors.ColorFgPrimary else BrandColors.ColorFgDisabled,
                )
            }
            Spacer(Modifier.weight(1f))
            PlayOnThisDeviceButton(
                stream = stream,
                state = state,
                onClick = { actions.onPlayOnThisDevice(stream) },
            )
        }
    }
}

@Composable
private fun CrossPlaySeekBar(
    stream: CrossPlayStreamUi,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    var pendingPosition by remember(stream.streamId) { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1L).toFloat()
    val displayValue = (pendingPosition ?: stream.positionMs.toFloat()).coerceIn(0f, duration)
    Slider(
        value = displayValue,
        onValueChange = { pendingPosition = it },
        onValueChangeFinished = {
            pendingPosition?.let { position -> onSeek(position.toLong().coerceAtLeast(0L)) }
            pendingPosition = null
        },
        valueRange = 0f..duration,
        enabled = enabled,
        colors =
            SliderDefaults.colors(
                thumbColor = BrandColors.ColorFgAccent,
                activeTrackColor = BrandColors.ColorFgAccent,
                inactiveTrackColor = BrandColors.ColorBgAccent,
            ),
        modifier = Modifier.testTag("crossplaySeek_${stream.streamId}"),
    )
}

@Composable
private fun PlayOnThisDeviceButton(
    stream: CrossPlayStreamUi,
    state: CrossPlayUiState,
    onClick: () -> Unit,
) {
    val playHereBusy =
        state.busyStreamId == stream.streamId && state.busyAction == CrossPlayBusyAction.PLAY_HERE
    val enabled = state.busyStreamId == null && stream.canPlayOnThisDevice
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = BrandSpacing.Space2, vertical = BrandSpacing.Space1),
        modifier = Modifier.testTag("crossplayPlayHere_${stream.streamId}"),
    ) {
        if (playHereBusy) {
            CircularProgressIndicator(
                color = BrandColors.ColorFgAccent,
                strokeWidth = BusyIndicatorStroke,
                modifier = Modifier.size(BusyIndicatorSize),
            )
        } else {
            Text(
                text = stringResource(R.string.crossplay_play_here),
                color = if (enabled) BrandColors.ColorFgAccent else BrandColors.ColorFgDisabled,
                style = dialogBodyStyle(),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun dialogBodyStyle(
    fontSize: androidx.compose.ui.unit.TextUnit = BrandTypography.FontSizeSm,
    lineHeight: androidx.compose.ui.unit.TextUnit = BrandTypography.FontSizeLg,
) = MaterialTheme.typography.bodyMedium.copy(fontSize = fontSize, lineHeight = lineHeight)

private fun crossPlayErrorMessage(error: CrossPlayError): Int =
    when (error) {
        CrossPlayError.COMMAND_FAILED -> R.string.crossplay_error_command
        CrossPlayError.TARGET_OFFLINE -> R.string.crossplay_error_offline
        CrossPlayError.QUEUE_UNRESOLVABLE -> R.string.crossplay_error_queue
        CrossPlayError.GENERIC -> R.string.crossplay_error_generic
    }

private fun crossPlayClientFallbackLabel(clientType: CrossPlayClientType): Int =
    when (clientType) {
        CrossPlayClientType.ANDROID -> R.string.crossplay_fallback_android
        CrossPlayClientType.WEB -> R.string.crossplay_fallback_web
        CrossPlayClientType.DESKTOP -> R.string.crossplay_fallback_desktop
        CrossPlayClientType.UNKNOWN -> R.string.crossplay_fallback_unknown
    }
