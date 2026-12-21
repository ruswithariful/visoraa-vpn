package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner's rule 4: a device's default server comes from its own id, so two phones do not share one
 * endpoint — and it stays the same for that phone, whatever order the list arrives in.
 *
 * The expected values are derived from the FNV-1a hash of "visoraa-v1|<device id>|<host:port>", the
 * function in [VsLink.orderFor]: the same arithmetic gives the same numbers on every device.
 */
class VsNodeAssignTest {

    private fun nodes(count: Int): List<VsLink.Node> = (1..count).map {
        VsLink.Node(id = it, name = "n$it", host = "10.0.0.$it", port = 443, uuid = "u$it", country = "C$it")
    }

    @Test
    fun the_same_device_always_gets_the_same_server() {
        val list = nodes(8)
        val first = VsLink.preferred("device-1", list)
        assertNotNull(first)
        assertEquals(first, VsLink.preferred("device-1", list))
        // the order the endpoint sent must not change the choice
        assertEquals(first, VsLink.preferred("device-1", list.reversed()))
    }

    @Test
    fun two_devices_get_different_servers() {
        val list = nodes(8)
        assertEquals("10.0.0.4:443", VsLink.preferred("device-1", list)!!.endpoint)
        assertEquals("10.0.0.5:443", VsLink.preferred("device-2", list)!!.endpoint)
    }

    @Test
    fun the_whole_list_is_used_across_devices() {
        val list = nodes(8)
        val picks = (1..200).map { VsLink.preferred("device-$it", list)!!.endpoint }.toSet()
        assertEquals("every endpoint should be somebody's default", list.size, picks.size)
    }

    @Test
    fun a_retired_host_is_never_picked() {
        val list = nodes(4) + VsLink.Node(host = "187.127.68.21", port = 8443, uuid = "u9", country = "DE")
        for (i in 1..100) {
            val pick = VsLink.preferred("device-$i", list)!!
            assertFalse(pick.endpoint, pick.host == "187.127.68.21")
        }
        assertFalse(VsLink.orderFor("device-1", list).any { it.host == "187.127.68.21" })
    }

    @Test
    fun unusable_rows_are_dropped_and_an_empty_list_picks_nothing() {
        val list = listOf(VsLink.Node(host = "", uuid = "u"), VsLink.Node(host = "1.2.3.4", uuid = ""))
        assertTrue(VsLink.orderFor("device-1", list).isEmpty())
        assertNull(VsLink.preferred("device-1", list))
        assertNull(VsLink.preferred("device-1", emptyList()))
    }

    @Test
    fun without_a_device_id_the_list_keeps_its_own_order() {
        val list = nodes(3)
        assertEquals(list.map { it.endpoint }, VsLink.orderFor("", list).map { it.endpoint })
    }

    @Test
    fun the_old_rule_still_holds_for_callers_without_a_device() {
        val berlin = VsLink.Node(host = "193.108.57.5", uuid = "u", countryCode = "DE")
        val maykop = VsLink.Node(host = "37.18.15.41", uuid = "u", countryCode = "RU", simOk = true)
        assertEquals(maykop, VsLink.preferred(listOf(berlin, maykop)))
    }
}
