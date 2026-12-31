package ru.zpotify.feature.auth

import android.app.Activity
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.zpotify.core.data.Session
import ru.zpotify.core.data.SessionRepository
import ru.zpotify.core.data.SessionState
import ru.zpotify.core.data.SessionStore
import ru.zpotify.core.network.AuthMethod
import ru.zpotify.core.network.AuthMethodsInfo
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthMethodsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private class MemoryStore : SessionStore {
        var session: Session? = null

        override suspend fun read() = session

        override suspend fun write(session: Session) {
            this.session = session
        }

        override suspend fun clear() {
            session = null
        }
    }

    @Test
    fun loadsTelegramMethodAndClientId() =
        runTest {
            val api = FakeAuthApi()
            val viewModel = viewModel(api)
            assertFalse(viewModel.state.value.loading)
            assertTrue(viewModel.state.value.telegramAvailable)
            assertTrue(viewModel.state.value.telegramConfigured)
            assertTrue(viewModel.state.value.passwordAvailable)
        }

    @Test
    fun passwordResponseIsAvailableWithoutTelegramConfigurationError() =
        runTest {
            val api = FakeAuthApi()
            api.methods = AuthMethodsInfo(methods = setOf(AuthMethod.Password), telegramClientId = null)
            val viewModel = viewModel(api)
            assertTrue(viewModel.state.value.passwordAvailable)
            assertFalse(viewModel.state.value.telegramAvailable)
            assertEquals(null, viewModel.state.value.error)
        }

    @Test
    fun reservedMethodsDoNotBecomeVisibleLoginOptions() =
        runTest {
            val api = FakeAuthApi()
            api.methods =
                AuthMethodsInfo(
                    methods = setOf(AuthMethod.Email, AuthMethod.Google, AuthMethod.Apple),
                    telegramClientId = null,
                )
            val viewModel = viewModel(api)
            assertEquals(setOf(AuthMethod.Password), viewModel.state.value.methods)
            assertFalse(viewModel.state.value.telegramAvailable)
            assertFalse(
                setOf(AuthMethod.Email, AuthMethod.Google, AuthMethod.Apple)
                    .any { it in viewModel.state.value.methods },
            )
        }

    @Test
    fun methodFailureIsVisibleAndRetryable() =
        runTest {
            val api = FakeAuthApi().apply { methodsError = IOException() }
            val viewModel = viewModel(api)
            assertEquals(AuthError.Unavailable, viewModel.state.value.error)
            api.methodsError = null
            viewModel.load()
            assertEquals(null, viewModel.state.value.error)
            assertTrue(viewModel.state.value.telegramAvailable)
        }

    @Test
    fun unconfiguredTelegramDoesNotLaunchProvider() =
        runTest {
            val telegram = FakeTelegramController(configured = false)
            val viewModel = viewModel(telegram = telegram)
            viewModel.startTelegram(activity())
            assertEquals(AuthError.Configuration, viewModel.state.value.error)
            assertEquals(0, telegram.starts)
        }

    @Test
    fun duplicateTelegramStartsArePrevented() =
        runTest {
            val telegram = FakeTelegramController()
            val viewModel = viewModel(telegram = telegram)
            viewModel.startTelegram(activity())
            viewModel.startTelegram(activity())
            assertEquals(1, telegram.starts)
            assertTrue(viewModel.state.value.telegramSubmitting)
        }

    @Test
    fun telegramIdTokenAuthenticatesAndPersistsSession() =
        runTest {
            val api = FakeAuthApi()
            val telegram = FakeTelegramController()
            val store = MemoryStore()
            val repository = SessionRepository(store, api, nowMillis = { 1 })
            val viewModel = viewModel(api, telegram, repository)
            telegram.emit(TelegramLoginEvent.Success("provider-token"))
            assertEquals(listOf("provider-token"), api.telegramCalls)
            assertEquals(api.telegramSession, store.session)
            assertEquals(SessionState.SignedIn, repository.state.value)
            assertTrue(viewModel.state.value.success)
        }

    @Test
    fun cancellationIsVisibleWithoutBackendCall() =
        runTest {
            val api = FakeAuthApi()
            val telegram = FakeTelegramController()
            val viewModel = viewModel(api, telegram)
            telegram.emit(TelegramLoginEvent.Failure(AuthError.Cancelled))
            assertEquals(AuthError.Cancelled, viewModel.state.value.error)
            assertFalse(viewModel.state.value.telegramSubmitting)
            assertTrue(api.telegramCalls.isEmpty())
        }

    @Test
    fun consumedEventDoesNotReplayIntoRecreatedViewModel() =
        runTest {
            val api = FakeAuthApi()
            val telegram = FakeTelegramController()
            val first = viewModel(api, telegram)
            telegram.emit(TelegramLoginEvent.Failure(AuthError.Cancelled))
            assertEquals(AuthError.Cancelled, first.state.value.error)
            assertEquals(null, telegram.events.value)
            val recreated = viewModel(api, telegram)
            assertEquals(null, recreated.state.value.error)
            assertTrue(api.telegramCalls.isEmpty())
        }

    @Test
    fun serverChangeReloadsMethods() =
        runTest {
            val store =
                ru.zpotify.core.data.InMemoryServerConfigStore(
                    ru.zpotify.core.data
                        .ServerConfig("zpotify.ru", 443, true),
                )
            val api = FakeAuthApi()
            val repository = SessionRepository(MemoryStore(), api, nowMillis = { 1 })
            val vm = AuthMethodsViewModel(api, repository, FakeTelegramController(), store)
            advanceUntilIdle()
            val initialCalls = api.methodsCalls
            val initialServer = vm.state.value.server

            store.setConfig(
                ru.zpotify.core.data
                    .ServerConfig("my.selfhosted.lan", 8085, false),
            )
            advanceUntilIdle()

            assertEquals(
                ru.zpotify.core.data
                    .ServerConfig("my.selfhosted.lan", 8085, false),
                vm.state.value.server,
            )
            org.junit.Assert.assertNotEquals(initialServer, vm.state.value.server)
            assertTrue(api.methodsCalls > initialCalls)
        }

    private fun activity(): Activity = Robolectric.buildActivity(Activity::class.java).create().get()

    private fun viewModel(
        api: FakeAuthApi = FakeAuthApi(),
        telegram: FakeTelegramController = FakeTelegramController(),
        repository: SessionRepository = SessionRepository(MemoryStore(), api, nowMillis = { 1 }),
    ): AuthMethodsViewModel = AuthMethodsViewModel(api, repository, telegram)
}
