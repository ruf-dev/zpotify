package ru.zpotify.feature.auth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.network.AuthApi
import javax.inject.Inject

data class PasswordUiState(
    val username: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val submitting: Boolean = false,
    val showValidationError: Boolean = false,
    val error: AuthError? = null,
    val success: Boolean = false,
)

@HiltViewModel
class PasswordViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val authApi: AuthApi,
        private val sessions: SessionRepository,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                PasswordUiState(
                    username = savedState[USERNAME_KEY] ?: "",
                    password = savedState[PASSWORD_KEY] ?: "",
                ),
            )
        val state: StateFlow<PasswordUiState> = mutableState.asStateFlow()

        fun onUsernameChange(value: String) {
            savedState[USERNAME_KEY] = value
            mutableState.update {
                it.copy(username = value, showValidationError = false, error = null, success = false)
            }
        }

        fun onPasswordChange(value: String) {
            savedState[PASSWORD_KEY] = value
            mutableState.update {
                it.copy(password = value, showValidationError = false, error = null, success = false)
            }
        }

        fun onPasswordVisibilityChange() {
            mutableState.update { it.copy(passwordVisible = !it.passwordVisible) }
        }

        @Suppress("TooGenericExceptionCaught")
        fun submit() {
            val current = mutableState.value
            if (current.submitting || current.success) return
            if (current.username.isBlank() || current.password.isBlank()) {
                mutableState.update { it.copy(showValidationError = true, error = null) }
                return
            }
            val username = current.username.trim()
            val password = current.password
            mutableState.update {
                it.copy(submitting = true, showValidationError = false, error = null, success = false)
            }
            viewModelScope.launch {
                try {
                    val session = authApi.authenticate(username, password)
                    sessions.save(session)
                    savedState.remove<String>(USERNAME_KEY)
                    savedState.remove<String>(PASSWORD_KEY)
                    mutableState.update { it.copy(submitting = false, success = true) }
                } catch (error: CancellationException) {
                    mutableState.update { it.copy(submitting = false) }
                    throw error
                } catch (error: Exception) {
                    mutableState.update {
                        it.copy(submitting = false, error = error.toAuthError(), success = false)
                    }
                }
            }
        }

        private companion object {
            const val USERNAME_KEY = "username"
            const val PASSWORD_KEY = "password"
        }
    }
