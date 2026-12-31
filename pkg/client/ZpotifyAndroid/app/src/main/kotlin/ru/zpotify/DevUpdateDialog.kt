package ru.zpotify

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.designsystem.AppUpdateUiActions
import ru.zpotify.designsystem.AppUpdateUiState
import ru.zpotify.designsystem.LocalAppUpdateActions
import ru.zpotify.designsystem.LocalAppUpdateUi
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

private val DialogCornerRadius = 20.dp
private val DialogMaxWidth = 360.dp
private val IconBadgeSize = 44.dp
private val IconCornerRadius = 11.dp
private const val ICON_BADGE_CONTENT_FRACTION = 0.78f
private val ProgressBarHeight = 6.dp
private const val PERCENT_DENOMINATOR = 100f
private const val BYTES_PER_MB = 1024.0 * 1024.0

@Composable
fun DevUpdateHost(
    content: @Composable () -> Unit,
    viewModel: DevUpdateViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) viewModel.onHostResumed()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val downloading = state.phase is DevUpdatePhase.Checking || state.phase is DevUpdatePhase.Downloading
    val percent = (state.phase as? DevUpdatePhase.Downloading)?.percent
    val hasNewerVersion = state.hasNewerVersion
    val updateUiState =
        remember(hasNewerVersion, downloading, percent) {
            AppUpdateUiState(
                visible = hasNewerVersion || downloading,
                downloading = downloading,
                progressPercent = percent,
            )
        }
    val updateActions = remember(viewModel) { AppUpdateUiActions(viewModel::onMenuClicked) }

    CompositionLocalProvider(
        LocalAppUpdateUi provides updateUiState,
        LocalAppUpdateActions provides updateActions,
    ) {
        content()
    }

    if (state.dialogVisible) {
        DevUpdateDialog(
            phase = state.phase,
            onDismiss = viewModel::onDismissDialog,
            onCancelDownload = viewModel::onCancelDownload,
            onRetry = viewModel::startDownload,
            onInstall = viewModel::onInstallClicked,
            onOpenSettings = viewModel::onOpenInstallSettings,
        )
    }
}

