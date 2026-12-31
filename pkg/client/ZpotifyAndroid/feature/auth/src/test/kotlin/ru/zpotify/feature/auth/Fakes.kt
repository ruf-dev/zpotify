package ru.zpotify.feature.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.zpotify.core.data.Session
import ru.zpotify.core.network.AuthApi
import ru.zpotify.core.network.AuthMethod
import ru.zpotify.core.network.AuthMethodsInfo

internal class FakeAuthApi : AuthApi {
    var methods =
        AuthMethodsInfo(
            methods = linkedSetOf(AuthMethod.Password, AuthMethod.Telegram),
            telegramClientId = "client-id",
        )
    var methodsError: Throwable? = null
    var methodsCalls: Int = 0
    var passwordSession = Session("access", "refresh", 100, 200)
    var telegramSession = Session("telegram-access", "telegram-refresh", 100, 200)
    var authError: Throwable? = null
    var passwordCalls = mutableListOf<Pair<String, String>>()
    var telegramCalls = mutableListOf<String>()
    var onPassword: suspend () -> Unit = {}

    override suspend fun getAuthMethods(): AuthMethodsInfo {
        methodsCalls++
        methodsError?.let { throw it }
        return methods
    }

    override suspend fun authenticate(
        username: String,
        password: String,
    ): Session {
        passwordCalls += username to password
        onPassword()
        authError?.let { throw it }
        return passwordSession
    }

    override suspend fun authenticateTelegram(idToken: String): Session {
        telegramCalls += idToken
        authError?.let { throw it }
        return telegramSession
    }

    override suspend fun refresh(refreshToken: String): Session = error("Not used")
}

internal class FakeTelegramController(
    override val configured: Boolean = true,
) : TelegramLoginController {
    private val mutableEvents = MutableStateFlow<TelegramLoginEvent?>(null)
    override val events: StateFlow<TelegramLoginEvent?> = mutableEvents
    var starts = 0
    var startError: AuthError? = null

    override fun consumeEvent(event: TelegramLoginEvent): Boolean = mutableEvents.compareAndSet(event, null)

    override fun start(
        activity: android.app.Activity,
        clientId: String,
    ): AuthError? {
        starts++
        return startError
    }

    override fun handleIntent(intent: android.content.Intent): Boolean = false

    suspend fun emit(event: TelegramLoginEvent) {
        mutableEvents.value = event
    }
}
