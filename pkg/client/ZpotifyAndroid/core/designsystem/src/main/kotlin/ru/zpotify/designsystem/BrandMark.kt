package ru.zpotify.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.zpotify.core.designsystem.R
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandSpacing

object ZpotifySizes {
    val ButtonHeight = 48.dp
    val Progress = 22.dp
    val FieldErrorMinHeight = 20.dp
    val BrandLogo = 88.dp
    val BrandLogoGlow = 120.dp
    val ContentMaxWidth = 420.dp
    val SuccessIcon = 72.dp
    val AuthControlsWidth = 320.dp
    val AuthGlow = 420.dp
    val AuthDividerHeight = 32.dp
    val AuthFooterBottom = 28.dp
    val AuthIcon = 24.dp
    val LockIcon = 16.dp
}

@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    spinning: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ZpotifyLogo(spinning = spinning)
        Spacer(Modifier.height(BrandSpacing.Space3))
        Text(
            text = stringResource(R.string.zpotify),
            style = MaterialTheme.typography.displaySmall,
            color = BrandColors.ColorFgWhite.copy(alpha = BRAND_NAME_ALPHA),
        )
    }
}

@Composable
fun ZpotifyLogo(
    modifier: Modifier = Modifier,
    spinning: Boolean = false,
) {
    val reducedMotion = LocalReducedMotion.current
    val glowAlpha = rememberLogoGlowAlpha()
    var rotationTarget by remember { mutableFloatStateOf(0f) }
    val rotation by animateFloatAsState(
        targetValue = rotationTarget,
        animationSpec = motionSpec(reducedMotion, ZpotifyMotion.LOGO_SPIN, LinearEasing),
        label = "logoSpin",
    )
    val loadingRotation = remember { Animatable(0f) }
    LaunchedEffect(spinning, reducedMotion) {
        if (reducedMotion) {
            loadingRotation.snapTo(0f)
        } else if (spinning) {
            while (true) {
                loadingRotation.animateTo(FULL_ROTATION, tween(ZpotifyMotion.LOGO_SPIN, easing = LinearEasing))
                loadingRotation.snapTo(0f)
            }
        } else if (loadingRotation.value != 0f) {
            val remaining = FULL_ROTATION - loadingRotation.value
            loadingRotation.animateTo(
                FULL_ROTATION,
                tween((ZpotifyMotion.SLOW * remaining / FULL_ROTATION).toInt(), easing = LinearEasing),
            )
            loadingRotation.snapTo(0f)
        }
    }
    Box(
        modifier = modifier.size(ZpotifySizes.BrandLogo),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .requiredSize(ZpotifySizes.BrandLogoGlow)
                    .background(
                        brush =
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        BrandColors.ColorFgAccent.copy(alpha = glowAlpha),
                                        Color.Transparent,
                                    ),
                            ),
                        shape = CircleShape,
                    ),
        )
        Image(
            painter = painterResource(R.drawable.ic_zpotify_logo),
            contentDescription = stringResource(R.string.zpotify_logo_description),
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .graphicsLayer { rotationZ = rotation + loadingRotation.value }
                    .clickable(enabled = !spinning) { rotationTarget += FULL_ROTATION },
        )
    }
}

@Composable
private fun rememberLogoGlowAlpha(): Float {
    if (LocalReducedMotion.current) return 0f
    val transition = rememberInfiniteTransition(label = "logoPulseTransition")
    val alpha by transition.animateFloat(
        initialValue = LOGO_GLOW_MAX_ALPHA,
        targetValue = 0f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(ZpotifyMotion.LOGO_PULSE, easing = ZpotifyMotion.StandardEasing),
            ),
        label = "logoPulse",
    )
    return alpha
}

private const val BRAND_NAME_ALPHA = 0.88f
private const val LOGO_GLOW_MAX_ALPHA = 0.35f
private const val FULL_ROTATION = 360f
