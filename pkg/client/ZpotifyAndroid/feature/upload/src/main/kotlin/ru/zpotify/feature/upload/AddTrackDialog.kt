@file:Suppress("MagicNumber")

package ru.zpotify.feature.upload

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchAvailability
import ru.zpotify.core.data.isPaused
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

data class AddTrackCallbacks(
    val onPickAudio: () -> Unit = {},
    val onPickTorrent: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onMagnetChange: (String) -> Unit = {},
    val onSubmitMagnet: () -> Unit = {},
    val onOpenSearch: () -> Unit = {},
    val onOpenJob: (Long) -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSubmitSearch: () -> Unit = {},
    val onRetrySearch: () -> Unit = {},
    val onPickSearchResult: (ru.zpotify.core.data.TorrentSearchHit) -> Unit = {},
    val onTogglePath: (String) -> Unit = {},
    val onToggleAllPaths: (Boolean) -> Unit = {},
    val onSubmitTorrent: () -> Unit = {},
    val onDraftTitleChange: (String, String) -> Unit = { _, _ -> },
    val onDraftArtistQueryChange: (String, String) -> Unit = { _, _ -> },
    val onAddDraftArtist: (String, ru.zpotify.core.data.FavoriteArtist) -> Unit = { _, _ -> },
    val onRemoveDraftArtist: (String, String) -> Unit = { _, _ -> },
    val onRetryFailedUploads: () -> Unit = {},
    val onSaveDraftSongs: () -> Unit = {},
    val onDoneDrafts: () -> Unit = {},
    val onToggleJobPause: () -> Unit = {},
    val onRequestDeleteJob: () -> Unit = {},
    val onCancelDeleteJob: () -> Unit = {},
    val onConfirmDeleteJob: () -> Unit = {},
    val onLoadMagnet: suspend () -> String? = { null },
)

@Composable
fun AddTrackDialog(
    onDismiss: () -> Unit,
    viewModel: AddTrackViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) { viewModel.onDialogOpened() }
    DisposableEffect(Unit) {
        onDispose { viewModel.onDialogClosed() }
    }

    fun closeOrBack() {
        if (viewModel.state.value.step == AddTrackStep.Choose) {
            viewModel.onDialogClosed()
            onDismiss()
        } else {
            viewModel.goBackFromStep()
        }
    }

    val audioPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) viewModel.onAudioFilesPicked(uris.map { it.toString() })
        }
    val torrentPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.onTorrentFilePicked(uri.toString())
        }

    BackHandler(enabled = state.step != AddTrackStep.Choose) { viewModel.goBackFromStep() }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { closeOrBack() },
        properties =
            androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnClickOutside = false,
            ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .semantics { testTagsAsResourceId = true }
                    .background(Color.Black.copy(alpha = 0.72f))
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            AddTrackDialogContent(
                state = state,
                callbacks =
                    AddTrackCallbacks(
                        onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
                        onPickTorrent = { torrentPicker.launch(arrayOf("*/*")) },
                        onClose = {
                            viewModel.onDialogClosed()
                            onDismiss()
                        },
                        onBack = viewModel::goBackFromStep,
                        onMagnetChange = viewModel::setMagnetInput,
                        onSubmitMagnet = viewModel::submitMagnet,
                        onOpenSearch = viewModel::openTorrentSearch,
                        onOpenJob = { id -> viewModel.openJobDetails(id, backTo = AddTrackStep.Choose) },
                        onSearchQueryChange = viewModel::onSearchQueryChange,
                        onSubmitSearch = viewModel::submitTorrentSearch,
                        onRetrySearch = viewModel::submitTorrentSearch,
                        onPickSearchResult = viewModel::pickTorrentSearchResult,
                        onTogglePath = viewModel::toggleTorrentPath,
                        onToggleAllPaths = viewModel::toggleAllTorrentPaths,
                        onSubmitTorrent = viewModel::submitTorrentSelection,
                        onDraftTitleChange = viewModel::updateDraftTitle,
                        onDraftArtistQueryChange = viewModel::onDraftArtistQueryChange,
                        onAddDraftArtist = viewModel::addArtistToDraft,
                        onRemoveDraftArtist = viewModel::removeArtistFromDraft,
                        onRetryFailedUploads = viewModel::retryFailedAudioUploads,
                        onSaveDraftSongs = viewModel::saveDraftSongs,
                        onDoneDrafts = {
                            viewModel.onDialogClosed()
                            onDismiss()
                        },
                        onToggleJobPause = viewModel::toggleJobPause,
                        onRequestDeleteJob = viewModel::requestDeleteJob,
                        onCancelDeleteJob = viewModel::cancelDeleteJob,
                        onConfirmDeleteJob = viewModel::confirmDeleteJob,
                        onLoadMagnet = { viewModel.loadMagnetForCopy() },
                    ),
            )
        }
    }
}

@Composable
fun AddTrackDialogContent(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().fillMaxHeight(0.92f).testTag("addTrackDialog"),
        shape = RoundedCornerShape(24.dp),
        color = BrandColors.ColorBgSecondary,
        contentColor = BrandColors.ColorFgPrimary,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AddTrackHeader(state.step, callbacks.onBack, callbacks.onClose)
            HorizontalDivider(color = BrandColors.ColorBorder)
            Box(modifier = Modifier.weight(1f)) {
                when (state.step) {
                    AddTrackStep.Choose -> ChooseScreen(state, callbacks)
                    AddTrackStep.Search -> TorrentSearchScreen(state, callbacks)
                    AddTrackStep.TorrentFiles -> TorrentFilesScreen(state, callbacks)
                    AddTrackStep.UploadMeta -> AudioUploadMetaScreen(state, callbacks)
                    AddTrackStep.JobDetails -> TorrentJobDetailsScreen(state, callbacks)
                }
            }
        }
    }
}

