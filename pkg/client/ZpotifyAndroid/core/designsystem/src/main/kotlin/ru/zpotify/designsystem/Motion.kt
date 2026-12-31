package ru.zpotify.designsystem

import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import ru.zpotify.designsystem.tokens.BrandMotion

object ZpotifyMotion {
    const val QUICK = BrandMotion.EaseQuickMillis
    const val DEFAULT = BrandMotion.EaseDefaultMillis
    const val SLOW = BrandMotion.EaseSlowMillis
    const val LOGO_PULSE = 2_200
    const val LOGO_SPIN = 8_000
    const val ENTRANCE_BRAND_DELAY = 100
    const val ENTRANCE_TAGLINE_DELAY = 280
    const val ENTRANCE_DIVIDER_DELAY = 340
    const val ENTRANCE_ACTIONS_DELAY = 380
    const val ENTRANCE_FOOTER_DELAY = 540
    const val ORBIT_TOP_DELAY = 0
    const val ORBIT_MIDDLE_DELAY = 100
    const val ORBIT_BOTTOM_DELAY = 50
    val StandardEasing: Easing = BrandMotion.EaseDefaultEasing
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

fun motionDuration(
    reducedMotion: Boolean,
    duration: Int,
): Int = if (reducedMotion) 0 else duration

fun <T> motionSpec(
    reducedMotion: Boolean,
    duration: Int = ZpotifyMotion.DEFAULT,
    easing: Easing = ZpotifyMotion.StandardEasing,
) = tween<T>(motionDuration(reducedMotion, duration), easing = easing)

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val scale = remember { mutableFloatStateOf(readAnimationScale(context)) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(
                    selfChange: Boolean,
                    uri: Uri?,
                ) {
                    scale.floatValue = readAnimationScale(context)
                }
            }
        val resolver = context.contentResolver
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return scale.floatValue == 0f
}

private fun readAnimationScale(context: android.content.Context): Float =
    minOf(
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ),
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            1f,
        ),
    )
