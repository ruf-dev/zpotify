package ru.zpotify.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import ru.zpotify.designsystem.BrandMark
import ru.zpotify.designsystem.EdgeEntrance
import ru.zpotify.designsystem.EntranceEdge
import ru.zpotify.designsystem.LocalReducedMotion
import ru.zpotify.designsystem.ZpotifyActionButton
import ru.zpotify.designsystem.ZpotifyErrorMessage
import ru.zpotify.designsystem.ZpotifyMotion
import ru.zpotify.designsystem.ZpotifyTextField
import ru.zpotify.designsystem.motionSpec
import ru.zpotify.designsystem.swipeBack
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PasswordScreen(
    state: PasswordUiState,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasswordVisibilityChange: () -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val validationMessage =
        if (state.showValidationError) {
            stringResource(R.string.required_fields)
        } else {
            null
        }
    AuthScreenContainer(modifier.swipeBack(enabled = !state.submitting, onBack = onBack)) {
        EdgeEntrance(
            edge = EntranceEdge.Right,
            modifier = Modifier.align(Alignment.Center),
            delayMillis = ZpotifyMotion.ENTRANCE_BRAND_DELAY,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(BrandSpacing.Space5),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BrandMark(
                    modifier =
                        Modifier.sharedBrandElement(
                            sharedTransitionScope,
                            animatedVisibilityScope,
                        ),
                )
                Spacer(Modifier.height(BrandSpacing.Space4))
                Text(
                    text = stringResource(R.string.sign_in),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(BrandSpacing.Space5))
                ZpotifyTextField(
                    value = state.username,
                    onValueChange = onUsernameChange,
                    label = stringResource(R.string.username),
                    enabled = !state.submitting,
                    isError = state.showValidationError && state.username.isBlank(),
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    fieldModifier =
                        Modifier
                            .testTag("usernameField")
                            .semantics {
                                contentType = ContentType.Username
                                if (state.showValidationError && state.username.isBlank()) {
                                    error(validationMessage.orEmpty())
                                }
                            },
                )
                Spacer(Modifier.height(BrandSpacing.Space3))
                ZpotifyTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = stringResource(R.string.password),
                    enabled = !state.submitting,
                    isError = state.showValidationError && state.password.isBlank(),
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    visualTransformation =
                        if (state.passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                    trailingIcon = {
                        IconButton(onClick = onPasswordVisibilityChange) {
                            Icon(
                                imageVector =
                                    if (state.passwordVisible) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                contentDescription =
                                    stringResource(
                                        if (state.passwordVisible) R.string.hide_password else R.string.show_password,
                                    ),
                            )
                        }
                    },
                    fieldModifier =
                        Modifier
                            .testTag("passwordField")
                            .semantics {
                                contentType = ContentType.Password
                                if (state.showValidationError && state.password.isBlank()) {
                                    error(validationMessage.orEmpty())
                                }
                            },
                )
                ZpotifyErrorMessage(
                    error = validationMessage,
                    modifier = Modifier.fillMaxWidth().testTag("validationError"),
                    textModifier = Modifier.padding(vertical = BrandSpacing.Space3),
                )
                AnimatedError(
                    error = state.error,
                    modifier = Modifier.fillMaxWidth().testTag("requestError"),
                )
                AnimatedVisibility(
                    visible = state.success,
                    enter = fadeIn(motionSpec(reducedMotion)),
                    exit = fadeOut(motionSpec(reducedMotion)),
                ) {
                    Text(
                        text = stringResource(R.string.signed_in),
                        modifier = Modifier.padding(vertical = BrandSpacing.Space2),
                        color = BrandColors.ColorSuccess,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(BrandSpacing.Space4))
                ZpotifyActionButton(
                    text = stringResource(R.string.sign_in),
                    onClick = onSubmit,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.success,
                    loading = state.submitting,
                    containerColor = BrandColors.ColorFgAccent,
                    testTag = "passwordSubmitButton",
                )
            }
        }
        EdgeEntrance(
            edge = EntranceEdge.Left,
            modifier = Modifier.align(Alignment.TopStart).padding(BrandSpacing.Space2),
        ) {
            IconButton(
                onClick = onBack,
                enabled = !state.submitting,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
        }
    }
}
