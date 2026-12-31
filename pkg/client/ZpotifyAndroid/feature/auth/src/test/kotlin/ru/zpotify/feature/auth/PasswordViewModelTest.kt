package ru.zpotify.feature.auth

import androidx.lifecycle.SavedStateHandle
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionState
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.testing.MainDispatcherRule

class PasswordViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private class MemoryStore : SessionStore {
        var session: ru.zpotify.core.data.Session? = null

        override suspend fun read() = session

        override suspend fun write(session: ru.zpotify.core.data.Session) {
            this.session = session
        }

        override suspend fun clear() {
            session = null
        }
    }

    @Test
    fun validationRequiresBothFields() =
        runTest {
            val api = FakeAuthApi()
            val viewModel = viewModel(api)
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("   ")
            viewModel.submit()
            assertTrue(viewModel.state.value.showValidationError)
            assertTrue(api.passwordCalls.isEmpty())
        }

    @Test
    fun trimsUsernameAndPreservesPassword() =
        runTest {
            val api = FakeAuthApi()
            val store = MemoryStore()
            val viewModel = viewModel(api, store)
            viewModel.onUsernameChange("  user  ")
            viewModel.onPasswordChange("  secret  ")
            viewModel.submit()
            assertEquals(listOf("user" to "  secret  "), api.passwordCalls)
            assertEquals(api.passwordSession, store.session)
            assertTrue(viewModel.state.value.success)
        }

    @Test
    fun failureRetainsValuesAndMapsRequestError() =
        runTest {
            val api = FakeAuthApi().apply { authError = StatusException(Status.UNAUTHENTICATED) }
            val viewModel = viewModel(api)
            viewModel.onUsernameChange(" user ")
            viewModel.onPasswordChange("secret")
            viewModel.submit()
            assertEquals(AuthError.InvalidCredentials, viewModel.state.value.error)
            assertEquals(" user ", viewModel.state.value.username)
            assertEquals("secret", viewModel.state.value.password)
            assertFalse(viewModel.state.value.submitting)
        }

    @Test
    fun duplicateSubmissionsMakeOneRequest() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val api = FakeAuthApi().apply { onPassword = { gate.await() } }
            val viewModel = viewModel(api)
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("secret")
            viewModel.submit()
            viewModel.submit()
            assertEquals(1, api.passwordCalls.size)
            assertTrue(viewModel.state.value.submitting)
            gate.complete(Unit)
        }

    @Test
    fun savedStateRestoresEnteredValues() {
        val savedState =
            SavedStateHandle(
                mapOf("username" to "retained-user", "password" to "retained-password"),
            )
        val viewModel =
            PasswordViewModel(
                savedState,
                FakeAuthApi(),
                SessionRepository(MemoryStore(), FakeAuthApi(), nowMillis = { 1 }),
            )
        assertEquals("retained-user", viewModel.state.value.username)
        assertEquals("retained-password", viewModel.state.value.password)
    }

    @Test
    fun successUpdatesSharedSessionState() =
        runTest {
            val api = FakeAuthApi()
            val store = MemoryStore()
            val repository = SessionRepository(store, api, nowMillis = { 1 })
            val savedState = SavedStateHandle()
            val viewModel = PasswordViewModel(savedState, api, repository)
            viewModel.onUsernameChange("user")
            viewModel.onPasswordChange("secret")
            viewModel.submit()
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertEquals("user", viewModel.state.value.username)
            assertEquals("secret", viewModel.state.value.password)
            assertNull(savedState.get<String>("username"))
            assertNull(savedState.get<String>("password"))
        }

    private fun viewModel(
        api: FakeAuthApi,
        store: MemoryStore = MemoryStore(),
    ): PasswordViewModel =
        PasswordViewModel(
            SavedStateHandle(),
            api,
            SessionRepository(store, api, nowMillis = { 1 }),
        )
}
