package ru.zpotify.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.ServerConfig
import ru.zpotify.core.data.ServerConfigStore
import ru.zpotify.core.network.ServerConnectionTester
import javax.inject.Inject

enum class ServerSettingsError {
    InvalidAddress,
    Unreachable,
}

data class ServerSettingsUiState(
    val addressInput: String = "",
    val useTls: Boolean = true,
    val tlsExplicitlyToggled: Boolean = false,
    val testing: Boolean = false,
    val error: ServerSettingsError? = null,
    val currentServer: ServerConfig,
    val defaultServer: ServerConfig,
    val savedTick: Int = 0,
)

@HiltViewModel
class ServerSettingsViewModel
    @Inject
    constructor(
        private val store: ServerConfigStore,
        private val tester: ServerConnectionTester,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                ServerSettingsUiState(
                    addressInput = store.config.value.origin(),
                    useTls = store.config.value.useTls,
                    currentServer = store.config.value,
                    defaultServer = store.defaultConfig,
                ),
            )
        val state: StateFlow<ServerSettingsUiState> = mutableState.asStateFlow()

        fun onAddressChange(value: String) {
            mutableState.update {
                val schemeTls =
                    when {
                        value.trimStart().startsWith("http://", ignoreCase = true) -> false
                        value.trimStart().startsWith("https://", ignoreCase = true) -> true
                        else -> null
                    }
                it.copy(
                    addressInput = value,
                    useTls = schemeTls ?: it.useTls,
                    tlsExplicitlyToggled = if (schemeTls != null) false else it.tlsExplicitlyToggled,
                    error = null,
                )
            }
        }

        fun onUseTlsChange(checked: Boolean) {
            mutableState.update {
                it.copy(useTls = checked, tlsExplicitlyToggled = true, error = null)
            }
        }

        fun fillOfficialDefault() {
            mutableState.update {
                it.copy(
                    addressInput = it.defaultServer.origin(),
                    useTls = it.defaultServer.useTls,
                    tlsExplicitlyToggled = false,
                    error = null,
                )
            }
        }

        @Suppress("ReturnCount")
        fun save() {
            val current = mutableState.value
            if (current.testing) return
            val overrideTls = if (current.tlsExplicitlyToggled) current.useTls else null
            val candidate =
                ServerConfig.parse(current.addressInput, useTlsOverride = overrideTls).getOrElse {
                    mutableState.update { it.copy(error = ServerSettingsError.InvalidAddress) }
                    return
                }
            if (candidate == store.config.value) {
                mutableState.update { it.copy(error = null, savedTick = it.savedTick + 1) }
                return
            }
            mutableState.update { it.copy(testing = true, error = null) }
            viewModelScope.launch {
                try {
                    tester.testServer(candidate)
                    store.setConfig(candidate)
                    mutableState.update {
                        it.copy(
                            testing = false,
                            currentServer = candidate,
                            error = null,
                            savedTick = it.savedTick + 1,
                        )
                    }
                } catch (error: CancellationException) {
                    mutableState.update { it.copy(testing = false) }
                    throw error
                } catch (_: Exception) {
                    mutableState.update { it.copy(testing = false, error = ServerSettingsError.Unreachable) }
                }
            }
        }
    }
