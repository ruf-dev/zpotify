package ru.zpotify.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import ru.zpotify.designsystem.tokens.BrandSpacing

@Composable
fun ZpotifyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    error: String? = null,
    isError: Boolean = error != null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    fieldModifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        targetValue =
            when {
                isError -> MaterialTheme.colorScheme.error
                focused -> MaterialTheme.colorScheme.primary
                enabled -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            },
        animationSpec = motionSpec(reducedMotion),
        label = "fieldBorder",
    )
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(label) },
            isError = isError,
            interactionSource = interactionSource,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            trailingIcon = trailingIcon,
            singleLine = true,
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = borderColor,
                    unfocusedBorderColor = borderColor,
                    errorBorderColor = borderColor,
                    disabledBorderColor = borderColor,
                ),
        )
        ZpotifyErrorMessage(
            error = error,
            textModifier =
                Modifier
                    .heightIn(min = ZpotifySizes.FieldErrorMinHeight)
                    .padding(top = BrandSpacing.Space1),
        )
    }
}

@Composable
fun ZpotifyErrorMessage(
    error: String?,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val message = error.orEmpty()
    AnimatedVisibility(
        visible = error != null,
        modifier = modifier,
        enter = fadeIn(motionSpec(reducedMotion)) + expandVertically(motionSpec(reducedMotion)),
        exit = shrinkVertically(motionSpec(reducedMotion)) + fadeOut(motionSpec(reducedMotion)),
    ) {
        Text(
            text = message,
            modifier =
                textModifier
                    .fillMaxWidth()
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        error(message)
                    },
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun AsyncContent(
    loading: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier,
    skeleton: @Composable () -> Unit,
    errorContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    AnimatedContent(
        targetState =
            when {
                loading -> AsyncState.Loading
                hasError -> AsyncState.Error
                else -> AsyncState.Content
            },
        modifier = modifier,
        transitionSpec = {
            fadeIn(motionSpec(reducedMotion)).togetherWith(fadeOut(motionSpec(reducedMotion)))
        },
        label = "asyncContent",
    ) { state ->
        when (state) {
            AsyncState.Loading -> skeleton()
            AsyncState.Error -> errorContent()
            AsyncState.Content -> content()
        }
    }
}

private enum class AsyncState { Loading, Error, Content }
