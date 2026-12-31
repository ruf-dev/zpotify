package ru.zpotify

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionState
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.network.AuthApi
import ru.zpotify.core.network.AuthMethodsInfo
import ru.zpotify.core.network.LogoutApi
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

class SessionViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private class MemoryStore(
        var session: Session?,
    ) : SessionStore {
        override suspend fun read(): Session? = session

        override suspend fun write(session: Session) {
            this.session = session
        }

        override suspend fun clear() {
            session = null
        }
    }

    private class TestAuthApi :
        AuthApi,
        LogoutApi {
        var logoutCalls = 0
        var logoutError: Throwable? = null

        override suspend fun getAuthMethods(): AuthMethodsInfo = error("Not used")

        override suspend fun authenticate(
            username: String,
            password: String,
        ): Session = error("Not used")

        override suspend fun authenticateTelegram(idToken: String): Session = error("Not used")

        override suspend fun refresh(refreshToken: String): Session = error("Not used")

        override suspend fun logout() {
            logoutCalls++
            logoutError?.let { throw it }
        }
    }

    @Test
    fun startupRestoresBeforeShowingDestination() =
        runTest {
            val store = MemoryStore(Session("access", "refresh", 100, 200))
            val repository = SessionRepository(store, TestAuthApi()) { 1 }
            val viewModel = SessionViewModel(repository, TestAuthApi())
            assertEquals(SessionState.SignedIn, viewModel.state.value)
        }

    @Test
    fun logoutClearsLocalSessionWhenServerLogoutFails() =
        runTest {
            val store = MemoryStore(Session("access", "refresh", 100, 200))
            val api = TestAuthApi().apply { logoutError = IOException() }
            val repository = SessionRepository(store, api) { 1 }
            val viewModel = SessionViewModel(repository, api)
            viewModel.logout()
            assertEquals(1, api.logoutCalls)
            assertEquals(SessionState.SignedOut, viewModel.state.value)
            assertNull(store.session)
            assertFalse(viewModel.loggingOut.value)
        }
}
