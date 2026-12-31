package ru.zpotify.feature.auth

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PasswordSwipeBackTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun controlsHaveSpacingAndBackButtonStaysAtTop() {
        setPasswordScreen()
        val backTop = composeRule.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot().top
        val passwordBottom = composeRule.onNodeWithTag("passwordField").getUnclippedBoundsInRoot().bottom
        val submitTop = composeRule.onNodeWithTag("passwordSubmitButton").getUnclippedBoundsInRoot().top

        assertTrue(backTop.value < TOP_BACK_LIMIT_DP)
        assertTrue(submitTop > passwordBottom)
    }

    @Test
    fun fullRightSwipeNavigatesBack() {
        var backSelected = false
        setPasswordScreen(onBack = { backSelected = true })
        composeRule.onRoot().performTouchInput {
            swipe(
                start = Offset(width * LONG_SWIPE_START_FRACTION, height * SWIPE_Y_FRACTION),
                end = Offset(width * LONG_SWIPE_END_FRACTION, height * SWIPE_Y_FRACTION),
            )
        }
        composeRule.waitForIdle()
        assertTrue(backSelected)
    }

    @Test
    fun shortRightSwipeDoesNotNavigateBack() {
        var backSelected = false
        setPasswordScreen(onBack = { backSelected = true })
        composeRule.onRoot().performTouchInput {
            swipe(
                start = Offset(width * LONG_SWIPE_START_FRACTION, height * SWIPE_Y_FRACTION),
                end = Offset(width * SHORT_SWIPE_END_FRACTION, height * SWIPE_Y_FRACTION),
            )
        }
        composeRule.waitForIdle()
        assertFalse(backSelected)
    }

    private fun setPasswordScreen(onBack: () -> Unit = {}) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                PasswordScreen(
                    state = PasswordUiState(),
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = {},
                    onBack = onBack,
                )
            }
        }
    }
}

private const val TOP_BACK_LIMIT_DP = 100f
private const val LONG_SWIPE_START_FRACTION = 0.2f
private const val LONG_SWIPE_END_FRACTION = 0.9f
private const val SHORT_SWIPE_END_FRACTION = 0.3f
private const val SWIPE_Y_FRACTION = 0.2f
