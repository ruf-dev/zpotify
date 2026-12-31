package ru.zpotify.core.network

import ru.zpotify.core.data.ServerConfig

fun ServerConfig.toNetworkConfig(): NetworkConfig = NetworkConfig(host = host, port = port, useTls = useTls)

data class NetworkConfig(
    val host: String,
    val port: Int,
    val useTls: Boolean,
) {
    init {
        require(host.isNotBlank())
        require(port in 1..MAX_PORT)
    }

    private companion object {
        const val MAX_PORT = 65535
    }
}
