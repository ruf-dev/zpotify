package ru.zpotify.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.zpotify.core.designsystem.R
import ru.zpotify.designsystem.tokens.BrandShape
import ru.zpotify.designsystem.tokens.BrandSpacing

@Composable
fun ZpotifyActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    leadingIcon: (@Composable () -> Unit)? = null,
    testTag: String? = null,
    cornerRadius: Dp = BrandShape.BorderRadiusMd,
    borderColor: Color? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = motionSpec(reducedMotion, ZpotifyMotion.QUICK),
        label = "buttonPress",
    )
    val corner by animateDpAsState(
        targetValue = if (loading) BrandShape.BorderRadiusPill else cornerRadius,
        animationSpec = motionSpec(reducedMotion),
        label = "buttonShape",
    )
    val color by animateColorAsState(
        targetValue =
            when {
                loading -> containerColor.copy(alpha = 0.85f)
                enabled -> containerColor
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
        animationSpec = motionSpec(reducedMotion),
        label = "buttonColor",
    )
    val loadingDescription = stringResource(R.string.loading)
    val animatedBorderColor = rememberButtonBorderColor(borderColor, enabled)
    val tagModifier = if (testTag == null) Modifier else Modifier.testTag(testTag)
    Button(
        onClick = onClick,
        modifier =
            modifier
                .then(tagModifier)
                .height(ZpotifySizes.ButtonHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.semantics { if (loading) stateDescription = loadingDescription },
        enabled = enabled && !loading,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(corner),
        border = borderColor?.let { BorderStroke(1.dp, animatedBorderColor) },
        colors =
            ButtonDefaults.buttonColors(
                containerColor = color,
                contentColor = contentColor,
                disabledContainerColor = color,
                disabledContentColor = contentColor.copy(alpha = 0.65f),
            ),
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = {
                (fadeIn(motionSpec(reducedMotion)) + scaleIn(motionSpec(reducedMotion), initialScale = 0.85f))
                    .togetherWith(
                        fadeOut(motionSpec(reducedMotion)) +
                            scaleOut(motionSpec(reducedMotion), targetScale = 0.85f),
                    )
            },
            label = "buttonProgress",
        ) { isLoading ->
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    if (reducedMotion) {
                        CircularProgressIndicator(
                            progress = { 0.65f },
                            modifier = Modifier.size(ZpotifySizes.Progress),
                            color = contentColor,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(ZpotifySizes.Progress),
                            color = contentColor,
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        leadingIcon?.invoke()
                        if (leadingIcon != null) Spacer(Modifier.width(BrandSpacing.Space10))
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberButtonBorderColor(
    borderColor: Color?,
    enabled: Boolean,
): Color {
    val color by animateColorAsState(
        targetValue = (borderColor ?: Color.Transparent).copy(alpha = if (enabled) 1f else DISABLED_BORDER_ALPHA),
        animationSpec = motionSpec(LocalReducedMotion.current),
        label = "buttonBorder",
    )
    return color
}

private const val DISABLED_BORDER_ALPHA = 0.2f
