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
        tier: String = "",
        city: String = "",
        sni: String = ""
    ) = VsLink.Node(name = name, host = host, port = 443, uuid = "u", country = country, tier = tier,
        city = city, sni = sni)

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
    fun theCitySeparatesTwoServersOfOneCountry() {
        // report VV-4: a country can now hold several endpoints, so the row adds the city
        assertEquals("Germany · Berlin", node(country = "Germany", city = "Berlin").label)
        assertEquals("Germany", node(country = "Germany").label)
    }

    @Test
    fun theRowCarriesItsCountryGroup() {
        assertEquals("Germany", node(country = "Germany").group)
        assertEquals("DE", VsLink.Node(host = "10.0.0.1", uuid = "u", countryCode = "DE").group)
    }

    @Test
    fun replacingTheCatalogueMovesTheRevision() {
        val first = listOf(node(host = "1.1.1.1", sni = "a.example"))
        val same = listOf(node(host = "1.1.1.1", sni = "a.example"))
        val newKey = listOf(node(host = "1.1.1.1", sni = "b.example"))
        val extra = first + node(host = "2.2.2.2", sni = "a.example")
        assertEquals(VsLink.revision(first), VsLink.revision(same))
        assertFalse(VsLink.revision(first) == VsLink.revision(newKey))
        assertFalse(VsLink.revision(first) == VsLink.revision(extra))
    }

    @Test
    fun aNodeWithoutHostOrUuidIsNotUsable() {
        assertFalse(VsLink.Node(host = "", port = 443, uuid = "u").usable)
        assertFalse(VsLink.Node(host = "10.0.0.1", port = 443, uuid = "").usable)
        assertTrue(VsLink.Node(host = "10.0.0.1", port = 8443, uuid = "u").usable)
    }
}
