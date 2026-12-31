package ru.zpotify.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandShape

@Composable
fun ShimmerBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(BrandShape.BorderRadiusSm),
) {
    if (LocalReducedMotion.current) {
        Box(modifier.clip(shape).background(BrandColors.ColorBgAccent))
        return
    }
    val transition = rememberInfiniteTransition(label = "sharedShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = SHIMMER_DURATION_MS, easing = LinearEasing),
            ),
        label = "sharedShimmerProgress",
    )
    Box(
        modifier =
            modifier.clip(shape).drawBehind {
                val gradientWidth = size.width * SHIMMER_WIDTH_MULTIPLIER
                val startX = (1f - SHIMMER_TRAVEL_MULTIPLIER * progress) * gradientWidth
                val brush =
                    Brush.linearGradient(
                        colors =
                            listOf(
                                BrandColors.ColorBgAccent,
                                BrandColors.ColorBgHoverMid,
                                BrandColors.ColorBgAccent,
                            ),
                        start = Offset(startX, 0f),
                        end = Offset(startX + gradientWidth, 0f),
                    )
                drawRect(brush)
            },
    )
}

private const val SHIMMER_DURATION_MS = 1_400
private const val SHIMMER_WIDTH_MULTIPLIER = 2f
private const val SHIMMER_TRAVEL_MULTIPLIER = 2f
