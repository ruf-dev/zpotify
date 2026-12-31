@file:Suppress("ComplexCondition", "MagicNumber")

package ru.zpotify.feature.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.zpotify.core.data.FavoriteArtist
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

@Suppress("LongMethod")
@Composable
internal fun EditPlaylistDialog(
    state: PlaylistUiState,
    actions: PlaylistActions,
    onDismiss: () -> Unit,
) {
    val playlist = state.metadata ?: return
    var name by rememberSaveable(playlist.uuid) { mutableStateOf(playlist.name) }
    var description by rememberSaveable(playlist.uuid) { mutableStateOf(playlist.description.orEmpty()) }
    var year by rememberSaveable(playlist.uuid) { mutableStateOf(playlist.year?.toString().orEmpty()) }
    var isPublic by rememberSaveable(playlist.uuid) { mutableStateOf(playlist.isPublic) }
    val initialTick = remember { state.managementSuccessTick }
    LaunchedEffect(state.managementSuccessTick) { if (state.managementSuccessTick != initialTick) onDismiss() }
    AlertDialog(
        onDismissRequest = { if (!state.managementPending) onDismiss() },
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                stringResource(R.string.edit_playlist),
                color = BrandColors.ColorFgPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.edit_name)) },
                    enabled = !state.managementPending,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editPlaylistName"),
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.edit_description)) },
                    maxLines = 3,
                    enabled = !state.managementPending,
                    modifier = Modifier.fillMaxWidth().testTag("editPlaylistDescription"),
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                OutlinedTextField(
                    value = year,
                    onValueChange = { year = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.edit_year)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !state.managementPending,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editPlaylistYear"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = PlaylistSizes.TouchTarget),
                ) {
                    Text(
                        stringResource(R.string.reorder_tracks_mode),
                        color = BrandColors.ColorFgPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.reorderEnabled,
                        onCheckedChange = { actions.onSetReorderEnabled(it) },
                        modifier = Modifier.testTag("editPlaylistReorderSwitch"),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = PlaylistSizes.TouchTarget),
                ) {
                    Text(
                        stringResource(R.string.public_playlist),
                        color = BrandColors.ColorFgPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = isPublic,
                        onCheckedChange = { isPublic = it },
                        enabled = !state.managementPending,
                        modifier = Modifier.testTag("editPlaylistPublicSwitch"),
                    )
                }
                if (state.managementError) {
                    Text(
                        stringResource(R.string.management_error),
                        color = BrandColors.ColorError,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { actions.onUpdatePlaylist(name, description, isPublic, year.toIntOrNull()) },
                enabled =
                    name.isNotBlank() && !state.managementPending && (year.isBlank() || year.toIntOrNull() != null),
                modifier = Modifier.testTag("editPlaylistSave"),
            ) {
                if (state.managementPending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.save), color = BrandColors.ColorFgAccent)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.managementPending,
                modifier = Modifier.testTag("editPlaylistCancel"),
            ) {
                Text(stringResource(R.string.cancel), color = BrandColors.ColorFgSecondary)
            }
        },
    )
}

