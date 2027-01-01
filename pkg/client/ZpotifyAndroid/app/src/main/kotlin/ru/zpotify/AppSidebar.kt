@file:Suppress("MagicNumber")

package ru.zpotify

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.uuidToSeed
import ru.zpotify.core.designsystem.R as DesignR

@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSidebarContent(
    onClose: () -> Unit,
    onHome: () -> Unit,
    onDownloads: () -> Unit,
    onMyAlbums: () -> Unit,
    onMyPlaylists: () -> Unit,
    onSettings: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit = {},
    onAddTrack: () -> Unit = {},
    viewModel: LibraryDrawerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    fun closeThen(action: () -> Unit) {
        onClose()
        action()
    }

    LaunchedEffect(state.createdPlaylistUuid) {
        val uuid = state.createdPlaylistUuid ?: return@LaunchedEffect
        showCreateDialog = false
        viewModel.consumeCreatedPlaylist()
        closeThen { onOpenPlaylist(uuid) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        color = BrandColors.ColorBgSecondary,
        contentColor = BrandColors.ColorFgPrimary,
        shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { closeThen(onHome) }
                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space3),
            ) {
                Image(
                    painter = painterResource(DesignR.drawable.ic_zpotify_logo),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = stringResource(R.string.shell_brand_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = BrandColors.ColorFgPrimary,
                    modifier = Modifier.padding(start = BrandSpacing.Space3),
                )
            }

            Column(modifier = Modifier.padding(horizontal = BrandSpacing.Space2)) {
                DrawerNavRow(Icons.Filled.Home, stringResource(R.string.shell_drawer_home), "drawerHome") {
                    closeThen(onHome)
                }
                DrawerNavRow(
                    Icons.Filled.Download,
                    stringResource(R.string.shell_drawer_downloads),
                    "drawerDownloads",
                ) {
                    closeThen(onDownloads)
                }
                DrawerNavRow(
                    Icons.Filled.Favorite,
                    stringResource(R.string.shell_drawer_my_albums),
                    "drawerMyAlbums",
                ) {
                    closeThen(onMyAlbums)
                }
                DrawerNavRow(
                    Icons.AutoMirrored.Filled.List,
                    stringResource(R.string.shell_drawer_my_playlists),
                    "drawerMyPlaylists",
                ) {
                    closeThen(onMyPlaylists)
                }
                DrawerNavRow(
                    Icons.Filled.Settings,
                    stringResource(R.string.shell_drawer_settings),
                    "drawerSettings",
                ) {
                    closeThen(onSettings)
                }
            }

            LazyColumn(modifier = Modifier.weight(1f)) {
                if (state.artists.isNotEmpty()) {
                    item(key = "drawer-artists-header") {
                        Text(
                            text = stringResource(R.string.shell_drawer_artists),
                            style = MaterialTheme.typography.labelMedium,
                            color = BrandColors.ColorFgTertiary,
                            modifier =
                                Modifier.padding(
                                    horizontal = BrandSpacing.Space4,
                                    vertical = BrandSpacing.Space2,
                                ),
                        )
                    }
                    items(state.artists, key = { "drawer-artist-${it.uuid}" }) { artist ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { closeThen { onOpenArtist(artist.uuid) } }
                                    .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                                    .testTag("drawerArtist-${artist.uuid}"),
                        ) {
                            CoverWithFallback(
                                coverUrl = null,
                                seed = uuidToSeed(artist.uuid),
                                name = artist.name,
                                modifier = Modifier.size(36.dp).clip(CircleShape),
                            )
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = BrandColors.ColorFgPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = BrandSpacing.Space3),
                            )
                        }
                    }
                }

                item(key = "drawer-library-header") {
                    HorizontalDivider(
                        color = BrandColors.ColorBorder,
                        modifier = Modifier.padding(vertical = BrandSpacing.Space2),
                    )
                    Text(
                        text = stringResource(R.string.shell_drawer_library),
                        style = MaterialTheme.typography.labelMedium,
                        color = BrandColors.ColorFgTertiary,
                        modifier = Modifier.padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2),
                    )
                }

                when {
                    state.loading && state.playlists.isEmpty() -> {
                        items(count = 4, key = { "drawer-skeleton-$it" }) {
                            ShimmerBlock(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2),
                            )
                        }
                    }

                    state.error -> {
                        item(key = "drawer-error") {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.refresh()
                                        }.padding(BrandSpacing.Space4),
                            ) {
                                Text(
                                    text = stringResource(R.string.shell_drawer_retry),
                                    color = BrandColors.ColorFgAccent,
                                )
                            }
                        }
                    }

                    state.playlists.isEmpty() -> {
                        item(key = "drawer-empty") {
                            Text(
                                text = stringResource(R.string.shell_drawer_no_playlists),
                                style = MaterialTheme.typography.bodySmall,
                                color = BrandColors.ColorFgSecondary,
                                modifier = Modifier.padding(BrandSpacing.Space4),
                            )
                        }
                    }

                    else -> {
                        items(state.playlists, key = { it.uuid }) { playlist ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clickable {
                                            closeThen { onOpenPlaylist(playlist.uuid) }
                                        }.padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space2)
                                        .testTag("drawerPlaylist-${playlist.uuid}"),
                            ) {
                                CoverWithFallback(
                                    coverUrl = viewModel.artworkUrl(playlist.coverPath),
                                    seed = uuidToSeed(playlist.uuid),
                                    collectionUuid = playlist.uuid,
                                    name = playlist.name,
                                    modifier = Modifier.size(40.dp),
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = BrandSpacing.Space3)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrandColors.ColorFgPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    playlist.songCount?.let { count ->
                                        Text(
                                            text =
                                                androidx.compose.ui.res.pluralStringResource(
                                                    R.plurals.drawer_song_count,
                                                    count,
                                                    count,
                                                ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BrandColors.ColorFgSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { showCreateDialog = true }
                        .padding(horizontal = BrandSpacing.Space4)
                        .testTag("drawerCreatePlaylist"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = BrandColors.ColorFgAccent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.shell_create_playlist),
                    color = BrandColors.ColorFgAccent,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = BrandSpacing.Space3),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BrandSpacing.Space4, vertical = BrandSpacing.Space3)
                        .border(
                            width = 1.dp,
                            color = BrandColors.ColorBorderBright,
                            shape = RoundedCornerShape(percent = 50),
                        ).clickable(onClick = onAddTrack)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("drawerAddTrack"),
            ) {
                Surface(
                    color = BrandColors.ColorBgAccent,
                    contentColor = BrandColors.ColorFgPrimary,
                    shape = CircleShape,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.shell_drawer_create),
                        tint = BrandColors.ColorFgPrimary,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.shell_drawer_create),
                    color = BrandColors.ColorFgPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = BrandSpacing.Space3),
                )
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            state = state,
            onDismiss = { if (!state.creating) showCreateDialog = false },
            onCreate = { name, desc, isPublic -> viewModel.createPlaylist(name, desc, isPublic) },
        )
    }
}

