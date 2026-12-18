package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The VLESS link is built at runtime from what the backend issued for this device — never from a
 * constant inside the app.
 */
class VsLinkTest {

    private val node = VsLink.Node(
        id = 1,
        name = "Visoraa RU",
        host = "203.0.113.9",
        port = 8443,
        uuid = "00112233445566778899aabbccddeeff",
        sni = "www.samsung.com",
        pbk = "PUBLICKEYVALUE",
        sid = "abcd1234",
        fp = "chrome",
        flow = "xtls-rprx-vision",
        network = "tcp"
    )

    @Test
    fun link_carries_the_reality_parameters_of_the_node() {
        val link = VsLink.build(node)
        assertTrue(link.startsWith("vless://00112233445566778899aabbccddeeff@203.0.113.9:8443?"))
        assertTrue(link.contains("security=reality"))
        assertTrue(link.contains("pbk=PUBLICKEYVALUE"))
        assertTrue(link.contains("sid=abcd1234"))
        assertTrue(link.contains("sni=www.samsung.com"))
        assertTrue(link.contains("flow=xtls-rprx-vision"))
        assertTrue(link.contains("type=tcp"))
        assertTrue(link.contains("encryption=none"))
        assertTrue(link.endsWith("#Visoraa%20RU"))
    }

    @Test
    fun a_node_without_host_or_credential_is_not_usable() {
        assertFalse(VsLink.Node().usable)
        assertEquals("", VsLink.build(VsLink.Node()))
        assertEquals("", VsLink.build(node.copy(host = "")))
        assertEquals("", VsLink.build(node.copy(uuid = "")))
        assertTrue(node.usable)
    }

    @Test
    fun an_imported_profile_is_recognised_by_its_endpoint() {
        val link = VsLink.build(node)
        assertTrue(VsLink.matches(link, node))
        assertFalse(VsLink.matches("", node))
        assertFalse(VsLink.matches(null, node))
        assertFalse(VsLink.matches("vless://x@198.51.100.1:443?security=reality", node))
    }

    @Test
    fun the_endpoint_is_host_and_port() {
        assertEquals("203.0.113.9:8443", node.endpoint)
    }
}
