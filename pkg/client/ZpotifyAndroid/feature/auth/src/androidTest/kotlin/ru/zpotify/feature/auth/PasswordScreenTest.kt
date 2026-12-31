package ru.zpotify.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.designsystem.ZpotifyTheme

class PasswordScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fieldsAndImeDoneSubmitWithoutChangingValues() {
        var state by mutableStateOf(PasswordUiState())
        var submissions = 0
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PasswordScreen(
                    state = state,
                    onUsernameChange = { state = state.copy(username = it) },
                    onPasswordChange = { state = state.copy(password = it) },
                    onPasswordVisibilityChange = {
                        state = state.copy(passwordVisible = !state.passwordVisible)
                    },
                    onSubmit = { submissions++ },
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("usernameField").performTextInput(" user ")
        composeRule.onNodeWithTag("passwordField").performTextInput(" secret ")
        composeRule.onNodeWithTag("usernameField").assertTextContains(" user ")
        composeRule.onNodeWithTag("passwordField").assertTextContains(" secret ")
        composeRule.onNodeWithContentDescription("Show password").performClick()
        composeRule.onNodeWithContentDescription("Hide password").assertExists()
        composeRule.onNodeWithTag("passwordField").performImeAction()
        assertEquals(1, submissions)
    }

    @Test
    fun requestErrorsAreVisibleAndAnnounced() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PasswordScreen(
                    state =
                        PasswordUiState(
                            username = "retained-user",
                            password = "retained-password",
                            error = AuthError.InvalidCredentials,
                        ),
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithText("The username or password is incorrect.").assertExists()
        composeRule.onNodeWithText("The username or password is incorrect.").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        )
        composeRule.onNodeWithTag("usernameField").assertTextContains("retained-user")
        composeRule.onNodeWithTag("passwordField").assertTextContains("retained-password")
    }

    @Test
    fun validationMarksBothMissingFieldsAndAnnouncesOneMessage() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PasswordScreen(
                    state = PasswordUiState(showValidationError = true),
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = {},
                    onBack = {},
                )
            }
        }

        composeRule.onAllNodesWithText("Enter your username and password.").assertCountEquals(1)
        composeRule.onNodeWithText("Enter your username and password.").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        )
        composeRule.onNodeWithTag("usernameField").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Error),
        )
        composeRule.onNodeWithTag("passwordField").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Error),
        )
    }

    @Test
    fun requestErrorAnimatesInsertionAndRemovalSize() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(PasswordUiState())
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                PasswordScreen(
                    state = state,
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = {},
                    onBack = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(500)

        composeRule.runOnIdle { state = state.copy(error = AuthError.InvalidCredentials) }
        composeRule.mainClock.advanceTimeByFrame()
        val collapsedHeight = errorHeight()
        composeRule.mainClock.advanceTimeBy(100)
        val expandingHeight = errorHeight()
        composeRule.mainClock.advanceTimeBy(500)
        val expandedHeight = errorHeight()
        assertTrue(expandingHeight > collapsedHeight)
        assertTrue(expandingHeight < expandedHeight)

        composeRule.runOnIdle { state = state.copy(error = null) }
        composeRule.mainClock.advanceTimeByFrame()
        val removalStartHeight = errorHeight()
        composeRule.mainClock.advanceTimeBy(100)
        val shrinkingHeight = errorHeight()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithTag("requestError").assertDoesNotExist()
        assertTrue(shrinkingHeight < removalStartHeight)
        assertTrue(shrinkingHeight.value > 0f)
    }

    @Test
    fun loadingDisablesSubmissionAndFields() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PasswordScreen(
                    state = PasswordUiState(username = "user", password = "secret", submitting = true),
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("passwordSubmitButton").assertIsNotEnabled()
        composeRule.onNodeWithTag("usernameField").assertIsNotEnabled()
        composeRule.onNodeWithTag("passwordField").assertIsNotEnabled()
    }

    private fun errorHeight() =
        composeRule
            .onNodeWithTag("requestError")
            .getUnclippedBoundsInRoot()
            .let { bounds -> bounds.bottom - bounds.top }
}
