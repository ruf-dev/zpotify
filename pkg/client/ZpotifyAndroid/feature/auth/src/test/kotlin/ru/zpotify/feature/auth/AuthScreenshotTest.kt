package ru.zpotify.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.zpotify.core.network.AuthMethod
import ru.zpotify.designsystem.ZpotifyTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun methods() {
        showMethods(
            AuthMethodsUiState(
                loading = false,
                methods = setOf(AuthMethod.Telegram),
                telegramConfigured = true,
            ),
        )
        capture("methods")
    }

    @Test
    fun methodsLoading() {
        showMethods(AuthMethodsUiState(loading = true))
        capture("methods_loading")
    }

    @Test
    fun orbitalEntranceFrame() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                AuthMethodsScreen(state = AuthMethodsUiState(loading = true), onTelegram = {}, onPassword = {})
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(125)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/methods_orbital_entrance_frame.png")
    }

    @Test
    fun methodsLoadingTransitionFrame() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(AuthMethodsUiState(loading = true))
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                AuthMethodsScreen(state = state, onTelegram = {}, onPassword = {})
            }
        }
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.runOnIdle {
            state = AuthMethodsUiState(loading = false, methods = setOf(AuthMethod.Telegram), telegramConfigured = true)
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(450)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/methods_loading_transition_frame.png")
    }

    @Test
    fun logoutButtonInvokesAction() {
        var logoutSelected = false
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthSuccessScreen(onLogout = { logoutSelected = true })
            }
        }
        composeRule.onNodeWithTag("logoutButton").performClick()
        assertTrue(logoutSelected)
    }

    @Test
    fun password() {
        showPassword(PasswordUiState(username = "alex", password = "secret"))
        capture("password")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun passwordNarrowLargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        showPassword(PasswordUiState(username = "alex", password = "secret"))
        capture("password_narrow_large_font")
    }

    @Test
    fun loading() {
        showPassword(PasswordUiState(username = "alex", password = "secret", submitting = true))
        capture("loading")
    }

    @Test
    fun error() {
        showPassword(
            PasswordUiState(
                username = "alex",
                password = "secret",
                error = AuthError.InvalidCredentials,
            ),
        )
        capture("error")
    }

    @Test
    fun success() {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthSuccessScreen()
            }
        }
        capture("success")
    }

    @Test
    fun buttonProgressAnimationFrame() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(PasswordUiState(username = "alex", password = "secret"))
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
                PasswordScreen(
                    state = state,
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onPasswordVisibilityChange = {},
                    onSubmit = { state = state.copy(submitting = true) },
                    onBack = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("passwordSubmitButton").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/password_progress_frame.png")
    }

    @Test
    fun sharedBrandAnimationFrame() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = false) {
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
                    passwordContent = { sharedScope, visibilityScope, navigateBack, _ ->
                        PasswordScreen(
                            state = PasswordUiState(username = "alex", password = "secret"),
                            onUsernameChange = {},
                            onPasswordChange = {},
                            onPasswordVisibilityChange = {},
                            onSubmit = {},
                            onBack = navigateBack,
                            sharedTransitionScope = sharedScope,
                            animatedVisibilityScope = visibilityScope,
                        )
                    },
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.onNodeWithTag("passwordMethodButton").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onRoot().captureRoboImage("src/test/screenshots/shared_brand_frame.png")
    }

    private fun showMethods(state: AuthMethodsUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
                AuthMethodsScreen(
                    state = state,
                    onTelegram = {},
                    onPassword = {},
                )
            }
        }
    }

    private fun showPassword(state: PasswordUiState) {
        composeRule.setContent {
            ZpotifyTheme(reducedMotion = true) {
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
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/$name.png",
            roborazziOptions = authGoldenRoborazziOptions,
        )
    }
}

private val authGoldenRoborazziOptions =
    RoborazziOptions(
        compareOptions =
            RoborazziOptions.CompareOptions(
                changeThreshold = 0f,
                imageComparator = SimpleImageComparator(maxDistance = 0.02f),
            ),
    )
