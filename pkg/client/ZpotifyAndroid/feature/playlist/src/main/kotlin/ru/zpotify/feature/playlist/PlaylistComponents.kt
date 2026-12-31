package ru.zpotify.feature.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

@Composable
internal fun PlaylistBackButton(onBack: () -> Unit) {
    IconButton(
        onClick = onBack,
        modifier = Modifier.size(PlaylistSizes.TouchTarget).testTag("playlistBack"),
    ) {
        Box(
            modifier =
                Modifier
                    .size(PlaylistSizes.BackVisual)
                    .background(BackBackground, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = BrandColors.ColorFgPrimary,
                modifier = Modifier.size(PlaylistSizes.SmallIcon),
            )
        }
    }
}

@Composable
internal fun PlaylistMessageScreen(
    titleRes: Int,
    bodyRes: Int,
    onBack: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .padding(PlaylistSizes.HeroHorizontal),
    ) {
        PlaylistBackButton(onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = PlaylistSizes.HeroBottom),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = BrandColors.ColorError,
                modifier = Modifier.size(PlaylistSizes.TouchTarget),
            )
            Text(
                text = stringResource(titleRes),
                modifier = Modifier.padding(top = BrandSpacing.Space4),
                color = BrandColors.ColorFgPrimary,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(bodyRes),
                modifier = Modifier.padding(top = BrandSpacing.Space2),
                color = BrandColors.ColorFgSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier =
                        Modifier
                            .padding(top = BrandSpacing.Space4)
                            .heightIn(min = PlaylistSizes.TouchTarget)
                            .testTag("playlistRetry"),
                ) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}

@Composable
internal fun PlaylistInlineError(
    titleRes: Int,
    onRetry: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = PlaylistSizes.EmptyHeight)
                .padding(horizontal = PlaylistSizes.ContentHorizontal)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = BrandColors.ColorError,
            modifier = Modifier.size(PlaylistSizes.ActionIcon),
        )
        Text(
            text = stringResource(titleRes),
            modifier =
                Modifier
                    .weight(1f)
                    .padding(horizontal = BrandSpacing.Space2)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            color = BrandColors.ColorFgSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = PlaylistSizes.TouchTarget).testTag("$testTag-Retry"),
        ) {
            Text(stringResource(R.string.retry))
        }
    }
}

private val BackBackground = Color.Black.copy(alpha = 0.35f)