@Composable
internal fun AddTracksDialog(
    state: PlaylistUiState,
    actions: PlaylistActions,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val initialTick = remember { state.managementSuccessTick }
    LaunchedEffect(state.managementSuccessTick) { if (state.managementSuccessTick != initialTick) onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                stringResource(R.string.add_tracks),
                color = BrandColors.ColorFgPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        actions.onSearchCandidates(it)
                    },
                    label = { Text(stringResource(R.string.search_tracks)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("addTracksSearchInput"),
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
                ActionFeedback(state, actions)
                if (state.addCandidatesLoading) {
                    Box(Modifier.fillMaxWidth().padding(BrandSpacing.Space3), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = BrandColors.ColorFgAccent,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                if (state.addCandidatesError) {
                    TextButton(onClick = { actions.onSearchCandidates(query) }) {
                        Text(stringResource(R.string.retry), color = BrandColors.ColorFgAccent)
                    }
                }
                if (
                    query.trim().length >= 2 && !state.addCandidatesLoading && !state.addCandidatesError &&
                    state.addCandidates.isEmpty()
                ) {
                    Text(
                        stringResource(R.string.no_results),
                        color = BrandColors.ColorFgSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                LazyColumn {
                    items(state.addCandidates, key = { it.id }) { song ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PlaylistSizes.TouchTarget)
                                    .clickable {
                                        if (state.songs.none { it.id == song.id }) {
                                            actions.onToggleSelectAddCandidate(song)
                                        }
                                    },
                        ) {
                            Checkbox(
                                checked = song.id in state.selectedAddIds,
                                onCheckedChange = { actions.onToggleSelectAddCandidate(song) },
                                enabled = state.songs.none { it.id == song.id },
                                modifier = Modifier.testTag("addCandidateCheck-${song.id}"),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    color = BrandColors.ColorFgPrimary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                )
                                Text(
                                    song.artists.joinToString { it.name },
                                    color = BrandColors.ColorFgSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                )
                            }
                            TextButton(
                                onClick = { actions.onAddTrack(song) },
                                enabled = song.id !in state.addingSongIds,
                                modifier = Modifier.testTag("addCandidate-${song.id}"),
                            ) {
                                Text(stringResource(R.string.add), color = BrandColors.ColorFgAccent)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = actions.onAddSelectedTracks,
                    enabled = state.selectedAddIds.isNotEmpty() && !state.batchAddingTracks,
                    modifier = Modifier.testTag("addSelectedTracksButton"),
                ) {
                    if (state.batchAddingTracks) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BrandColors.ColorFgAccent,
                        )
                    } else {
                        Text(
                            stringResource(R.string.add_selected, state.selectedAddIds.size),
                            color =
                                if (state.selectedAddIds.isNotEmpty()) {
                                    BrandColors.ColorFgAccent
                                } else {
                                    BrandColors.ColorFgDisabled
                                },
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("addTracksCancel")) {
                    Text(stringResource(R.string.close_dialog), color = BrandColors.ColorFgSecondary)
                }
            }
        },
    )
}

@Suppress("LongMethod")
@Composable
internal fun EditTrackDialog(
    state: PlaylistUiState,
    song: FavoriteSong,
    actions: PlaylistActions,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable(song.id) { mutableStateOf(song.title) }
    var artistQuery by rememberSaveable(song.id) { mutableStateOf("") }
    val selectedArtists =
        remember(song.id) {
            mutableStateListOf<FavoriteArtist>().apply { addAll(song.artists) }
        }
    val initialTick = remember { state.managementSuccessTick }
    LaunchedEffect(state.managementSuccessTick) { if (state.managementSuccessTick != initialTick) onDismiss() }
    AlertDialog(
        onDismissRequest = { if (!state.managementPending) onDismiss() },
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                stringResource(R.string.edit_track),
                color = BrandColors.ColorFgPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.song_title_label)) },
                    enabled = !state.managementPending,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editTrackTitle"),
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                Text(
                    stringResource(R.string.artists_label),
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
                selectedArtists.forEach { artist ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            artist.name,
                            modifier = Modifier.weight(1f),
                            color = BrandColors.ColorFgPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                        IconButton(
                            onClick = { if (selectedArtists.size > 1) selectedArtists.remove(artist) },
                            enabled = selectedArtists.size > 1 && !state.managementPending,
                            modifier = Modifier.testTag("removeTrackArtist-${artist.uuid}"),
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = null,
                                tint = BrandColors.ColorFgSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(BrandSpacing.Space2))
                OutlinedTextField(
                    value = artistQuery,
                    onValueChange = {
                        artistQuery = it
                        actions.onSearchArtists(it)
                    },
                    label = { Text(stringResource(R.string.search_artists_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editTrackArtistSearch"),
                )
                LazyColumn {
                    items(
                        items =
                            state.artistSuggestions.filter { cand ->
                                selectedArtists.none { it.uuid == cand.uuid }
                            },
                        key = { it.uuid },
                    ) { candidate ->
                        TextButton(
                            onClick = {
                                selectedArtists.add(candidate)
                                artistQuery = ""
                                actions.onSearchArtists("")
                            },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag("trackArtistSuggestion-${candidate.uuid}"),
                        ) {
                            Text(
                                candidate.name,
                                modifier = Modifier.weight(1f),
                                color = BrandColors.ColorFgAccent,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (state.managementError) {
                    Text(
                        stringResource(R.string.management_error),
                        color = BrandColors.ColorError,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { actions.onUpdateTrack(song.id, title, selectedArtists.map { it.uuid }) },
                enabled = title.isNotBlank() && selectedArtists.isNotEmpty() && !state.managementPending,
                modifier = Modifier.testTag("editTrackSave"),
            ) {
                if (state.managementPending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.save), color = BrandColors.ColorFgAccent)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.managementPending,
                modifier = Modifier.testTag("editTrackCancel"),
            ) {
                Text(stringResource(R.string.cancel), color = BrandColors.ColorFgSecondary)
            }
        },
    )
}

@Composable
internal fun PickPlaylistDialog(
    state: PlaylistUiState,
    song: FavoriteSong,
    actions: PlaylistActions,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("addToPlaylistDialog"),
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                stringResource(R.string.add_to_playlist),
                color = BrandColors.ColorFgPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(Modifier.heightIn(max = 400.dp)) {
                ActionFeedback(state, actions)
                if (state.pickerLoading) {
                    CircularProgressIndicator(color = BrandColors.ColorFgAccent)
                }
                if (state.pickerError) {
                    TextButton(onClick = actions.onLoadPicker) {
                        Text(stringResource(R.string.retry), color = BrandColors.ColorFgAccent)
                    }
                }
                if (!state.pickerLoading && !state.pickerError && state.pickerPlaylists.isEmpty()) {
                    Text(stringResource(R.string.no_editable_playlists), color = BrandColors.ColorFgSecondary)
                }
                LazyColumn {
                    items(state.pickerPlaylists, key = { it.uuid }) { playlist ->
                        TextButton(
                            onClick = { actions.onPickPlaylist(playlist.uuid, song) },
                            enabled = song.id !in state.addingSongIds,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PlaylistSizes.TouchTarget)
                                    .testTag("pickPlaylist-${playlist.uuid}"),
                        ) {
                            Text(playlist.name, color = BrandColors.ColorFgPrimary, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("pickPlaylistCancel")) {
                Text(stringResource(R.string.cancel), color = BrandColors.ColorFgSecondary)
            }
        },
    )
}

@Composable
internal fun DetailFeedbackOverlay(
    state: PlaylistUiState,
    actions: PlaylistActions,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement =
            androidx.compose.foundation.layout.Arrangement
                .spacedBy(BrandSpacing.Space2),
    ) {
        ActionFeedback(state, actions)
        if (state.likeErrorIds.isNotEmpty()) {
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .background(BrandColors.ColorBgSecondary)
                        .border(1.dp, BrandColors.ColorError, RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                        .testTag("playlistLikeError"),
            ) {
                Text(
                    stringResource(R.string.like_mutation_error),
                    color = BrandColors.ColorError,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        state.feedbackMessageRes?.let { resId ->
            LaunchedEffect(resId) {
                delay(2800)
                actions.onDismissFeedback()
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .background(BrandColors.ColorBgSecondary)
                        .border(1.dp, BrandColors.ColorFgAccent, RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                        .testTag("playlistFeedbackMessage"),
            ) {
                Text(
                    stringResource(resId),
                    color = BrandColors.ColorFgPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
internal fun ActionFeedback(
    state: PlaylistUiState,
    actions: PlaylistActions,
) {
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement =
            androidx.compose.foundation.layout.Arrangement
                .spacedBy(BrandSpacing.Space2),
    ) {
        state.actionNotice?.let { name ->
            LaunchedEffect(name) {
                delay(2500)
                actions.onDismissNotice()
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .background(BrandColors.ColorBgSecondary)
                        .border(1.dp, BrandColors.ColorFgAccent, RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                        .testTag("actionNotice"),
            ) {
                Text(
                    stringResource(R.string.added_to, name),
                    color = BrandColors.ColorFgPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (state.actionError) {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .background(BrandColors.ColorBgSecondary)
                        .border(1.dp, BrandColors.ColorError, RoundedCornerShape(BrandShape.BorderRadiusPill))
                        .padding(start = BrandSpacing.Space4)
                        .testTag("actionError"),
            ) {
                Text(stringResource(R.string.management_error), color = BrandColors.ColorError)
                TextButton(onClick = actions.onDismissActionError) {
                    Text(stringResource(R.string.dismiss), color = BrandColors.ColorFgSecondary)
                }
            }
        }
    }
}
