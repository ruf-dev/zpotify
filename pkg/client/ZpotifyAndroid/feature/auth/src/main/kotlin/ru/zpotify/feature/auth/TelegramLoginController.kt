package ru.zpotify.feature.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.telegram.login.LoginData
import org.telegram.login.LoginError
import org.telegram.login.TelegramLogin
import java.net.URI
import java.security.MessageDigest

sealed interface TelegramLoginEvent {
    val sequence: Long

    class Success(
        val idToken: String,
        override val sequence: Long = 0,
    ) : TelegramLoginEvent {
        override fun toString(): String = "Success(redacted)"
    }

    data class Failure(
        val error: AuthError,
        override val sequence: Long = 0,
    ) : TelegramLoginEvent
}

interface TelegramLoginController {
    val configured: Boolean
    val events: StateFlow<TelegramLoginEvent?>

    fun consumeEvent(event: TelegramLoginEvent): Boolean

    fun start(
        activity: Activity,
        clientId: String,
    ): AuthError?

    fun handleIntent(intent: Intent): Boolean
}

interface TelegramClientIdStore {
    fun read(): String?

    fun write(clientId: String)
}

class SharedPreferencesTelegramClientIdStore(
    context: Context,
) : TelegramClientIdStore {
    private val preferences =
        context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        )

    override fun read(): String? = preferences.getString(CLIENT_ID_KEY, null)?.takeIf(String::isNotBlank)

    override fun write(clientId: String) {
        preferences.edit().putString(CLIENT_ID_KEY, clientId).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "telegram_login"
        const val CLIENT_ID_KEY = "client_id"
    }
}

internal interface TelegramSdkBridge {
    fun init(
        clientId: String,
        redirectUri: String,
    )

    fun startLogin(activity: Activity)

    fun handleLoginResponse(
        uri: Uri,
        onSuccess: (LoginData) -> Unit,
        onError: (LoginError) -> Unit,
    )
}

private object OfficialTelegramSdkBridge : TelegramSdkBridge {
    override fun init(
        clientId: String,
        redirectUri: String,
    ) {
        TelegramLogin.init(
            clientId = clientId,
            redirectUri = redirectUri,
            scopes = listOf("profile", "telegram:bot_access"),
        )
    }

    override fun startLogin(activity: Activity) {
        TelegramLogin.startLogin(activity)
    }

    override fun handleLoginResponse(
        uri: Uri,
        onSuccess: (LoginData) -> Unit,
        onError: (LoginError) -> Unit,
    ) {
        TelegramLogin.handleLoginResponse(uri, onSuccess, onError)
    }
}

