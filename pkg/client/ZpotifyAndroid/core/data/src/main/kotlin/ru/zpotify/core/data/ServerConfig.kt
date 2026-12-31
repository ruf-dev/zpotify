package ru.zpotify.core.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI

data class ServerConfig(
    val host: String,
    val port: Int,
    val useTls: Boolean,
) {
    init {
        require(host.isNotBlank() && host.none { it.isWhitespace() || it == '/' }) { "Invalid server host" }
        require(port in 1..MAX_PORT) { "Invalid server port" }
    }

    private val defaultPort: Int
        get() = if (useTls) HTTPS_PORT else HTTP_PORT

    fun authority(): String {
        val formattedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
        return if (port == defaultPort) formattedHost else "$formattedHost:$port"
    }

    fun origin(): String = "${if (useTls) "https" else "http"}://${authority()}"

    companion object {
        private const val MAX_PORT = 65535
        private const val HTTPS_PORT = 443
        private const val HTTP_PORT = 80

        fun parse(
            input: String,
            useTlsOverride: Boolean? = null,
        ): Result<ServerConfig> {
            val raw = input.trim()
            if (raw.isEmpty() || raw.any { it.isWhitespace() }) {
                return Result.failure(IllegalArgumentException("Server address is blank or contains spaces"))
            }
            val explicitUseTls =
                when {
                    raw.startsWith("http://", ignoreCase = true) -> false
                    raw.startsWith("https://", ignoreCase = true) -> true
                    else -> null
                }
            val useTls = useTlsOverride ?: explicitUseTls ?: true
            val scheme = if (useTls) "https" else "http"
            val withoutScheme = raw.substringAfter("://", raw).trimEnd('/')
            return runCatching {
                val uri = URI("$scheme://$withoutScheme")
                require(uri.rawUserInfo == null) { "Credentials in address are not supported" }
                require(uri.rawQuery == null && uri.rawFragment == null) { "Query or fragment in server address" }
                val path = uri.path.orEmpty()
                require(path.isEmpty() || path == "/") { "Server address must not contain a path" }
                val host =
                    uri.host
                        ?.removePrefix("[")
                        ?.removeSuffix("]")
                        .orEmpty()
                require(host.isNotBlank()) { "Missing host" }
                val port =
                    if (uri.port != -1) {
                        uri.port
                    } else if (useTls) {
                        HTTPS_PORT
                    } else {
                        HTTP_PORT
                    }
                ServerConfig(host = host, port = port, useTls = useTls)
            }
        }
    }
}

interface ServerConfigStore {
    val config: StateFlow<ServerConfig>
    val defaultConfig: ServerConfig

    fun setConfig(config: ServerConfig)

    fun resetToDefault()
}

class SharedPreferencesServerConfigStore(
    private val prefs: SharedPreferences,
    override val defaultConfig: ServerConfig,
) : ServerConfigStore {
    private val mutableConfig = MutableStateFlow(readInitial())
    override val config: StateFlow<ServerConfig> = mutableConfig.asStateFlow()

    override fun setConfig(config: ServerConfig) {
        prefs
            .edit()
            .putString(KEY_HOST, config.host)
            .putInt(KEY_PORT, config.port)
            .putBoolean(KEY_TLS, config.useTls)
            .apply()
        mutableConfig.value = config
    }

    override fun resetToDefault() {
        prefs.edit().clear().apply()
        mutableConfig.value = defaultConfig
    }

    private fun readInitial(): ServerConfig {
        val host = prefs.getString(KEY_HOST, null) ?: return defaultConfig
        val port = prefs.getInt(KEY_PORT, -1)
        val useTls = prefs.getBoolean(KEY_TLS, defaultConfig.useTls)
        return runCatching { ServerConfig(host = host, port = port, useTls = useTls) }.getOrDefault(defaultConfig)
    }

    private companion object {
        const val KEY_HOST = "host"
        const val KEY_PORT = "port"
        const val KEY_TLS = "use_tls"
    }
}

class InMemoryServerConfigStore(
    override val defaultConfig: ServerConfig,
) : ServerConfigStore {
    private val mutableConfig = MutableStateFlow(defaultConfig)
    override val config: StateFlow<ServerConfig> = mutableConfig.asStateFlow()

    override fun setConfig(config: ServerConfig) {
        mutableConfig.value = config
    }

    override fun resetToDefault() {
        mutableConfig.value = defaultConfig
    }
}
