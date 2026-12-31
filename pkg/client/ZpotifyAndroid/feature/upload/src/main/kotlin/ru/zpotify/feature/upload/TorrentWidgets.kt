@file:Suppress("MagicNumber")

package ru.zpotify.feature.upload

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.zpotify.core.data.TorrentJobSummary
import ru.zpotify.core.data.isPaused
import ru.zpotify.designsystem.tokens.BrandColors

@Composable
internal fun EmptyTorrentsCard(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(BrandColors.ColorBgCard)
                .clickable(onClick = onClick)
                .padding(16.dp)
                .testTag("addTrackEmptyTorrents"),
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape).background(BrandColors.ColorBgAccent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Download, contentDescription = null, tint = BrandColors.ColorFgSecondary)
        }
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text = stringResource(R.string.add_track_add_torrent),
                style = MaterialTheme.typography.titleSmall,
                color = BrandColors.ColorFgPrimary,
            )
            Text(
                text = stringResource(R.string.add_track_empty_torrent_sub),
                style = MaterialTheme.typography.bodySmall,
                color = BrandColors.ColorFgSecondary,
            )
        }
    }
}

@Composable
internal fun TorrentJobRow(
    job: TorrentJobSummary,
    onClick: () -> Unit,
) {
    val fraction = if (job.totalBytes > 0L) (job.downloadedBytes.toFloat() / job.totalBytes).coerceIn(0f, 1f) else 0f
    val dotColor =
        when {
            job.status == "done" || job.status == "seeding" -> Color(0xFF1DB954)
            job.status == "downloading" -> BrandColors.ColorFgAccent
            job.isPaused -> Color(0xFFFFA500)
            else -> BrandColors.ColorFgTertiary
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(BrandColors.ColorBgCard)
                .clickable(onClick = onClick)
                .padding(12.dp)
                .testTag("torrentJob-${job.id}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(
                text = job.name.ifBlank { stringResource(R.string.add_track_torrent_file) },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = BrandColors.ColorFgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Text(
                text = job.status,
                style = MaterialTheme.typography.labelSmall,
                color = BrandColors.ColorFgSecondary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
            color = dotColor,
            trackColor = BrandColors.ColorBgAccent,
        )
        Text(
            text =
                "${formatTorrentSize(job.downloadedBytes)} / ${formatTorrentSize(job.totalBytes)} · " +
                    "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = BrandColors.ColorFgSecondary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
internal fun AddTrackErrorItem(kind: AddTrackErrorKind?) {
    if (kind != null) {
        Text(
            text = errorText(kind),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 4.dp).testTag("addTrackErrorText"),
        )
    }
}

@Composable
internal fun errorText(kind: AddTrackErrorKind): String =
    stringResource(
        when (kind) {
            AddTrackErrorKind.InvalidMagnet -> R.string.add_track_error_invalid_magnet
            AddTrackErrorKind.InvalidTorrentExtension -> R.string.add_track_error_invalid_torrent
            AddTrackErrorKind.UploadLimit -> R.string.add_track_error_limit
            AddTrackErrorKind.AudioUploadFailed -> R.string.add_track_error_audio_upload
            AddTrackErrorKind.TorrentUploadFailed -> R.string.add_track_error_torrent_upload
            AddTrackErrorKind.GenericActionFailed -> R.string.add_track_error_torrent_upload
            AddTrackErrorKind.SubmitTorrentFailed -> R.string.add_track_error_submit
            AddTrackErrorKind.CreateSongFailed -> R.string.add_track_error_create_song
            AddTrackErrorKind.JobActionFailed -> R.string.add_track_error_torrent_upload
        },
    )

@Composable
internal fun CenteredHint(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp),
        )
    }
}
