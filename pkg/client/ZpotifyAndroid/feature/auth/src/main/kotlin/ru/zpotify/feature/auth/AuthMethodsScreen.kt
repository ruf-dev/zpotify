package ru.zpotify.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.zpotify.designsystem.BrandMark
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ZpotifyActionButton
import ru.zpotify.designsystem.ZpotifyErrorMessage
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.ZpotifyOrbitalBackground
import ru.zpotify.designsystem.ZpotifySizes
import ru.zpotify.designsystem.motionDuration
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AuthMethodsScreen(
    state: AuthMethodsUiState,
    onTelegram: () -> Unit,
    onPassword: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    AuthScreenContainer(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val reducedMotion = LocalReducedMotion.current
            val brandLift by animateFloatAsState(
                targetValue = if (state.loading) 0f else -constraints.maxHeight * BRAND_LIFT_FRACTION,
                animationSpec = motionSpec(reducedMotion, ZpotifyMotion.SLOW),
                label = "authBrandLift",
            )
            BrandMark(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .sharedBrandElement(sharedTransitionScope, animatedVisibilityScope)
                        .graphicsLayer { translationY = brandLift },
                spinning = state.loading,
            )
            AnimatedVisibility(
                visible = !state.loading,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = maxHeight / 2 - BrandSpacing.Space6),
                enter = authContentEnter(reducedMotion),
                exit = ExitTransition.None,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.auth_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = BrandColors.ColorFgWhite.copy(alpha = TAGLINE_ALPHA),
                    )
                    Spacer(Modifier.height(BrandSpacing.Space6))
                    if (state.error == null) {
                        Box(Modifier.width(ZpotifySizes.AuthControlsWidth)) {
                            AuthMethodsContent(state, onTelegram, onPassword)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = !state.loading,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ZpotifySizes.AuthFooterBottom),
                enter = authContentEnter(reducedMotion),
                exit = ExitTransition.None,
            ) {
                Text(
                    text = stringResource(R.string.auth_footer),
                    style = MaterialTheme.typography.labelSmall,
                    color = BrandColors.ColorFgWhite.copy(alpha = FOOTER_ALPHA),
                )
            }
            var showServerSheet by rememberSaveable { mutableStateOf(false) }
            val serverBadgeDescription = stringResource(R.string.server_settings_title)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(BrandSpacing.Space4)
                        .background(
                            BrandColors.ColorBgSecondary.copy(alpha = 0.85f),
                            RoundedCornerShape(BrandShape.BorderRadiusPill),
                        ).clickable { showServerSheet = true }
                        .padding(horizontal = BrandSpacing.Space3, vertical = BrandSpacing.Space2)
                        .testTag("serverSettingsButton")
                        .semantics { contentDescription = serverBadgeDescription },
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    tint = BrandColors.ColorFgSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(BrandSpacing.Space2))
                Text(
                    text = state.server?.displayServerLabel() ?: stringResource(R.string.server_settings_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = BrandColors.ColorFgPrimary,
                    maxLines = 1,
                )
            }
            if (showServerSheet) {
                ServerSettingsSheet(onDismiss = { showServerSheet = false })
            }
        }
    }
}

private fun ru.zpotify.core.data.ServerConfig.displayServerLabel(): String =
    "${if (useTls) "https" else "http"}://${authority()}"

private fun authContentEnter(reducedMotion: Boolean) =
    fadeIn(
        animationSpec =
            tween(
                durationMillis = motionDuration(reducedMotion, ZpotifyMotion.SLOW),
                delayMillis = if (reducedMotion) 0 else ZpotifyMotion.ENTRANCE_ACTIONS_DELAY,
                easing = ZpotifyMotion.EmphasizedEasing,
            ),
    )