class OfficialTelegramLoginAdapter private constructor(
    private val redirectUri: String,
    private val clientIdStore: TelegramClientIdStore,
    private val sdk: TelegramSdkBridge,
) : TelegramLoginController {
    constructor(
        redirectUri: String,
        clientIdStore: TelegramClientIdStore,
    ) : this(redirectUri, clientIdStore, OfficialTelegramSdkBridge)

    private val redirect = TelegramRedirect.parse(redirectUri)
    private val mutableEvents = MutableStateFlow<TelegramLoginEvent?>(null)
    private val stateLock = Any()
    private val consumedCallbacks = mutableSetOf<String>()
    private var authenticationActive = false
    private var callbackRetired = false
    private var configuredClientId: String? = null
    private var nextSequence = 0L

    override val configured: Boolean = redirect != null
    override val events: StateFlow<TelegramLoginEvent?> = mutableEvents

    override fun consumeEvent(event: TelegramLoginEvent): Boolean = mutableEvents.compareAndSet(event, null)

    @Suppress("ReturnCount")
    override fun start(
        activity: Activity,
        clientId: String,
    ): AuthError? {
        val validRedirect = redirect
        if (validRedirect == null || clientId.isBlank()) return AuthError.Configuration
        return try {
            synchronized(stateLock) {
                if (authenticationActive) return null
                mutableEvents.value = null
                sdk.init(clientId, validRedirect.uri.toString())
                clientIdStore.write(clientId)
                configuredClientId = clientId
                authenticationActive = true
                callbackRetired = false
            }
            sdk.startLogin(activity)
            null
        } catch (_: RuntimeException) {
            synchronized(stateLock) {
                authenticationActive = false
            }
            AuthError.Unavailable
        }
    }

    override fun handleIntent(intent: Intent): Boolean {
        val data = validCallbackData(intent) ?: return false
        val action = synchronized(stateLock) { prepareCallback(data) }
        return when (action) {
            CallbackAction.RETIRE -> true
            CallbackAction.EXCHANGE -> exchangeCallback(data)
        }
    }

    private fun validCallbackData(intent: Intent): Uri? {
        val validRedirect = redirect ?: return null
        if (intent.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        val callback = runCatching { URI(data.toString()) }.getOrNull() ?: return null
        return if (validRedirect.accepts(callback)) data else null
    }

    @Suppress("ReturnCount")
    private fun prepareCallback(data: Uri): CallbackAction {
        val validRedirect = redirect ?: return CallbackAction.RETIRE
        val fingerprint = callbackFingerprint(data.toString())
        if (!consumedCallbacks.add(fingerprint)) return CallbackAction.RETIRE
        val clientId = configuredClientId ?: clientIdStore.read()
        if (clientId == null) {
            authenticationActive = false
            callbackRetired = true
            publish(TelegramLoginEvent.Failure(AuthError.Configuration))
            return CallbackAction.RETIRE
        }
        try {
            sdk.init(clientId, validRedirect.uri.toString())
            configuredClientId = clientId
        } catch (_: RuntimeException) {
            authenticationActive = false
            callbackRetired = true
            publish(TelegramLoginEvent.Failure(AuthError.Configuration))
            return CallbackAction.RETIRE
        }
        if (!authenticationActive) {
            if (!callbackRetired) {
                publish(TelegramLoginEvent.Failure(AuthError.Cancelled))
            }
            callbackRetired = true
            return CallbackAction.RETIRE
        }
        callbackRetired = true
        return CallbackAction.EXCHANGE
    }

    private fun exchangeCallback(data: Uri): Boolean {
        try {
            sdk.handleLoginResponse(
                uri = data,
                onSuccess = { loginData ->
                    val event =
                        if (loginData.idToken.isBlank()) {
                            TelegramLoginEvent.Failure(AuthError.Unknown)
                        } else {
                            TelegramLoginEvent.Success(loginData.idToken)
                        }
                    completeAuthentication(event)
                },
                onError = { error ->
                    val message = error.message.lowercase()
                    val mapped =
                        if ("access_denied" in message || "cancel" in message) {
                            AuthError.Cancelled
                        } else {
                            AuthError.Unknown
                        }
                    completeAuthentication(TelegramLoginEvent.Failure(mapped))
                },
            )
        } catch (_: RuntimeException) {
            completeAuthentication(TelegramLoginEvent.Failure(AuthError.Cancelled))
        }
        return true
    }

    private enum class CallbackAction {
        RETIRE,
        EXCHANGE,
    }

    private fun completeAuthentication(event: TelegramLoginEvent) {
        synchronized(stateLock) {
            authenticationActive = false
            publish(event)
        }
    }

    private fun publish(event: TelegramLoginEvent) {
        nextSequence++
        val sequenced =
            when (event) {
                is TelegramLoginEvent.Success -> TelegramLoginEvent.Success(event.idToken, nextSequence)
                is TelegramLoginEvent.Failure -> event.copy(sequence = nextSequence)
            }
        mutableEvents.value = sequenced
    }

    private fun callbackFingerprint(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    internal companion object {
        fun forTesting(
            redirectUri: String,
            clientIdStore: TelegramClientIdStore,
            sdk: TelegramSdkBridge,
        ): OfficialTelegramLoginAdapter = OfficialTelegramLoginAdapter(redirectUri, clientIdStore, sdk)
    }
}

internal data class TelegramRedirect(
    val uri: URI,
) {
    fun accepts(callback: URI): Boolean =
        callback.scheme == uri.scheme &&
            callback.host == uri.host &&
            callback.path == uri.path &&
            callback.port == -1 &&
            callback.fragment == null

    companion object {
        private val HostPattern = Regex("app[0-9]+-login\\.tg\\.dev")

        fun parse(value: String): TelegramRedirect? {
            val uri = runCatching { URI(value) }.getOrNull() ?: return null
            val valid =
                uri.scheme == "https" &&
                    uri.host?.matches(HostPattern) == true &&
                    uri.path == "/tglogin" &&
                    uri.port == -1 &&
                    uri.userInfo == null &&
                    uri.fragment == null &&
                    uri.query == null
            return if (valid) TelegramRedirect(uri) else null
        }
    }
}
