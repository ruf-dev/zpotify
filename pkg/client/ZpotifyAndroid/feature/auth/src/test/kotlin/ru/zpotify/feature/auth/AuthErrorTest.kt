package ru.zpotify.feature.auth

import androidx.compose.ui.graphics.luminance
import io.grpc.Status
import io.grpc.StatusException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.core.data.SessionRejectedException
import ru.zpotify.designsystem.tokens.BrandColors
import java.io.IOException

class AuthErrorTest {
    @Test
    fun errorTextContrastMeetsNormalTextMinimum() {
        val foreground = BrandColors.ColorFgPrimary.luminance()
        val background = BrandColors.ColorBgBase.luminance()
        val contrast = (foreground + 0.05) / (background + 0.05)
        assertTrue(contrast >= 4.5)
    }

    @Test
    fun mapsRejectedCredentials() {
        assertEquals(AuthError.InvalidCredentials, StatusException(Status.UNAUTHENTICATED).toAuthError())
        assertEquals(AuthError.InvalidCredentials, StatusException(Status.PERMISSION_DENIED).toAuthError())
    }

    @Test
    fun mapsConnectivityAndSessionFailures() {
        assertEquals(AuthError.Unavailable, StatusException(Status.UNAVAILABLE).toAuthError())
        assertEquals(AuthError.Unavailable, StatusException(Status.DEADLINE_EXCEEDED).toAuthError())
        assertEquals(AuthError.Unavailable, IOException().toAuthError())
        assertEquals(
            AuthError.TelegramRejected,
            StatusException(Status.UNAUTHENTICATED).toTelegramAuthError(),
        )
        assertEquals(AuthError.SessionExpired, SessionRejectedException().toAuthError())
    }
}
