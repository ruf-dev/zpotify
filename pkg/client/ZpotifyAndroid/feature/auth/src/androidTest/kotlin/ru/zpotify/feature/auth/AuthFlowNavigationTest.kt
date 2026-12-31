package ru.zpotify.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.network.AuthApi
import ru.zpotify.core.network.AuthMethod
import ru.zpotify.core.network.AuthMethodsInfo
import ru.zpotify.designsystem.ZpotifyTheme

class AuthFlowNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun passwordDraftSurvivesBackAndReentry() {
        setNavigationContent()

        composeRule.onNodeWithTag("passwordMethodButton").performClick()
        composeRule.onNodeWithTag("usernameField").performTextInput("draft-user")
        composeRule.onNodeWithTag("passwordField").performTextInput("draft-password")
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("passwordMethodButton").performClick()

        composeRule.onNodeWithTag("usernameField").assertTextContains("draft-user")
        composeRule.onNodeWithTag("passwordField").assertTextContains("draft-password")
    }

    private fun setNavigationContent() {
        val api = UnusedAuthApi
        val sessions = SessionRepository(UnusedSessionStore, api)
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthFlowNavigation(
                    methodsContent = { sharedScope, visibilityScope, navigate ->
                        AuthMethodsScreen(
                            state =
                                AuthMethodsUiState(
                                    loading = false,
                                    methods = setOf(AuthMethod.Password),
                                ),
                            onTelegram = {},
                            onPassword = navigate,
                            sharedTransitionScope = sharedScope,
                            animatedVisibilityScope = visibilityScope,
                        )
                    },
                    passwordContent = { sharedScope, visibilityScope, navigateBack, owner ->
                        val passwordViewModel =
                            viewModel<PasswordViewModel>(
                                viewModelStoreOwner = owner,
                                factory =
                                    viewModelFactory {
                                        initializer {
                                            PasswordViewModel(SavedStateHandle(), api, sessions)
                                        }
                                    },
                            )
                        val state by passwordViewModel.state.collectAsStateWithLifecycle()
                        PasswordScreen(
                            state = state,
                            onUsernameChange = passwordViewModel::onUsernameChange,
                            onPasswordChange = passwordViewModel::onPasswordChange,
                            onPasswordVisibilityChange = passwordViewModel::onPasswordVisibilityChange,
                            onSubmit = passwordViewModel::submit,
                            onBack = navigateBack,
                            sharedTransitionScope = sharedScope,
                            animatedVisibilityScope = visibilityScope,
                        )
                    },
                )
            }
        }
    }

    private object UnusedAuthApi : AuthApi {
        override suspend fun getAuthMethods(): AuthMethodsInfo = error("Not used")

        override suspend fun authenticate(
            username: String,
            password: String,
        ): Session = error("Not used")

        override suspend fun authenticateTelegram(idToken: String): Session = error("Not used")

        override suspend fun refresh(refreshToken: String): Session = error("Not used")
    }

    private object UnusedSessionStore : SessionStore {
        override suspend fun read(): Session? = null

        override suspend fun write(session: Session) = Unit

        override suspend fun clear() = Unit
    }
}
