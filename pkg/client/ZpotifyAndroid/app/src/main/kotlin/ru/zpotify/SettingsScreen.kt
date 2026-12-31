@file:Suppress("MagicNumber")

package ru.zpotify

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.zpotify.designsystem.SessionBottomBar
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    bottomAccessory: @Composable () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsScreen(
        state = state,
        onBack = onBack,
        onHome = onHome,
        onSearch = onSearch,
        onDownloads = onDownloads,
        onLogout = onLogout,
        loggingOut = loggingOut,
        onMaxCacheChange = viewModel::setMaxCached,
        onClearCache = viewModel::clearCache,
        onResetHomeOrder = viewModel::resetHomeOrder,
        bottomAccessory = bottomAccessory,
    )
}

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onLogout: () -> Unit,
    loggingOut: Boolean,
    onMaxCacheChange: (Int) -> Unit,
    onClearCache: () -> Unit,
    onResetHomeOrder: () -> Unit = {},
    bottomAccessory: @Composable () -> Unit = {},
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(end = BrandSpacing.Space4, top = BrandSpacing.Space2, bottom = BrandSpacing.Space2),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("settingsBack")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.shell_back),
                    tint = BrandColors.ColorFgPrimary,
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                color = BrandColors.ColorFgPrimary,
                modifier = Modifier.padding(start = BrandSpacing.Space2),
            )
        }

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = BrandSpacing.Space4),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(BrandShape.BorderRadius))
                        .background(BrandColors.ColorBgSecondary)
                        .border(
                            1.dp,
                            BrandColors.ColorBorder,
                            RoundedCornerShape(BrandShape.BorderRadius),
                        ).padding(BrandSpacing.Space4),
            ) {
                Text(
                    text = stringResource(R.string.settings_cache_section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandColors.ColorFgPrimary,
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
                Text(
                    text = stringResource(R.string.settings_cache_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = BrandColors.ColorFgSecondary,
                )
                Spacer(Modifier.height(BrandSpacing.Space4))
                Text(
                    text = stringResource(R.string.settings_cache_limit, state.maxCachedCollections),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = BrandColors.ColorFgPrimary,
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
                Slider(
                    value = state.maxCachedCollections.toFloat(),
                    onValueChange = { raw -> onMaxCacheChange((raw / 5f).roundToInt() * 5) },
                    valueRange = 5f..100f,
                    colors =
                        SliderDefaults.colors(
                            thumbColor = BrandColors.ColorFgAccent,
                            activeTrackColor = BrandColors.ColorFgAccent,
                            inactiveTrackColor = BrandColors.ColorBorderLight,
                        ),
                    modifier = Modifier.testTag("cacheLimitSlider"),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(BrandSpacing.Space2),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = BrandSpacing.Space2),
                ) {
                    listOf(10, 20, 30, 50, 100).forEach { option ->
                        val selected = state.maxCachedCollections == option
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(BrandShape.BorderRadiusPill))
                                    .background(
                                        if (selected) BrandColors.ColorBgAccent else BrandColors.ColorBgSecondary,
                                    ).border(
                                        1.dp,
                                        if (selected) BrandColors.ColorFgAccent else BrandColors.ColorBorder,
                                        RoundedCornerShape(BrandShape.BorderRadiusPill),
                                    ).clickable { onMaxCacheChange(option) }
                                    .padding(horizontal = BrandSpacing.Space3)
                                    .testTag("cacheLimit-$option"),
                        ) {
                            Text(
                                text = option.toString(),
                                color = if (selected) BrandColors.ColorFgPrimary else BrandColors.ColorFgSecondary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(BrandSpacing.Space4))
                Text(
                    text =
                        androidx.compose.ui.res.pluralStringResource(
                            R.plurals.cached_collections_count,
                            state.cachedCount,
                            state.cachedCount,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = BrandColors.ColorFgSecondary,
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                Button(
                    onClick = onClearCache,
                    enabled = !state.clearing && state.cachedCount > 0,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = BrandColors.ColorAccentSurface,
                            contentColor = BrandColors.ColorFgAccent,
                        ),
                    modifier = Modifier.testTag("clearPlaylistCache"),
                ) {
                    Text(stringResource(R.string.settings_clear_cache))
                }
            }

            Spacer(Modifier.height(BrandSpacing.Space4))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(BrandShape.BorderRadius))
                        .background(BrandColors.ColorBgSecondary)
                        .border(
                            1.dp,
                            BrandColors.ColorBorder,
                            RoundedCornerShape(BrandShape.BorderRadius),
                        ).padding(BrandSpacing.Space4),
            ) {
                Text(
                    text = stringResource(R.string.settings_home_layout),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandColors.ColorFgPrimary,
                )
                Spacer(Modifier.height(BrandSpacing.Space2))
                Text(
                    text = stringResource(R.string.settings_home_order_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = BrandColors.ColorFgSecondary,
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                Button(
                    onClick = onResetHomeOrder,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = BrandColors.ColorAccentSurface,
                            contentColor = BrandColors.ColorFgAccent,
                        ),
                    modifier = Modifier.testTag("resetHomeOrder"),
                ) {
                    Text(stringResource(R.string.settings_reset_home_order))
                }
            }

            Spacer(Modifier.height(BrandSpacing.Space4))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(BrandShape.BorderRadius))
                        .background(BrandColors.ColorBgSecondary)
                        .border(
                            1.dp,
                            BrandColors.ColorBorder,
                            RoundedCornerShape(BrandShape.BorderRadius),
                        ).padding(BrandSpacing.Space4)
                        .testTag("settingsServerOrigin"),
            ) {
                Text(
                    text = stringResource(R.string.settings_server_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = BrandColors.ColorFgTertiary,
                )
                Spacer(Modifier.height(BrandSpacing.Space1))
                Text(
                    text = state.serverOrigin,
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrandColors.ColorFgPrimary,
                )
            }
        }

        bottomAccessory()
        SessionBottomBar(
            user = state.user,
            userLoading = state.user == null,
            onLogout = onLogout,
            loggingOut = loggingOut,
            onHome = onHome,
            onSearch = onSearch,
            onDownloads = onDownloads,
        )
    }
}
