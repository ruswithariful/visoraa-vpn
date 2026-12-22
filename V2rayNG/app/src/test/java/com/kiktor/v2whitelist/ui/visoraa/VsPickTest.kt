package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * "Next Profile" walks the list the backend served, in order, and wraps — it must never land on a server
 * that is not offered, and a stale selection must not make it pick at random.
 */
class VsPickTest {

    private fun items(vararg hosts: String): List<Pair<VsLink.Node, String>> =
        hosts.mapIndexed { i, h -> VsLink.Node(id = i, host = h, uuid = "u$i") to "guid-$i" }

    @Test
    fun next_walks_the_served_order() {
        assertEquals("guid-1", VsPick.next("guid-0", items("a", "b", "c")))
        assertEquals("guid-2", VsPick.next("guid-1", items("a", "b", "c")))
    }

    @Test
    fun next_wraps_around_at_the_end() {
        assertEquals("guid-0", VsPick.next("guid-2", items("a", "b", "c")))
    }

    @Test
    fun an_unknown_selection_starts_at_the_first_server() {
        assertEquals("guid-0", VsPick.next("gone", items("a", "b", "c")))
        assertEquals("guid-0", VsPick.next(null, items("a", "b", "c")))
    }

    @Test
    fun one_server_stays_on_that_server() {
        assertEquals("guid-0", VsPick.next("guid-0", items("a")))
    }

    @Test
    fun nothing_served_means_no_pick() {
        assertNull(VsPick.next("guid-0", emptyList()))
    }
}
