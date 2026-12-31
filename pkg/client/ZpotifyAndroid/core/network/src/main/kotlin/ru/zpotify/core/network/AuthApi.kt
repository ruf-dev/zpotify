package ru.zpotify.core.network

import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRefresher

enum class AuthMethod {
    Password,
    Telegram,
    Email,
    Google,
    Apple,
}

data class AuthMethodsInfo(
    val methods: Set<AuthMethod>,
    val telegramClientId: String?,
) {
    val telegramAvailable: Boolean
        get() = AuthMethod.Telegram in methods && telegramClientId != null
}

interface AuthApi : SessionRefresher {
    suspend fun getAuthMethods(): AuthMethodsInfo

    suspend fun authenticate(
        username: String,
        password: String,
    ): Session

    suspend fun authenticateTelegram(idToken: String): Session
}

interface LogoutApi {
    suspend fun logout()
}
