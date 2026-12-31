package ru.zpotify

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.zpotify.core.data.InMemoryServerConfigStore
import ru.zpotify.core.data.ServerConfig

class AppModuleTest {
    @Test
    fun networkConfigUsesGeneratedEnvironment() {
        val expected = ServerConfig(BuildConfig.BACKEND_HOST, BuildConfig.BACKEND_PORT, BuildConfig.BACKEND_USE_TLS)
        val provider = AppModule.serverChannelProvider(InMemoryServerConfigStore(expected))
        val config = AppModule.networkConfig(provider)

        assertEquals(expected.host, config.host)
        assertEquals(expected.port, config.port)
        assertEquals(expected.useTls, config.useTls)
    }
}
