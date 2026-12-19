package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Telegram deep link is the whole payment entry point on the first screen: the code the server
 * issued has to survive into the bot, and the browser fallback has to point at the same bot.
 */
class VsTelegramTest {

    @Test
    fun botUrlCarriesTheCode() {
        assertEquals(
            "tg://resolve?domain=VisoraaVPNbot&start=AB12CD",
            VsTelegram.botUrl("AB12CD")
        )
    }

    @Test
    fun botUrlWithoutCodeStillOpensTheBot() {
        assertEquals("tg://resolve?domain=VisoraaVPNbot", VsTelegram.botUrl(""))
    }

    @Test
    fun webFallbackPointsAtTheSameBot() {
        assertEquals("https://t.me/VisoraaVPNbot?start=AB12CD", VsTelegram.webUrl("AB12CD"))
        assertEquals("https://t.me/VisoraaVPNbot", VsTelegram.webUrl(""))
        assertTrue(VsTelegram.webUrl("x").contains(VsTelegram.BOT))
    }
}