@Composable
fun DevUpdateDialog(
    phase: DevUpdatePhase,
    onDismiss: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetry: () -> Unit,
    onInstall: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier =
                Modifier
                    .widthIn(max = DialogMaxWidth)
                    .fillMaxWidth()
                    .semantics { testTagsAsResourceId = true }
                    .testTag("devUpdateDialog"),
            shape = RoundedCornerShape(DialogCornerRadius),
            color = BrandColors.ColorBgSecondary,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.padding(BrandSpacing.Space5)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(IconBadgeSize)
                                .clip(RoundedCornerShape(IconCornerRadius))
                                .background(BrandColors.ColorBgBase),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(ru.zpotify.core.designsystem.R.drawable.ic_zpotify_logo),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth(ICON_BADGE_CONTENT_FRACTION).clip(CircleShape),
                            contentScale = ContentScale.Fit,
                        )
                    }
                    Column(modifier = Modifier.padding(start = BrandSpacing.Space3)) {
                        Text(
                            text =
                                stringResource(
                                    when (phase) {
                                        is DevUpdatePhase.ReadyToInstall -> R.string.dev_update_ready_title
                                        is DevUpdatePhase.NeedsPermission -> R.string.dev_update_permission_title
                                        is DevUpdatePhase.Error -> R.string.dev_update_failed_title
                                        else -> R.string.dev_update_dialog_title
                                    },
                                ),
                            color = BrandColors.ColorFgPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.dev_update_app_subtitle),
                            color = BrandColors.ColorFgSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }

                Spacer(Modifier.height(BrandSpacing.Space5))

                when (phase) {
                    is DevUpdatePhase.Checking -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = BrandColors.ColorFgAccent,
                                strokeWidth = 2.5.dp,
                            )
                            Text(
                                text = stringResource(R.string.dev_update_checking),
                                color = BrandColors.ColorFgPrimary,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(start = BrandSpacing.Space3),
                            )
                        }
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.dev_update_close), color = BrandColors.ColorFgSecondary)
                            }
                        }
                    }

                    is DevUpdatePhase.Downloading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.dev_update_downloaded_label),
                                color = BrandColors.ColorFgSecondary,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = stringResource(R.string.dev_update_progress_percent, phase.percent),
                                color = BrandColors.ColorFgPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.height(BrandSpacing.Space2))
                        LinearProgressIndicator(
                            progress = { (phase.percent / PERCENT_DENOMINATOR).coerceIn(0f, 1f) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(ProgressBarHeight)
                                    .clip(RoundedCornerShape(ProgressBarHeight))
                                    .testTag("devUpdateProgress"),
                            color = BrandColors.ColorFgAccent,
                            trackColor = BrandColors.ColorBgAccent,
                        )
                        Spacer(Modifier.height(BrandSpacing.Space2))
                        Text(
                            text =
                                stringResource(
                                    R.string.dev_update_size_downloaded,
                                    formatMb(phase.downloadedBytes),
                                    formatMb(phase.totalBytes),
                                ),
                            color = BrandColors.ColorFgSecondary,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.testTag("devUpdateCancel"),
                            ) {
                                Text(stringResource(R.string.dev_update_cancel), color = BrandColors.ColorFgAccent)
                            }
                        }
                    }

                    is DevUpdatePhase.ReadyToInstall -> {
                        Text(
                            text =
                                stringResource(
                                    if (phase.launchFailed) {
                                        R.string.dev_update_install_open_failed
                                    } else {
                                        R.string.dev_update_ready_desc
                                    },
                                ),
                            color = BrandColors.ColorFgPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Text(
                            text =
                                stringResource(
                                    R.string.dev_update_version_name_build,
                                    phase.versionName,
                                    phase.versionCode,
                                ),
                            color = BrandColors.ColorFgSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = BrandSpacing.Space2),
                        )
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.dev_update_close), color = BrandColors.ColorFgSecondary)
                            }
                            Button(
                                onClick = onInstall,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandColors.ColorFgAccent),
                                modifier = Modifier.testTag("devUpdateInstallNow"),
                            ) {
                                Text(stringResource(R.string.dev_update_install_now), color = BrandColors.ColorFgWhite)
                            }
                        }
                    }

                    is DevUpdatePhase.NeedsPermission -> {
                        Text(
                            text = stringResource(R.string.dev_update_permission_desc),
                            color = BrandColors.ColorFgPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.dev_update_close), color = BrandColors.ColorFgSecondary)
                            }
                            Button(
                                onClick = onOpenSettings,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandColors.ColorFgAccent),
                                modifier = Modifier.testTag("devUpdateOpenSettings"),
                            ) {
                                Text(
                                    stringResource(R.string.dev_update_open_settings),
                                    color = BrandColors.ColorFgWhite,
                                )
                            }
                        }
                    }

                    is DevUpdatePhase.Error -> {
                        Text(
                            text = stringResource(R.string.dev_update_error_generic),
                            color = BrandColors.ColorError,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.dev_update_close), color = BrandColors.ColorFgSecondary)
                            }
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandColors.ColorFgAccent),
                                modifier = Modifier.testTag("devUpdateRetry"),
                            ) {
                                Text(stringResource(R.string.dev_update_retry), color = BrandColors.ColorFgWhite)
                            }
                        }
                    }

                    is DevUpdatePhase.Idle -> {
                        Text(
                            text = stringResource(R.string.dev_update_checking),
                            color = BrandColors.ColorFgSecondary,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(BrandSpacing.Space3))
                        DialogActionsRow {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.dev_update_close), color = BrandColors.ColorFgSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogActionsRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun formatMb(bytes: Long): String =
    stringResource(R.string.dev_update_size_mb, bytes.coerceAtLeast(0L) / BYTES_PER_MB)
