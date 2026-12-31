package ru.zpotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.zpotify.core.data.PlaylistSessionState
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.network.LogoutApi
import javax.inject.Inject

@HiltViewModel
class SessionViewModel
    @Inject
    constructor(
        private val sessions: SessionRepository,
        private val authApi: LogoutApi,
        private val sessionState: PlaylistSessionState = PlaylistSessionState(),
    ) : ViewModel() {
        val state = sessions.state
        private val mutableLoggingOut = MutableStateFlow(false)
        val loggingOut = mutableLoggingOut.asStateFlow()

        init {
            viewModelScope.launch { sessions.restore() }
        }

        fun clearSharedState() {
            sessionState.clear()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        fun logout() {
            if (mutableLoggingOut.value) return
            mutableLoggingOut.value = true
            viewModelScope.launch {
                try {
                    authApi.logout()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                } finally {
                    sessions.signOut()
                    sessionState.clear()
                    mutableLoggingOut.value = false
                }
            }
        }
    }
