package ru.zpotify.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.zpotify.api.grpc.AuthMethods
import ru.zpotify.api.grpc.GetAuthMethods

class GrpcAuthApiMappingTest {
    @Test
    fun legacyEmptyResponseWithBotIdEnablesTelegram() {
        val response =
            GetAuthMethods.Response
                .newBuilder()
                .setTelegramBotId("legacy-bot")
                .build()
        val info = response.toAuthMethodsInfo()

        assertEquals(setOf(AuthMethod.Telegram), info.methods)
        assertEquals("legacy-bot", info.telegramClientId)
        assertTrue(info.telegramAvailable)
    }

    @Test
    fun allKnownMethodsAreMappedWithoutFilteringReservedValues() {
        val response =
            GetAuthMethods.Response
                .newBuilder()
                .addAuthMethods(AuthMethods.AuthMethod_Offline)
                .addAuthMethods(AuthMethods.AuthMethod_Telegram)
                .addAuthMethods(AuthMethods.AuthMethod_Email)
                .addAuthMethods(AuthMethods.AuthMethod_Google)
                .addAuthMethods(AuthMethods.AuthMethod_Apple)
                .setTelegramBotId("client-id")
                .build()
        val info = response.toAuthMethodsInfo()

        assertEquals(AuthMethod.entries.toSet(), info.methods)
        assertTrue(info.telegramAvailable)
    }

    @Test
    fun telegramWithoutClientIdIsNotUsable() {
        val response =
            GetAuthMethods.Response
                .newBuilder()
                .addAuthMethods(AuthMethods.AuthMethod_Telegram)
                .build()

        assertFalse(response.toAuthMethodsInfo().telegramAvailable)
    }
}