@Composable
private fun AuthMethodsContent(
    state: AuthMethodsUiState,
    onTelegram: () -> Unit,
    onPassword: () -> Unit,
) {
    val showTelegram = state.telegramAvailable && state.telegramConfigured
    Column(modifier = Modifier.fillMaxWidth()) {
        if (state.passwordAvailable) {
            ZpotifyActionButton(
                text = stringResource(R.string.use_password),
                onClick = onPassword,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.telegramSubmitting,
                containerColor = BrandColors.ColorFgAccent,
                contentColor = BrandColors.ColorFgWhite,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(ZpotifySizes.LockIcon),
                    )
                },
                testTag = "passwordMethodButton",
                cornerRadius = BrandShape.BorderRadiusPill,
            )
        }
        if (state.passwordAvailable && showTelegram) {
            AuthMethodDivider()
        }
        if (showTelegram) {
            ZpotifyActionButton(
                text = stringResource(R.string.use_telegram),
                onClick = onTelegram,
                modifier = Modifier.fillMaxWidth(),
                loading = state.telegramSubmitting,
                containerColor = BrandColors.ColorBgBase.copy(alpha = SECONDARY_BUTTON_ALPHA),
                contentColor = BrandColors.ColorFgPrimary,
                leadingIcon = {
                    Image(
                        painter = painterResource(R.drawable.ic_telegram),
                        contentDescription = null,
                        modifier = Modifier.size(ZpotifySizes.AuthIcon),
                    )
                },
                testTag = "telegramButton",
                cornerRadius = BrandShape.BorderRadiusPill,
                borderColor = BrandColors.ColorFgTertiary,
            )
        }
    }
}

@Composable
private fun AuthMethodDivider() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = BrandSpacing.Space5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(BrandColors.ColorFgWhite.copy(alpha = DIVIDER_ALPHA)),
        )
        Text(
            text = stringResource(R.string.auth_or),
            modifier = Modifier.padding(horizontal = BrandSpacing.Space3),
            style = MaterialTheme.typography.bodySmall,
            color = BrandColors.ColorFgTertiary,
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(BrandColors.ColorFgWhite.copy(alpha = DIVIDER_ALPHA)),
        )
    }
}

@Composable
internal fun AuthScreenContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = BrandColors.ColorBgBase,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ZpotifyOrbitalBackground()
            Box(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .widthIn(max = ZpotifySizes.ContentMaxWidth)
                        .fillMaxSize(),
                content = content,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedBrandElement(
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
): Modifier {
    if (sharedTransitionScope == null || animatedVisibilityScope == null) return this
    val reducedMotion = LocalReducedMotion.current
    return with(sharedTransitionScope) {
        this@sharedBrandElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = "authBrand"),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ ->
                motionSpec(
                    reducedMotion = reducedMotion,
                    duration = ZpotifyMotion.SLOW,
                    easing = ZpotifyMotion.EmphasizedEasing,
                )
            },
        )
    }
}

@Composable
internal fun AnimatedError(
    error: AuthError?,
    modifier: Modifier = Modifier,
) {
    ZpotifyErrorMessage(
        error = error?.let { stringResource(it.messageResource()) },
        modifier = modifier,
        textModifier = Modifier.padding(vertical = BrandSpacing.Space3),
    )
}

internal fun AuthError?.messageResource(): Int =
    when (this) {
        AuthError.InvalidCredentials -> R.string.invalid_credentials

        AuthError.TelegramRejected -> R.string.telegram_rejected

        AuthError.Unavailable -> R.string.service_unavailable

        AuthError.Configuration -> R.string.telegram_configuration

        AuthError.Cancelled -> R.string.telegram_cancelled

        AuthError.SessionExpired -> R.string.session_expired

        AuthError.Unknown,
        null,
        -> R.string.unknown_error
    }

private const val BRAND_LIFT_FRACTION = 0.12f
private const val TAGLINE_ALPHA = 0.45f
private const val DIVIDER_ALPHA = 0.12f
private const val FOOTER_ALPHA = 0.22f
private const val SECONDARY_BUTTON_ALPHA = 0.72f
