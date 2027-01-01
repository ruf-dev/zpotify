@file:Suppress("LongParameterList", "LongMethod", "TooManyFunctions")

package ru.zpotify.feature.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ru.zpotify.core.data.FavoritePlaylist
import ru.zpotify.core.data.SearchArtist
import ru.zpotify.core.data.SearchHistoryItem
import ru.zpotify.core.data.SearchResults
import ru.zpotify.core.data.SearchSectionFilter
import ru.zpotify.core.data.SearchTrack
import ru.zpotify.designsystem.CoverWithFallback
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ShimmerBlock
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.designsystem.tokens.BrandTypography
import ru.zpotify.designsystem.uuidToSeed

@Composable
internal fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = BrandSpacing.SpaceLg, vertical = BrandSpacing.SpaceMd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceSm),
    ) {
        IconButton(
            onClick = onBack,
            modifier =
                Modifier
                    .size(SearchSizes.TouchTarget)
                    .testTag("searchBack"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.search_back),
                tint = BrandColors.ColorFgPrimary,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier =
                Modifier
                    .weight(1f)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .testTag("searchInput"),
            placeholder = {
                Text(
                    text = stringResource(R.string.search_input_placeholder),
                    color = BrandColors.ColorFgTertiary,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = BrandColors.ColorFgSecondary,
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier =
                            Modifier
                                .size(SearchSizes.TouchTarget)
                                .testTag("searchClear"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.search_clear),
                            tint = BrandColors.ColorFgSecondary,
                            modifier = Modifier.size(SearchSizes.IconSmall),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(BrandShape.BorderRadiusPill),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = BrandColors.ColorBgSecondary,
                    unfocusedContainerColor = BrandColors.ColorBgSecondary,
                    focusedTextColor = BrandColors.ColorFgPrimary,
                    unfocusedTextColor = BrandColors.ColorFgPrimary,
                    cursorColor = BrandColors.ColorFgAccent,
                    focusedBorderColor = BrandColors.ColorAccentBorder,
                    unfocusedBorderColor = BrandColors.ColorBorder,
                ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        onSubmit()
                        keyboardController?.hide()
                    },
                ),
        )
    }
}

@Composable
internal fun SearchFilterChips(
    selectedFilter: SearchSectionFilter?,
    onFilterSelect: (SearchSectionFilter?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = BrandSpacing.SpaceLg, vertical = BrandSpacing.SpaceXs),
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchFilterChip(
            label = stringResource(R.string.search_filter_all),
            selected = selectedFilter == null,
            onClick = { onFilterSelect(null) },
            testTag = "searchFilterAll",
        )
        SearchSectionFilter.entries.forEach { filter ->
            val labelRes =
                when (filter) {
                    SearchSectionFilter.Tracks -> R.string.search_section_tracks
                    SearchSectionFilter.Artists -> R.string.search_section_artists
                    SearchSectionFilter.Albums -> R.string.search_section_albums
                    SearchSectionFilter.Playlists -> R.string.search_section_playlists
                }
            SearchFilterChip(
                label = stringResource(labelRes),
                selected = selectedFilter == filter,
                onClick = { onFilterSelect(filter) },
                testTag = "searchFilter_${filter.name}",
            )
        }
    }
}

@Composable
private fun SearchFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val reducedMotion = LocalReducedMotion.current
    val background by
        animateColorAsState(
            targetValue = if (selected) BrandColors.ColorAccentDim else Color.Transparent,
            animationSpec = motionSpec(reducedMotion, ZpotifyMotion.QUICK),
            label = "searchChipBackground",
        )
    val borderColor by
        animateColorAsState(
            targetValue = if (selected) BrandColors.ColorAccentBorder else BrandColors.ColorBorder,
            animationSpec = motionSpec(reducedMotion, ZpotifyMotion.QUICK),
            label = "searchChipBorder",
        )
    val textColor by
        animateColorAsState(
            targetValue = if (selected) BrandColors.ColorFgPrimary else BrandColors.ColorFgSecondary,
            animationSpec = motionSpec(reducedMotion, ZpotifyMotion.QUICK),
            label = "searchChipText",
        )
    val shape = RoundedCornerShape(BrandShape.BorderRadiusPill)
    Box(
        modifier =
            Modifier
                .testTag(testTag)
                .clip(shape)
                .background(background)
                .border(SearchSizes.Hairline, borderColor, shape)
                .clickable(onClick = onClick)
                .heightIn(min = SearchSizes.TrackRowMinHeight)
                .padding(horizontal = BrandSpacing.SpaceLg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = BrandTypography.FontSizeMd),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    count: Int,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = BrandSpacing.SpaceSm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceSm),
    ) {
        Text(
            text = title.uppercase(),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = SearchSizes.SectionLetterSpacing,
        )
        Text(
            text = count.toString(),
            color = BrandColors.ColorFgDisabled,
            style = MaterialTheme.typography.labelSmall,
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(SearchSizes.Hairline)
                    .background(BrandColors.ColorBorder),
        )
    }
}

