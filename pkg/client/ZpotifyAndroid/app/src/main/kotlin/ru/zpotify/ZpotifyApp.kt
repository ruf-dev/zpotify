package ru.zpotify

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.zpotify.core.data.FavoriteSong
import ru.zpotify.core.data.PlaybackController
import ru.zpotify.core.data.SessionState
import ru.zpotify.designsystem.BrandMark
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing
import ru.zpotify.feature.auth.AuthError
import ru.zpotify.feature.auth.AuthNavigation
import ru.zpotify.feature.player.CrossPlayViewModel
import ru.zpotify.feature.player.startPlaybackLifecycle

@Composable
@Suppress("CyclomaticComplexMethod")
fun ZpotifyApp(
    onSong: (FavoriteSong) -> Unit = {},
    playbackController: PlaybackController? = null,
    crossPlayViewModel: CrossPlayViewModel? = null,
    viewModel: SessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val loggingOut by viewModel.loggingOut.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val expiredMessage = stringResource(ru.zpotify.feature.auth.R.string.session_expired)
    val invalidCredentialsMessage = stringResource(ru.zpotify.feature.auth.R.string.invalid_credentials)
    val unavailableMessage = stringResource(ru.zpotify.feature.auth.R.string.service_unavailable)
    val configurationMessage = stringResource(ru.zpotify.feature.auth.R.string.telegram_configuration)
    val cancelledMessage = stringResource(ru.zpotify.feature.auth.R.string.telegram_cancelled)
    val telegramRejectedMessage = stringResource(ru.zpotify.feature.auth.R.string.telegram_rejected)
    val unknownMessage = stringResource(ru.zpotify.feature.auth.R.string.unknown_error)
    val retryMessage = stringResource(ru.zpotify.feature.auth.R.string.retry)

    var wasSignedIn by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state != SessionState.SignedIn) viewModel.clearSharedState()
        if (state == SessionState.SignedIn) {
            snackbar.currentSnackbarData?.dismiss()
            startPlaybackLifecycle(context)
            wasSignedIn = true
        } else if (wasSignedIn) {
            wasSignedIn = false
            playbackController?.clear()
        }
        if (state == SessionState.Expired) snackbar.showSnackbar(expiredMessage)
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(BrandColors.ColorBgBase)
                .semantics { testTagsAsResourceId = true },
    ) {
        AnimatedContent(
            targetState = state,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(motionSpec(reducedMotion)) + scaleIn(motionSpec(reducedMotion), initialScale = 0.98f))
                    .togetherWith(fadeOut(motionSpec(reducedMotion)))
            },
            label = "sessionDestination",
        ) { sessionState ->
            when (sessionState) {
                SessionState.Restoring -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        BrandMark()
                    }
                }

                SessionState.SignedOut,
                SessionState.Expired,
                -> {
                    AuthNavigation(
                        onTransientError = { error, retry ->
                            val message =
                                when (error) {
                                    AuthError.InvalidCredentials -> invalidCredentialsMessage
                                    AuthError.TelegramRejected -> telegramRejectedMessage
                                    AuthError.Unavailable -> unavailableMessage
                                    AuthError.Configuration -> configurationMessage
                                    AuthError.Cancelled -> cancelledMessage
                                    AuthError.SessionExpired -> expiredMessage
                                    AuthError.Unknown -> unknownMessage
                                }
                            scope.launch {
                                val result =
                                    snackbar.showSnackbar(
                                        message = message,
                                        actionLabel = retryMessage,
                                        withDismissAction = true,
                                        duration = SnackbarDuration.Long,
                                    )
                                if (result == SnackbarResult.ActionPerformed) retry()
                            }
                        },
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    )
                }

                SessionState.SignedIn -> {
                    val authenticatedContent: @Composable () -> Unit = {
                        AuthenticatedNavigation(
                            onLogout = {
                                playbackController?.clear()
                                viewModel.logout()
                            },
                            loggingOut = loggingOut,
                            onSong = onSong,
                            playbackController = playbackController,
                            crossPlayViewModel = crossPlayViewModel,
                        )
                    }
                    if (BuildConfig.DEV_UPDATER_ENABLED) {
                        DevUpdateHost(content = authenticatedContent)
                    } else {
                        authenticatedContent()
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(BrandSpacing.Space4),
        )
    }
}
