package ru.zpotify.feature.auth

import android.app.Activity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.motionSpec

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AuthNavigation(
    onTransientError: (AuthError, () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    AuthFlowNavigation(
        modifier = modifier,
        methodsContent = { sharedScope, visibilityScope, navigateToPassword ->
            val viewModel = hiltViewModel<AuthMethodsViewModel>()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val context = LocalContext.current
            LaunchedEffect(state.error) {
                state.error?.let { error -> onTransientError(error, viewModel::load) }
            }
            AuthMethodsScreen(
                state = state,
                onTelegram = {
                    val activity = context as? Activity
                    if (activity == null) {
                        onTransientError(AuthError.Unavailable, viewModel::load)
                    } else {
                        viewModel.startTelegram(activity)
                    }
                },
                onPassword = navigateToPassword,
                sharedTransitionScope = sharedScope,
                animatedVisibilityScope = visibilityScope,
            )
        },
        passwordContent = { sharedScope, visibilityScope, navigateBack, viewModelStoreOwner ->
            val viewModel =
                hiltViewModel<PasswordViewModel>(
                    viewModelStoreOwner = viewModelStoreOwner,
                )
            val state by viewModel.state.collectAsStateWithLifecycle()
            PasswordScreen(
                state = state,
                onUsernameChange = viewModel::onUsernameChange,
                onPasswordChange = viewModel::onPasswordChange,
                onPasswordVisibilityChange = viewModel::onPasswordVisibilityChange,
                onSubmit = viewModel::submit,
                onBack = navigateBack,
                sharedTransitionScope = sharedScope,
                animatedVisibilityScope = visibilityScope,
            )
        },
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AuthFlowNavigation(
    modifier: Modifier = Modifier,
    methodsContent: @Composable (
        SharedTransitionScope,
        AnimatedVisibilityScope,
        () -> Unit,
    ) -> Unit,
    passwordContent: @Composable (
        SharedTransitionScope,
        AnimatedVisibilityScope,
        () -> Unit,
        ViewModelStoreOwner,
    ) -> Unit,
) {
    val navController = rememberNavController()
    val reducedMotion = LocalReducedMotion.current
    SharedTransitionLayout(modifier = modifier) {
        NavHost(
            navController = navController,
            startDestination = METHODS_ROUTE,
            enterTransition = {
                slideInHorizontally(motionSpec(reducedMotion, ZpotifyMotion.SLOW)) { it / FORWARD_OFFSET_DIVISOR } +
                    fadeIn(motionSpec(reducedMotion))
            },
            exitTransition = {
                slideOutHorizontally(motionSpec(reducedMotion, ZpotifyMotion.SLOW)) { -it / BACK_OFFSET_DIVISOR } +
                    fadeOut(motionSpec(reducedMotion))
            },
            popEnterTransition = {
                slideInHorizontally(motionSpec(reducedMotion, ZpotifyMotion.SLOW)) { -it / FORWARD_OFFSET_DIVISOR } +
                    fadeIn(motionSpec(reducedMotion))
            },
            popExitTransition = {
                slideOutHorizontally(motionSpec(reducedMotion, ZpotifyMotion.SLOW)) { it / BACK_OFFSET_DIVISOR } +
                    fadeOut(motionSpec(reducedMotion))
            },
        ) {
            composable(METHODS_ROUTE) {
                methodsContent(
                    this@SharedTransitionLayout,
                    this@composable,
                    { navController.navigate(PASSWORD_ROUTE) },
                )
            }
            composable(PASSWORD_ROUTE) {
                val methodsBackStackEntry = navController.getBackStackEntry(METHODS_ROUTE)
                passwordContent(
                    this@SharedTransitionLayout,
                    this@composable,
                    { navController.popBackStack() },
                    methodsBackStackEntry,
                )
            }
        }
    }
}

private const val FORWARD_OFFSET_DIVISOR = 3
private const val BACK_OFFSET_DIVISOR = 4
private const val METHODS_ROUTE = "methods"
private const val PASSWORD_ROUTE = "password"