internal fun LazyListScope.searchResultsSections(
    results: SearchResults,
    currentSongId: Long?,
    isPlaying: Boolean,
    artworkUrl: (String?) -> String?,
    onTrackClick: (SearchTrack) -> Unit,
    onTrackContainerClick: (SearchTrack) -> Unit,
    onAlbumClick: (FavoritePlaylist) -> Unit,
    onPlaylistClick: (FavoritePlaylist) -> Unit,
    onArtistClick: (SearchArtist) -> Unit,
) {
    if (results.tracks.isNotEmpty()) {
        item(key = "tracks-header", contentType = "sectionHeader") {
            SectionHeader(title = stringResource(R.string.search_section_tracks), count = results.tracks.size)
        }
        items(
            items = results.tracks,
            key = { "track-${it.song.id}" },
            contentType = { "track" },
        ) { track ->
            SearchTrackRow(
                track = track,
                isCurrent = currentSongId == track.song.id,
                isPlaying = isPlaying,
                artworkUrl = artworkUrl,
                onClick = { onTrackClick(track) },
                onContainerClick = { onTrackContainerClick(track) },
            )
        }
        item(key = "tracks-spacer") { Spacer(Modifier.height(BrandSpacing.SpaceLg)) }
    }
    if (results.artists.isNotEmpty()) {
        item(key = "artists-header", contentType = "sectionHeader") {
            SectionHeader(title = stringResource(R.string.search_section_artists), count = results.artists.size)
        }
        items(
            items = results.artists.chunked(GRID_COLUMNS),
            key = { chunk -> "artists-row-${chunk.first().uuid}" },
            contentType = { "artistRow" },
        ) { rowItems ->
            GridPairRow(
                items = rowItems,
                content = { artist ->
                    SearchArtistCard(
                        artist = artist,
                        artworkUrl = artworkUrl,
                        onClick = { onArtistClick(artist) },
                    )
                },
            )
        }
        item(key = "artists-spacer") { Spacer(Modifier.height(BrandSpacing.SpaceLg)) }
    }
    if (results.albums.isNotEmpty()) {
        item(key = "albums-header", contentType = "sectionHeader") {
            SectionHeader(title = stringResource(R.string.search_section_albums), count = results.albums.size)
        }
        items(
            items = results.albums.chunked(GRID_COLUMNS),
            key = { chunk -> "albums-row-${chunk.first().uuid}" },
            contentType = { "albumRow" },
        ) { rowItems ->
            GridPairRow(
                items = rowItems,
                content = { album ->
                    SearchCollectionCard(
                        item = album,
                        subtitle =
                            album.artists
                                .joinToString(", ") { it.name }
                                .takeIf { it.isNotBlank() },
                        artworkUrl = artworkUrl,
                        onClick = { onAlbumClick(album) },
                        testTag = "searchAlbum_${album.uuid}",
                    )
                },
            )
        }
        item(key = "albums-spacer") { Spacer(Modifier.height(BrandSpacing.SpaceLg)) }
    }
    if (results.playlists.isNotEmpty()) {
        item(key = "playlists-header", contentType = "sectionHeader") {
            SectionHeader(title = stringResource(R.string.search_section_playlists), count = results.playlists.size)
        }
        items(
            items = results.playlists.chunked(GRID_COLUMNS),
            key = { chunk -> "playlists-row-${chunk.first().uuid}" },
            contentType = { "playlistRow" },
        ) { rowItems ->
            GridPairRow(
                items = rowItems,
                content = { playlist ->
                    SearchCollectionCard(
                        item = playlist,
                        subtitle =
                            playlist.songCount?.let { count ->
                                pluralStringResource(R.plurals.search_song_count, count, count)
                            },
                        artworkUrl = artworkUrl,
                        onClick = { onPlaylistClick(playlist) },
                        testTag = "searchPlaylist_${playlist.uuid}",
                    )
                },
            )
        }
    }
}

