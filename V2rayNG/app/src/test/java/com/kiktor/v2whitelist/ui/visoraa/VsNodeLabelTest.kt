package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The server list is grouped by country (report VV-2): one row per country, so the country is the
 * title the user reads, the host stays the technical detail, and a shared third-party node says so.
 */
class VsNodeLabelTest {

    private fun node(
        country: String = "",
        name: String = "",
        host: String = "10.0.0.1",
        tier: String = ""
    ) = VsLink.Node(name = name, host = host, port = 443, uuid = "u", country = country, tier = tier)

    @Test
    fun countryIsTheRowTitle() {
        assertEquals("Germany", node(country = "Germany", name = "node-17").label)
    }

    @Test
    fun nameIsUsedWhenTheBackendHasNoCountry() {
        assertEquals("Visoraa-VPN", node(name = "Visoraa-VPN").label)
    }

    @Test
    fun endpointIsTheLastResort() {
        assertEquals("10.0.0.1:443", node().label)
    }

    @Test
    fun sharedThirdPartyNodesAreMarked() {
        assertTrue(node(tier = "beta").shared)
        assertFalse(node(tier = "own").shared)
        assertFalse(node().shared)
    }

    @Test
    fun aNodeWithoutHostOrUuidIsNotUsable() {
        assertFalse(VsLink.Node(host = "", port = 443, uuid = "u").usable)
        assertFalse(VsLink.Node(host = "10.0.0.1", port = 443, uuid = "").usable)
        assertTrue(VsLink.Node(host = "10.0.0.1", port = 8443, uuid = "u").usable)
    }
}
