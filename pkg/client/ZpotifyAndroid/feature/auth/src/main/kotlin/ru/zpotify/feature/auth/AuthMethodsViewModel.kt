package ru.zpotify.feature.auth

import android.app.Activity
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.InMemoryServerConfigStore
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.network.AuthApi
import ru.zpotify.core.network.AuthMethod
import javax.inject.Inject

data class AuthMethodsUiState(
    val loading: Boolean = true,
    val methods: Set<AuthMethod> = emptySet(),
    val telegramConfigured: Boolean = false,
    val telegramSubmitting: Boolean = false,
    val error: AuthError? = null,
    val success: Boolean = false,
    val server: ServerConfig? = null,
) {
    val passwordAvailable: Boolean
        get() = AuthMethod.Password in methods

    val telegramAvailable: Boolean
        get() = AuthMethod.Telegram in methods
}

private const val DEFAULT_HTTPS_PORT = 443

@HiltViewModel
class AuthMethodsViewModel
    @Inject
    constructor(
        private val authApi: AuthApi,
        private val sessions: SessionRepository,
        private val telegram: TelegramLoginController,
        private val serverStore: ServerConfigStore =
            InMemoryServerConfigStore(ServerConfig("zpotify.ru", DEFAULT_HTTPS_PORT, true)),
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                AuthMethodsUiState(
                    loading = false,
                    telegramConfigured = telegram.configured,
                    server = serverStore.config.value,
                ),
            )
        val state: StateFlow<AuthMethodsUiState> = mutableState.asStateFlow()
        private var clientId: String? = null
        private var loadJob: Job? = null

        init {
            load()
            viewModelScope.launch {
                serverStore.config.drop(1).collect { updated ->
                    mutableState.update { it.copy(server = updated) }
                    load()
                }
            }
            viewModelScope.launch {
                telegram.events.collect { event ->
                    if (event != null && telegram.consumeEvent(event)) {
                        handleTelegramEvent(event)
                    }
                }
            }
        }

        @Suppress("TooGenericExceptionCaught")
        fun load() {
            loadJob?.cancel()
            mutableState.update { it.copy(loading = true, error = null) }
            val job =
                viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        val methods = authApi.getAuthMethods()
                        clientId = methods.telegramClientId
                        val telegramUsable = methods.telegramAvailable && telegram.configured
                        val visibleMethods =
                            methods.methods
                                .filterTo(linkedSetOf()) { method -> method == AuthMethod.Telegram && telegramUsable }
                                .apply { add(AuthMethod.Password) }
                        mutableState.update {
                            it.copy(
                                loading = false,
                                methods = visibleMethods,
                                error = null,
                            )
                        }
                    } catch (error: CancellationException) {
                        mutableState.update { it.copy(loading = false) }
                        throw error
                    } catch (error: Exception) {
                        Log.w(LOG_TAG, "GetAuthMethods failed: ${error.authDiagnostic()}")
                        mutableState.update {
                            it.copy(loading = false, methods = emptySet(), error = error.toAuthError())
                        }
                    }
                }
            loadJob = job
            job.invokeOnCompletion { if (loadJob === job) loadJob = null }
            job.start()
        }

        fun startTelegram(activity: Activity) {
            val current = mutableState.value
            if (current.telegramSubmitting || current.loading || current.success) return
            val id = clientId.orEmpty()
            val configurationError =
                when {
                    !current.telegramConfigured || id.isBlank() -> AuthError.Configuration
                    !current.telegramAvailable -> AuthError.Unavailable
                    else -> null
                }
            if (configurationError != null) {
                mutableState.update { it.copy(error = configurationError) }
                return
            }
            mutableState.update { it.copy(telegramSubmitting = true, error = null) }
            val error = telegram.start(activity, id)
            if (error != null) {
                mutableState.update { it.copy(telegramSubmitting = false, error = error) }
            }
        }

        private suspend fun handleTelegramEvent(event: TelegramLoginEvent) {
            when (event) {
                is TelegramLoginEvent.Failure -> {
                    mutableState.update {
                        it.copy(telegramSubmitting = false, error = event.error)
                    }
                }

                is TelegramLoginEvent.Success -> {
                    authenticateTelegram(event.idToken)
                }
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun authenticateTelegram(idToken: String) {
            mutableState.update { it.copy(telegramSubmitting = true, error = null) }
            try {
                val session = authApi.authenticateTelegram(idToken)
                sessions.save(session)
                mutableState.update { it.copy(telegramSubmitting = false, success = true) }
            } catch (error: CancellationException) {
                mutableState.update { it.copy(telegramSubmitting = false) }
                throw error
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(telegramSubmitting = false, error = error.toTelegramAuthError(), success = false)
                }
            }
        }
    }

private const val LOG_TAG = "AuthMethods"
