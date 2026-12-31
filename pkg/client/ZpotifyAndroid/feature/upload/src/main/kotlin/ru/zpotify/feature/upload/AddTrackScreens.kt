@file:Suppress("MagicNumber")

package ru.zpotify.feature.upload

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.TorrentSearchHit
import ru.zpotify.core.data.isPaused
import ru.zpotify.core.data.isTerminal
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

@Composable
internal fun TorrentSearchScreen(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    Column(modifier = Modifier.fillMaxSize().testTag("torrentSearchScreen")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = BrandSpacing.Space4, vertical = 8.dp),
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = callbacks.onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.torrent_search_field_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { callbacks.onSubmitSearch() }),
                modifier = Modifier.weight(1f).testTag("torrentSearchField"),
            )
            Button(
                onClick = callbacks.onSubmitSearch,
                enabled = state.searchQuery.isNotBlank() && !state.searchAdding,
                modifier = Modifier.padding(start = 8.dp).testTag("torrentSearchSubmit"),
            ) {
                Text(stringResource(R.string.torrent_search_button))
            }
        }

        if (state.errorKind != null) {
            Box(modifier = Modifier.padding(horizontal = BrandSpacing.Space4)) {
                AddTrackErrorItem(state.errorKind)
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                state.searchSubmittedQuery.isBlank() -> {
                    CenteredHint(stringResource(R.string.torrent_search_initial_hint))
                }

                state.searchLoading && state.searchResults.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(BrandSpacing.Space4).testTag("torrentSearchLoading"),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(4) { ShimmerBlock(modifier = Modifier.fillMaxWidth().height(68.dp)) }
                    }
                }

                state.searchError && state.searchResults.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text =
                                stringResource(
                                    if (state.searchUnavailable) {
                                        R.string.torrent_search_unavailable
                                    } else {
                                        R.string.torrent_search_failed
                                    },
                                ),
                            color = BrandColors.ColorFgSecondary,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        OutlinedButton(
                            onClick = callbacks.onRetrySearch,
                            modifier = Modifier.padding(top = 16.dp).testTag("torrentSearchRetry"),
                        ) {
                            Text(stringResource(R.string.torrent_search_retry), color = BrandColors.ColorFgAccent)
                        }
                    }
                }

                state.searchRefreshing && state.searchResults.isEmpty() -> {
                    CenteredHint(stringResource(R.string.torrent_search_refreshing_empty))
                }

                state.searchResults.isEmpty() -> {
                    CenteredHint(stringResource(R.string.torrent_search_nothing))
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = BrandSpacing.Space4, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.searchRefreshing) {
                            item(key = "refresh_hint") {
                                Text(
                                    text = stringResource(R.string.torrent_search_cached_more),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrandColors.ColorFgSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }
                        itemsIndexed(state.searchResults, key = { _, item -> item.id }) { index, hit ->
                            TorrentHitRow(
                                hit = hit,
                                enabled = !state.searchAdding,
                                onClick = { callbacks.onPickSearchResult(hit) },
                                tag = "torrentHit-$index",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TorrentHitRow(
    hit: TorrentSearchHit,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(BrandColors.ColorBgCard)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(12.dp)
                .testTag(tag),
    ) {
        Text(
            text = hit.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = BrandColors.ColorFgPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta =
            listOfNotNull(
                formatTorrentSize(hit.sizeBytes).takeIf { it.isNotBlank() },
                hit.indexer.takeIf { it.isNotBlank() },
                formatTorrentAge(hit.publishedAtMillis).takeIf { it.isNotBlank() },
            ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = BrandColors.ColorFgSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        val lossless = isLosslessTitle(hit.title)
        if (lossless || hit.alreadyImported) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (lossless) SmallBadge(stringResource(R.string.torrent_badge_lossless), BrandColors.ColorFgAccent)
                if (hit.alreadyImported) {
                    SmallBadge(stringResource(R.string.torrent_badge_imported), BrandColors.ColorFgSecondary)
                }
            }
        }
    }
}

@Composable
private fun SmallBadge(
    text: String,
    tint: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = tint,
        modifier =
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(tint.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun TorrentFilesScreen(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    Column(modifier = Modifier.fillMaxSize().testTag("torrentFilesScreen")) {
        Box(modifier = Modifier.weight(1f)) {
            val info = state.torrentFiles
            when {
                state.torrentFilesFailed -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.torrent_files_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                info == null || info.isResolving || state.torrentFilesLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp).testTag("torrentFilesLoading"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            text = info?.torrentName?.ifBlank { state.pickedTorrentTitle } ?: state.pickedTorrentTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = BrandColors.ColorFgPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        Text(
                            text = stringResource(R.string.torrent_resolving),
                            style = MaterialTheme.typography.bodySmall,
                            color = BrandColors.ColorFgSecondary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                else -> {
                    val supportedPaths = info.entries.filter { it.supported }.map { it.path }
                    val allSelected = supportedPaths.isNotEmpty() && supportedPaths.all { it in state.selectedPaths }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = info.torrentName.ifBlank { state.pickedTorrentTitle },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandColors.ColorFgPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = BrandSpacing.Space4, vertical = 8.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = { callbacks.onToggleAllPaths(it) },
                                modifier = Modifier.testTag("torrentSelectAll"),
                            )
                            Text(
                                text = stringResource(R.string.torrent_select_all),
                                color = BrandColors.ColorFgPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${state.selectedPaths.size}/${supportedPaths.size}",
                                color = BrandColors.ColorFgSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = BrandSpacing.Space4),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(info.entries, key = { _, entry -> entry.path }) { index, entry ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(BrandColors.ColorBgCard)
                                            .clickable(enabled = entry.supported) { callbacks.onTogglePath(entry.path) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("torrentEntry-$index"),
                                ) {
                                    Checkbox(
                                        checked = entry.path in state.selectedPaths,
                                        onCheckedChange = null,
                                        enabled = entry.supported,
                                    )
                                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                                        Text(
                                            text = entry.path.substringAfterLast('/'),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color =
                                                if (entry.supported) {
                                                    BrandColors.ColorFgPrimary
                                                } else {
                                                    BrandColors.ColorFgTertiary
                                                },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val folder = entry.path.substringBeforeLast('/', "")
                                        Text(
                                            text = if (folder.isBlank()) formatTorrentSize(entry.sizeBytes) else folder,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BrandColors.ColorFgSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.errorKind != null) {
            Box(modifier = Modifier.padding(horizontal = BrandSpacing.Space4, vertical = 4.dp)) {
                AddTrackErrorItem(state.errorKind)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(BrandSpacing.Space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = callbacks.onBack,
                enabled = !state.submittingTorrent,
                modifier = Modifier.testTag("torrentFilesCancel"),
            ) {
                Text(stringResource(R.string.torrent_cancel), color = BrandColors.ColorFgPrimary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = callbacks.onSubmitTorrent,
                enabled = state.selectedPaths.isNotEmpty() && !state.submittingTorrent,
                modifier = Modifier.weight(1f).testTag("torrentFilesSubmit"),
            ) {
                if (state.submittingTorrent) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.torrent_submitting),
                        modifier = Modifier.padding(start = 8.dp),
                        color = Color.White,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.torrent_download_selected, state.selectedPaths.size),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioUploadMetaScreen(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    if (state.draftsAllSaved) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp).testTag("uploadSavedScreen"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF1DB954),
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = stringResource(R.string.upload_saved),
                style = MaterialTheme.typography.titleMedium,
                color = BrandColors.ColorFgPrimary,
                modifier = Modifier.padding(top = 16.dp),
            )
            Button(
                onClick = callbacks.onDoneDrafts,
                modifier = Modifier.padding(top = 24.dp).testTag("uploadDoneButton"),
            ) {
                Text(stringResource(R.string.upload_done), color = Color.White)
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().testTag("audioUploadMetaScreen")) {
        LazyColumn(
            contentPadding = PaddingValues(BrandSpacing.Space4),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(state.drafts, key = { it.key }) { draft ->
                AudioDraftCard(draft = draft, saving = state.draftsSaving, callbacks = callbacks)
            }
        }

        if (state.errorKind != null) {
            Box(modifier = Modifier.padding(horizontal = BrandSpacing.Space4)) {
                AddTrackErrorItem(state.errorKind)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(BrandSpacing.Space4),
        ) {
            val hasFailedUpload = state.drafts.any { it.fileId == null && it.errorKind != null }
            if (hasFailedUpload) {
                TextButton(
                    onClick = callbacks.onRetryFailedUploads,
                    enabled = state.drafts.none { it.uploading },
                    modifier = Modifier.testTag("retryFailedUploads"),
                ) {
                    Text(stringResource(R.string.upload_track_retry), color = BrandColors.ColorFgAccent)
                }
            }
            Button(
                onClick = callbacks.onSaveDraftSongs,
                enabled =
                    !state.draftsSaving &&
                        state.drafts.any { it.fileId != null && it.songId == null && it.title.isNotBlank() },
                modifier = Modifier.weight(1f).testTag("uploadMetaSave"),
            ) {
                if (state.draftsSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.upload_saving),
                        modifier = Modifier.padding(start = 8.dp),
                        color = Color.White,
                    )
                } else {
                    Text(stringResource(R.string.upload_add_tracks), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AudioDraftCard(
    draft: AudioDraftUi,
    saving: Boolean,
    callbacks: AddTrackCallbacks,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(BrandColors.ColorBgCard)
                .padding(14.dp),
    ) {
        Text(
            text = draft.fileName,
            style = MaterialTheme.typography.labelMedium,
            color = BrandColors.ColorFgSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (draft.fileId == null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                if (draft.uploading) {
                    Text(
                        text = stringResource(R.string.upload_pending_file, draft.progressPercent),
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandColors.ColorFgSecondary,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { draft.progressPercent / 100f },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            top = 6.dp,
                        ).height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                color = BrandColors.ColorFgAccent,
            )
        }
        if (draft.errorKind != null) {
            Text(
                text = errorText(draft.errorKind),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        OutlinedTextField(
            value = draft.title,
            onValueChange = { callbacks.onDraftTitleChange(draft.key, it) },
            label = { Text(stringResource(R.string.track_title_label)) },
            singleLine = true,
            enabled = draft.fileId != null && !saving,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("uploadTitleField"),
        )

        if (draft.artists.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            ) {
                draft.artists.forEach { artist ->
                    InputChip(
                        selected = true,
                        onClick = { callbacks.onRemoveDraftArtist(draft.key, artist.uuid) },
                        label = { Text(artist.name) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                    )
                }
            }
        }

        OutlinedTextField(
            value = draft.artistQuery,
            onValueChange = { callbacks.onDraftArtistQueryChange(draft.key, it) },
            label = { Text(stringResource(R.string.artist_search_label)) },
            singleLine = true,
            enabled = draft.fileId != null && !saving,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("uploadArtistField"),
        )
        if (draft.artistSuggestions.isNotEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BrandColors.ColorBgAccent),
            ) {
                draft.artistSuggestions.take(5).forEach { artist ->
                    Text(
                        text = artist.name,
                        color = BrandColors.ColorFgPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { callbacks.onAddDraftArtist(draft.key, artist) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun TorrentJobDetailsScreen(
    state: AddTrackUiState,
    callbacks: AddTrackCallbacks,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val job = state.job

    if (job == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.testTag("jobDetailsLoading"))
        }
        return
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(BrandSpacing.Space4)
                .testTag("torrentJobDetailsScreen"),
    ) {
        Text(
            text = job.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = BrandColors.ColorFgPrimary,
        )
        Text(
            text = job.status,
            style = MaterialTheme.typography.bodyMedium,
            color = BrandColors.ColorFgSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        val fraction =
            if (job.totalBytes >
                0L
            ) {
                (job.downloadedBytes.toFloat() / job.totalBytes).coerceIn(0f, 1f)
            } else {
                0f
            }
        LinearProgressIndicator(
            progress = { fraction },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            color = BrandColors.ColorFgAccent,
        )
        Text(
            text = "${formatTorrentSize(job.downloadedBytes)} / ${formatTorrentSize(job.totalBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = BrandColors.ColorFgSecondary,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (job.error.isNotBlank()) {
            Text(
                text = job.error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 16.dp).horizontalScroll(rememberScrollState()),
        ) {
            if (!job.isTerminal || job.isPaused) {
                Button(
                    onClick = callbacks.onToggleJobPause,
                    enabled = !state.jobBusy,
                    modifier = Modifier.testTag("jobPauseResume"),
                ) {
                    Text(
                        text = stringResource(if (job.isPaused) R.string.torrent_resume else R.string.torrent_pause),
                        color = Color.White,
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val magnet = callbacks.onLoadMagnet()
                        if (!magnet.isNullOrBlank()) {
                            clipboard.setText(AnnotatedString(magnet))
                            Toast
                                .makeText(
                                    context,
                                    context.getString(R.string.torrent_magnet_copied),
                                    Toast.LENGTH_SHORT,
                                ).show()
                        }
                    }
                },
                modifier = Modifier.testTag("jobCopyMagnet"),
            ) {
                Text(stringResource(R.string.torrent_copy_magnet), color = BrandColors.ColorFgPrimary)
            }
            OutlinedButton(onClick = callbacks.onRequestDeleteJob, modifier = Modifier.testTag("jobDelete")) {
                Text(stringResource(R.string.torrent_delete), color = MaterialTheme.colorScheme.error)
            }
        }

        if (state.jobActionError) {
            Text(
                text = stringResource(R.string.add_track_error_torrent_upload),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        TorrentJobFilesSection(job)
    }

    if (state.deleteConfirmVisible) {
        AlertDialog(
            onDismissRequest = callbacks.onCancelDeleteJob,
            containerColor = BrandColors.ColorBgSecondary,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.torrent_delete_title), color = BrandColors.ColorFgPrimary) },
            text = {
                Text(
                    stringResource(R.string.torrent_delete_message),
                    color = BrandColors.ColorFgSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = callbacks.onConfirmDeleteJob, modifier = Modifier.testTag("jobDeleteConfirm")) {
                    Text(stringResource(R.string.torrent_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = callbacks.onCancelDeleteJob) {
                    Text(stringResource(R.string.torrent_cancel), color = BrandColors.ColorFgPrimary)
                }
            },
        )
    }
}

@Composable
private fun TorrentJobFilesSection(job: TorrentJobSummary) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.torrent_files_section),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = BrandColors.ColorFgPrimary,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        HorizontalDivider(color = BrandColors.ColorBorder)

        when {
            job.imported.isNotEmpty() -> {
                job.imported.forEach { file ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Text(
                            text = (file.torrentPath.ifBlank { file.filePath }).substringAfterLast('/'),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BrandColors.ColorFgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                if (file.status == "ok") {
                                    stringResource(R.string.torrent_status_ok)
                                } else {
                                    file.status + if (file.error.isNotBlank()) ": ${file.error}" else ""
                                },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (file.status == "ok") Color(0xFF1DB954) else BrandColors.ColorFgSecondary,
                        )
                    }
                }
            }

            job.files.isNotEmpty() -> {
                job.files.forEach { file ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            text = file.path.substringAfterLast('/'),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BrandColors.ColorFgPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${formatTorrentSize(file.downloadedBytes)} / ${formatTorrentSize(file.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandColors.ColorFgSecondary,
                        )
                    }
                }
            }
        }
    }
}