@Composable
private fun AddTrackHeader(
    step: AddTrackStep,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val titleRes =
        when (step) {
            AddTrackStep.Choose -> R.string.add_track_title
            AddTrackStep.Search -> R.string.add_track_search_title
            AddTrackStep.TorrentFiles -> R.string.add_track_files_title
            AddTrackStep.UploadMeta -> R.string.add_track_meta_title
            AddTrackStep.JobDetails -> R.string.add_track_job_title
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
    ) {
        if (step != AddTrackStep.Choose) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("addTrackBack")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.add_track_back),
                    tint = BrandColors.ColorFgPrimary,
                )
            }
        } else {
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = BrandColors.ColorFgPrimary,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(onClick = onClose, modifier = Modifier.testTag("addTrackClose")) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.add_track_close),
                tint = BrandColors.ColorFgSecondary,
            )
        }
    }
}

@Composable
private fun ChooseScreen(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("addTrackChoose"),
        contentPadding = PaddingValues(BrandSpacing.Space4),
        verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space3),
    ) {
        item(key = "action_cards") {
            Row(horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space3), modifier = Modifier.fillMaxWidth()) {
                ActionChoiceCard(
                    icon = Icons.Filled.UploadFile,
                    title = stringResource(R.string.add_track_upload_audio),
                    subtitle = stringResource(R.string.add_track_upload_audio_sub),
                    onClick = callbacks.onPickAudio,
                    modifier = Modifier.weight(1f).testTag("addTrackUploadAudio"),
                )
                ActionChoiceCard(
                    icon = Icons.Filled.Download,
                    title = stringResource(R.string.add_track_torrent_file),
                    subtitle = stringResource(R.string.add_track_torrent_file_sub),
                    onClick = callbacks.onPickTorrent,
                    modifier = Modifier.weight(1f).testTag("addTrackPickTorrentFile"),
                )
            }
        }

        item(key = "magnet_card") { MagnetInputCard(state, callbacks) }

        if (
            state.searchAvailability == TorrentSearchAvailability.AVAILABLE ||
            state.searchAvailability == TorrentSearchAvailability.UNREACHABLE
        ) {
            item(key = "tracker_search_row") { TrackerSearchCard(state.searchAvailability, callbacks.onOpenSearch) }
        }

        if (state.actionInFlight) {
            item(key = "adding_busy") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.add_track_adding),
                        color = BrandColors.ColorFgSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }

        item(key = "choose_error") { AddTrackErrorItem(state.errorKind) }

        item(key = "recent_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.add_track_recent_torrents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandColors.ColorFgPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = callbacks.onPickTorrent, modifier = Modifier.testTag("recentAddTorrent")) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.add_track_add_torrent),
                        modifier = Modifier.padding(start = 6.dp),
                        color = BrandColors.ColorFgAccent,
                    )
                }
            }
        }

        when {
            state.jobsLoading && state.jobs.isEmpty() -> {
                items(count = 3, key = { "job-skeleton-$it" }) {
                    ShimmerBlock(modifier = Modifier.fillMaxWidth().height(76.dp))
                }
            }

            state.jobs.isEmpty() -> {
                item(key = "empty_jobs") { EmptyTorrentsCard(onClick = callbacks.onPickTorrent) }
            }

            else -> {
                items(state.jobs.take(6), key = { "job-${it.id}" }) { job ->
                    TorrentJobRow(job = job, onClick = { callbacks.onOpenJob(job.id) })
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun ActionChoiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(20.dp))
                .background(BrandColors.ColorBgAccent)
                .clickable(onClick = onClick)
                .padding(14.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(BrandColors.ColorFgAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = BrandColors.ColorFgAccent, modifier = Modifier.size(20.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = BrandColors.ColorFgPrimary,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = BrandColors.ColorFgSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun MagnetInputCard(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    val clipboard = LocalClipboardManager.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = state.magnetInput,
            onValueChange = callbacks.onMagnetChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.add_track_magnet_hint),
                    color = BrandColors.ColorFgTertiary,
                    maxLines = 1,
                )
            },
            singleLine = true,
            enabled = !state.actionInFlight,
            shape = RoundedCornerShape(24.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { callbacks.onSubmitMagnet() }),
            trailingIcon = {
                IconButton(onClick = callbacks.onSubmitMagnet, enabled = !state.actionInFlight) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.add_track_open_magnet),
                        tint = BrandColors.ColorFgAccent,
                    )
                }
            },
            modifier = Modifier.weight(1f).testTag("addTrackMagnetField"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        IconButton(
            onClick = {
                val text = clipboard.getText()?.text.orEmpty()
                if (text.isNotBlank()) callbacks.onMagnetChange(text)
            },
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(BrandColors.ColorBgAccent)
                    .testTag("addTrackPasteMagnet"),
        ) {
            Icon(
                imageVector = Icons.Filled.ContentPaste,
                contentDescription = stringResource(R.string.add_track_paste),
                tint = BrandColors.ColorFgPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TrackerSearchCard(
    availability: TorrentSearchAvailability,
    onClick: () -> Unit,
) {
    val unreachable = availability == TorrentSearchAvailability.UNREACHABLE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(BrandColors.ColorBgAccent.copy(alpha = 0.6f))
                .clickable(onClick = onClick)
                .padding(14.dp)
                .testTag("addTrackTorrentSearch"),
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(BrandColors.ColorFgAccent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = BrandColors.ColorFgAccent)
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                text = stringResource(R.string.add_track_search_trackers),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = BrandColors.ColorFgPrimary,
            )
            if (unreachable) {
                Text(
                    text = stringResource(R.string.add_track_search_unreachable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = BrandColors.ColorFgTertiary,
        )
    }
}
