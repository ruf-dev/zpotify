package ru.zpotify.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.network.AuthMethod
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthMethodsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun telegramIsTheOnlyVisibleLoginMethod() {
        var telegramSelected = false
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthMethodsScreen(
                    state =
                        AuthMethodsUiState(
                            loading = false,
                            methods = setOf(AuthMethod.Telegram),
                            telegramConfigured = true,
                        ),
                    onTelegram = { telegramSelected = true },
                    onPassword = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Zpotify logo").assertIsDisplayed()
        composeRule.onNodeWithText("Zpotify").assertIsDisplayed()
        composeRule.onNodeWithText("Your music. Your rules.").assertIsDisplayed()
        composeRule.onNodeWithText("Continue with Telegram").assertIsDisplayed()
        composeRule.onNodeWithText("Continue with Password").assertDoesNotExist()
        composeRule.onNodeWithText("self-hosted · open source").assertIsDisplayed()
        composeRule.onNodeWithTag("telegramButton").performClick()
        assertTrue(telegramSelected)
    }

    @Test
    fun loadingContentFailureAndRetryTransitionsShowBrand() {
        var state by mutableStateOf(AuthMethodsUiState(loading = true))
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthMethodsScreen(
                    state = state,
                    onTelegram = {},
                    onPassword = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Zpotify logo").assertIsDisplayed()
        composeRule.onNodeWithText("Your music. Your rules.").assertDoesNotExist()
        composeRule.onNodeWithText("self-hosted · open source").assertDoesNotExist()
        composeRule.onNodeWithTag("passwordMethodButton").assertDoesNotExist()

        composeRule.runOnIdle {
            state =
                AuthMethodsUiState(
                    loading = false,
                    methods = setOf(AuthMethod.Telegram),
                    telegramConfigured = true,
                )
        }
        composeRule.onNodeWithTag("telegramButton").assertIsDisplayed()

        composeRule.runOnIdle {
            state = AuthMethodsUiState(loading = false, error = AuthError.Unavailable)
        }
        composeRule.onNodeWithTag("telegramButton").assertDoesNotExist()

        composeRule.runOnIdle { state = AuthMethodsUiState(loading = true) }
        composeRule.onNodeWithContentDescription("Zpotify logo").assertIsDisplayed()
        composeRule.onNodeWithText("Your music. Your rules.").assertDoesNotExist()
        composeRule.onNodeWithText("self-hosted · open source").assertDoesNotExist()
    }

    @Test
    fun reservedMethodsDoNotRenderPlaceholderControls() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthMethodsScreen(
                    state =
                        AuthMethodsUiState(
                            loading = false,
                            methods = setOf(AuthMethod.Email, AuthMethod.Google, AuthMethod.Apple),
                        ),
                    onTelegram = {},
                    onPassword = {},
                )
            }
        }

        composeRule.onNodeWithTag("passwordMethodButton").assertDoesNotExist()
        composeRule.onNodeWithTag("telegramButton").assertDoesNotExist()
    }
}
