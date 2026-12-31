package ru.zpotify.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerConfigTest {
    @Test
    fun parsesBareDomainAndCustomPortsAndHttp() {
        val bare = ServerConfig.parse("zpotify.ru").getOrThrow()
        assertEquals(ServerConfig("zpotify.ru", 443, true), bare)
        assertEquals("https://zpotify.ru", bare.origin())

        val withPort = ServerConfig.parse("example.org:8443/").getOrThrow()
        assertEquals(ServerConfig("example.org", 8443, true), withPort)
        assertEquals("https://example.org:8443", withPort.origin())

        val lan = ServerConfig.parse("http://192.168.1.38:8085").getOrThrow()
        assertEquals(ServerConfig("192.168.1.38", 8085, false), lan)
        assertEquals("http://192.168.1.38:8085", lan.origin())
        assertEquals(
            "http://192.168.1.38:8085",
            ServerConfig.parse("http://192.168.1.38:8085", useTlsOverride = false).getOrThrow().origin(),
        )
        assertEquals(80, ServerConfig.parse("http://192.168.1.38", useTlsOverride = false).getOrThrow().port)

        val httpsCustom = ServerConfig.parse("https://my.server:9443", useTlsOverride = true).getOrThrow()
        assertEquals(9443, httpsCustom.port)
        assertTrue(httpsCustom.useTls)
    }

    @Test
    fun rejectsPathsCredentialsAndBadInput() {
        assertTrue(ServerConfig.parse("").isFailure)
        assertTrue(ServerConfig.parse("   ").isFailure)
        assertTrue(ServerConfig.parse("https://zpotify.ru/api").isFailure)
        assertTrue(ServerConfig.parse("https://user:pw@zpotify.ru").isFailure)
        assertFalse(ServerConfig.parse("https://zpotify.ru/").isFailure)
    }
}
