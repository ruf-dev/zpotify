package ru.zpotify.feature.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramRedirectTest {
    @Test
    fun acceptsOnlyGeneratedVerifiedAppLink() {
        assertNotNull(TelegramRedirect.parse("https://app123456-login.tg.dev/tglogin"))
        assertNull(TelegramRedirect.parse("http://app123456-login.tg.dev/tglogin"))
        assertNull(TelegramRedirect.parse("zpotify://telegram-login"))
        assertNull(TelegramRedirect.parse("https://example.com/tglogin"))
        assertNull(TelegramRedirect.parse("https://app123456-login.tg.dev/other"))
        assertNull(TelegramRedirect.parse("https://app123456-login.tg.dev:444/tglogin"))
        assertNull(TelegramRedirect.parse("https://user@app123456-login.tg.dev/tglogin"))
        assertNull(TelegramRedirect.parse("https://app123456-login.tg.dev/tglogin?next=other"))
        assertNull(TelegramRedirect.parse(""))
    }

    @Test
    fun callbackMustMatchConfiguredOriginAndPath() {
        val redirect = TelegramRedirect.parse("https://app123456-login.tg.dev/tglogin")
        assertNotNull(redirect)
        assertTrue(redirect!!.accepts(java.net.URI("https://app123456-login.tg.dev/tglogin?code=ok")))
        assertFalse(redirect.accepts(java.net.URI("https://evil.example/tglogin?code=bad")))
        assertFalse(redirect.accepts(java.net.URI("https://app123456-login.tg.dev/other?code=bad")))
    }
}
