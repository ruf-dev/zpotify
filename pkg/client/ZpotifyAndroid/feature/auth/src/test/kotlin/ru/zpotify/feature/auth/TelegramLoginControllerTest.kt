package ru.zpotify.feature.auth

import android.app.Activity
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.telegram.login.LoginData
import org.telegram.login.LoginError

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TelegramLoginControllerTest {
    private class MemoryClientIdStore(
        var clientId: String? = null,
    ) : TelegramClientIdStore {
        override fun read(): String? = clientId

        override fun write(clientId: String) {
            this.clientId = clientId
        }
    }

    private class FakeSdk : TelegramSdkBridge {
        val initCalls = mutableListOf<Pair<String, String>>()
        var handleCalls = 0
        var succeedWith: String? = null
        var failWith: String? = null

        override fun init(
            clientId: String,
            redirectUri: String,
        ) {
            initCalls += clientId to redirectUri
        }

        override fun startLogin(activity: Activity) = Unit

        override fun handleLoginResponse(
            uri: Uri,
            onSuccess: (LoginData) -> Unit,
            onError: (LoginError) -> Unit,
        ) {
            handleCalls++
            succeedWith?.let { onSuccess(LoginData(it)) }
            failWith?.let { onError(LoginError(it)) }
        }
    }

    @Test
    fun coldCallbackReinitializesConfigAndCancelsInterruptedAuth() {
        val store = MemoryClientIdStore("persisted-client")
        val sdk = FakeSdk()
        val adapter = adapter(store, sdk)
        val callback = callback("cold-code")
        assertTrue(adapter.handleIntent(callback))
        val event = adapter.events.value as TelegramLoginEvent.Failure
        assertEquals(AuthError.Cancelled, event.error)
        assertEquals(listOf("persisted-client" to REDIRECT_URI), sdk.initCalls)
        assertEquals(0, sdk.handleCalls)
        assertTrue(adapter.consumeEvent(event))
        assertNull(adapter.events.value)
    }

    @Test
    fun coldCallbackWithoutClientIdReportsConfiguration() {
        val sdk = FakeSdk()
        val adapter = adapter(MemoryClientIdStore(), sdk)
        assertTrue(adapter.handleIntent(callback("cold-code")))
        val event = adapter.events.value as TelegramLoginEvent.Failure
        assertEquals(AuthError.Configuration, event.error)
        assertTrue(sdk.initCalls.isEmpty())
        assertEquals(0, sdk.handleCalls)
    }

    @Test
    fun duplicateAndLateCallbacksDoNotReplayOrQueueEvents() {
        val sdk = FakeSdk()
        val adapter = adapter(MemoryClientIdStore("client"), sdk)
        val first = callback("code-one")
        adapter.handleIntent(first)
        val event = adapter.events.value
        assertTrue(adapter.consumeEvent(event!!))
        adapter.handleIntent(first)
        adapter.handleIntent(callback("code-two"))
        assertNull(adapter.events.value)
        assertEquals(0, sdk.handleCalls)
    }

    @Test
    fun activeCallbackIsDeliveredOnceAcrossRecreation() {
        val store = MemoryClientIdStore()
        val sdk = FakeSdk().apply { succeedWith = "provider-token" }
        val adapter = adapter(store, sdk)
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        assertNull(adapter.start(activity, "client"))
        assertEquals("client", store.clientId)
        val callback = callback("active-code")
        adapter.handleIntent(callback)
        val event = adapter.events.value as TelegramLoginEvent.Success
        assertEquals("provider-token", event.idToken)
        assertEquals(1, sdk.handleCalls)
        assertTrue(adapter.consumeEvent(event))
        adapter.handleIntent(callback)
        adapter.handleIntent(callback("late-code"))
        assertNull(adapter.events.value)
        assertEquals(1, sdk.handleCalls)
    }

    private fun adapter(
        store: TelegramClientIdStore,
        sdk: TelegramSdkBridge,
    ): OfficialTelegramLoginAdapter = OfficialTelegramLoginAdapter.forTesting(REDIRECT_URI, store, sdk)

    private fun callback(code: String): Intent =
        Intent(
            Intent.ACTION_VIEW,
            Uri.parse("$REDIRECT_URI?code=$code"),
        )

    private companion object {
        const val REDIRECT_URI = "https://app123456-login.tg.dev/tglogin"
    }
}