@Composable
private fun DrawerNavRow(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = BrandSpacing.Space3)
                .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = BrandColors.ColorFgSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = BrandColors.ColorFgPrimary,
            modifier = Modifier.padding(start = BrandSpacing.Space3),
        )
    }
}

@Composable
private fun CreatePlaylistDialog(
    state: DrawerUiState,
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var isPublic by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BrandColors.ColorBgSecondary,
        shape = RoundedCornerShape(24.dp),
        title = { Text(stringResource(R.string.shell_create_playlist_title), color = BrandColors.ColorFgPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.shell_create_playlist_name)) },
                    enabled = !state.creating,
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().testTag("createPlaylistNameField"),
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.shell_create_playlist_desc)) },
                    enabled = !state.creating,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().testTag("createPlaylistDescriptionField"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = BrandSpacing.Space3),
                ) {
                    Text(
                        text = stringResource(R.string.shell_create_playlist_public),
                        color = BrandColors.ColorFgPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = isPublic,
                        onCheckedChange = { isPublic = it },
                        enabled = !state.creating,
                        modifier = Modifier.testTag("createPlaylistPublicSwitch"),
                    )
                }
                if (state.createError) {
                    Text(
                        text = stringResource(R.string.shell_create_playlist_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = BrandSpacing.Space2),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, description, isPublic) },
                enabled = name.isNotBlank() && !state.creating,
                modifier = Modifier.testTag("createPlaylistConfirm"),
            ) {
                if (state.creating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.shell_create_playlist_confirm), color = BrandColors.ColorFgAccent)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.creating,
                modifier = Modifier.testTag("createPlaylistCancel"),
            ) {
                Text(stringResource(R.string.shell_create_playlist_cancel), color = BrandColors.ColorFgSecondary)
            }
        },
    )
}