@Composable
private fun <T> GridPairRow(
    items: List<T>,
    content: @Composable (T) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
    ) {
        items.forEach { item ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(vertical = BrandSpacing.SpaceXs),
            ) {
                content(item)
            }
        }
        if (items.size < GRID_COLUMNS) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SearchTrackRow(
    track: SearchTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    artworkUrl: (String?) -> String?,
    onClick: () -> Unit,
    onContainerClick: () -> Unit,
) {
    val song = track.song
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("searchTrack_${song.id}")
                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                .background(if (isCurrent) BrandColors.ColorAccentSurface else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = BrandSpacing.SpaceSm, vertical = BrandSpacing.SpaceXs)
                .heightIn(min = SearchSizes.TrackRowMinHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl(song.coverPath),
            seed = uuidToSeed(song.id.toString()),
            name = song.title,
            modifier =
                Modifier
                    .size(SearchSizes.TrackCover)
                    .clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(BrandSpacing.Space1),
        ) {
            Text(
                text = song.title,
                color = if (isCurrent) BrandColors.ColorFgAccent else BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artistsLabel = song.artists.joinToString(", ") { it.name }
            if (artistsLabel.isNotBlank()) {
                Text(
                    text = artistsLabel,
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = if (isCurrent && isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = if (isCurrent) BrandColors.ColorFgAccent else BrandColors.ColorFgSecondary,
            modifier = Modifier.size(SearchSizes.IconSmall),
        )
        Text(
            text = formatTrackDuration(song.durationSec),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = BrandTypography.FontSizeBase),
        )
        val containerUuid = track.containerUuid
        if (containerUuid != null) {
            IconButton(
                onClick = onContainerClick,
                modifier =
                    Modifier
                        .size(SearchSizes.TouchTarget)
                        .testTag("trackContainer_${song.id}"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription =
                        stringResource(
                            R.string.search_open_container,
                            track.containerName?.takeIf(String::isNotBlank) ?: containerUuid,
                        ),
                    tint = BrandColors.ColorFgSecondary,
                    modifier = Modifier.size(SearchSizes.IconSmall),
                )
            }
        }
    }
}

@Composable
private fun SearchArtistCard(
    artist: SearchArtist,
    artworkUrl: (String?) -> String?,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("searchArtist_${artist.uuid}")
                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                .clickable(onClick = onClick)
                .padding(BrandSpacing.SpaceSm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl(artist.avatarPath),
            seed = uuidToSeed(artist.uuid),
            name = artist.name,
            modifier =
                Modifier
                    .size(SearchSizes.ArtistCover)
                    .clip(CircleShape),
        )
        Spacer(Modifier.height(BrandSpacing.SpaceSm))
        Text(
            text = artist.name,
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchCollectionCard(
    item: FavoritePlaylist,
    subtitle: String?,
    artworkUrl: (String?) -> String?,
    onClick: () -> Unit,
    testTag: String,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                .clickable(onClick = onClick),
    ) {
        CoverWithFallback(
            coverUrl = artworkUrl(item.coverPath),
            seed = uuidToSeed(item.uuid),
            collectionUuid = item.uuid,
            name = item.name,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
        )
        Spacer(Modifier.height(BrandSpacing.SpaceSm))
        Text(
            text = item.name,
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SearchPromptContent(
    history: List<SearchHistoryItem>,
    artworkUrl: (String?) -> String?,
    onHistoryQueryClick: (String) -> Unit,
    onHistoryItemClick: (SearchHistoryItem) -> Unit,
) {
    val recentQueries =
        history
            .filter { it.findingType.isNullOrBlank() && it.query.isNotBlank() }
            .distinctBy { it.query }
            .take(SearchSizes.MaxHistoryItems)
    val recentFindings =
        history
            .filter {
                it.findingId?.isNotBlank() == true &&
                    (it.findingType == "album" || it.findingType == "playlist")
            }.take(SearchSizes.MaxHistoryItems)

    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("searchEmptyPrompt"),
        contentPadding =
            PaddingValues(
                horizontal = BrandSpacing.SpaceLg,
                vertical = BrandSpacing.SpaceLg,
            ),
    ) {
        item(key = "prompt-header") {
            Column(
                modifier = Modifier.padding(bottom = BrandSpacing.SpaceXl),
                verticalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceSm),
            ) {
                Text(
                    text = stringResource(R.string.search_prompt_title),
                    color = BrandColors.ColorFgPrimary,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(R.string.search_prompt_hint),
                    color = BrandColors.ColorFgSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (recentQueries.isNotEmpty()) {
            item(key = "recent-queries-header") {
                SectionHeader(title = stringResource(R.string.search_recent_queries), count = recentQueries.size)
            }
            itemsIndexed(
                items = recentQueries,
                key = { index, item -> "history-query-$index-${item.query}" },
            ) { index, item ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("searchHistoryQuery_$index")
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                            .clickable { onHistoryQueryClick(item.query) }
                            .padding(vertical = BrandSpacing.SpaceSm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = BrandColors.ColorFgTertiary,
                        modifier = Modifier.size(SearchSizes.IconSmall),
                    )
                    Text(
                        text = item.query,
                        color = BrandColors.ColorFgSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (recentFindings.isNotEmpty()) {
            item(key = "recent-findings-header") {
                SectionHeader(title = stringResource(R.string.search_recent_findings), count = recentFindings.size)
            }
            itemsIndexed(
                items = recentFindings,
                key = { index, item -> "history-finding-$index-${item.findingId}" },
            ) { index, item ->
                val title = item.findingName?.takeIf(String::isNotBlank) ?: item.query
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("searchHistoryFinding_$index")
                            .clip(RoundedCornerShape(BrandShape.BorderRadiusSm))
                            .clickable { onHistoryItemClick(item) }
                            .padding(vertical = BrandSpacing.SpaceSm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
                ) {
                    CoverWithFallback(
                        coverUrl = artworkUrl(item.findingCoverPath),
                        seed = uuidToSeed(item.findingId.orEmpty()),
                        name = title,
                        modifier =
                            Modifier
                                .size(SearchSizes.HistoryCover)
                                .clip(RoundedCornerShape(BrandShape.BorderRadiusSm)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = BrandColors.ColorFgPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.query,
                            color = BrandColors.ColorFgTertiary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchResultsSkeleton() {
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("searchLoading"),
        contentPadding = PaddingValues(BrandSpacing.SpaceLg),
        userScrollEnabled = false,
    ) {
        item(key = "skeleton-label-1") {
            ShimmerBlock(
                modifier =
                    Modifier
                        .width(SearchSizes.SectionLabelWidth)
                        .height(SearchSizes.SectionLabelHeight),
            )
        }
        items(count = SKELETON_TRACK_ROWS, key = { "skeleton-track-$it" }) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = BrandSpacing.SpaceSm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd),
            ) {
                ShimmerBlock(Modifier.size(SearchSizes.TrackCover))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceSm),
                ) {
                    ShimmerBlock(Modifier.fillMaxWidth(SKELETON_TITLE_FRACTION).height(SearchSizes.SectionLabelHeight))
                    ShimmerBlock(
                        Modifier.width(SearchSizes.SkeletonShortTextWidth).height(SearchSizes.SectionLabelHeight),
                    )
                }
                ShimmerBlock(
                    modifier =
                        Modifier
                            .width(SearchSizes.SkeletonDurationWidth)
                            .height(SearchSizes.SectionLabelHeight),
                )
            }
        }
        item(key = "skeleton-label-2") {
            Spacer(Modifier.height(BrandSpacing.SpaceLg))
            ShimmerBlock(
                modifier =
                    Modifier
                        .width(SearchSizes.SectionLabelWidth)
                        .height(SearchSizes.SectionLabelHeight),
            )
            Spacer(Modifier.height(BrandSpacing.SpaceMd))
            Row(horizontalArrangement = Arrangement.spacedBy(BrandSpacing.SpaceMd)) {
                ShimmerBlock(
                    modifier =
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                )
                ShimmerBlock(
                    modifier =
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                )
            }
        }
    }
}

@Composable
internal fun SearchEmptyContent(query: String) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("searchEmpty")
                .padding(BrandSpacing.Space2xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = BrandColors.ColorFgTertiary,
            modifier = Modifier.size(SearchSizes.TouchTarget),
        )
        Spacer(Modifier.height(BrandSpacing.SpaceLg))
        Text(
            text = stringResource(R.string.search_no_results, query),
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(BrandSpacing.SpaceSm))
        Text(
            text = stringResource(R.string.search_no_results_hint),
            color = BrandColors.ColorFgTertiary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun SearchErrorContent(onRetry: () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("searchError")
                .padding(BrandSpacing.Space2xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.search_error_title),
            color = BrandColors.ColorFgPrimary,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(BrandSpacing.SpaceSm))
        Text(
            text = stringResource(R.string.search_error_hint),
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(BrandSpacing.SpaceLg))
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag("searchRetry"),
            shape = RoundedCornerShape(BrandShape.BorderRadiusPill),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = BrandColors.ColorFgAccent,
                    contentColor = BrandColors.ColorFgWhite,
                ),
        ) {
            Text(stringResource(R.string.search_retry))
        }
    }
}

private fun formatTrackDuration(durationSec: Int): String {
    val safe = durationSec.coerceAtLeast(0)
    val minutes = safe / SECONDS_PER_MINUTE
    val seconds = (safe % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    return "$minutes:$seconds"
}

private const val GRID_COLUMNS = 2
private const val SKELETON_TRACK_ROWS = 5
private const val SKELETON_TITLE_FRACTION = 0.7f
private const val SECONDS_PER_MINUTE = 60
