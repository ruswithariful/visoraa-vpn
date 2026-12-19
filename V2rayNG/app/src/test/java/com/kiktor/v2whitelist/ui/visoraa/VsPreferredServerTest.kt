package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Report VV-10: the automatic choice has to come from whatever list is at hand. */
class VsPreferredServerTest {

    private val berlin = VsLink.Node(host = "193.108.57.5", uuid = "u", countryCode = "DE", city = "Berlin")
    private val maykop = VsLink.Node(host = "37.18.15.41", uuid = "u", countryCode = "RU", city = "Maykop",
                                     simOk = true)

    @Test
    fun aVerifiedEndpointWins() {
        assertEquals(maykop, VsLink.preferred(listOf(berlin, maykop)))
    }

    @Test
    fun theFirstRowIsUsedWhenNothingIsVerified() {
        assertEquals(berlin, VsLink.preferred(listOf(berlin)))
    }

    @Test
    fun anEmptyListPicksNothing() {
        assertNull(VsLink.preferred(emptyList()))
    }
}
