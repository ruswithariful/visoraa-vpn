package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner's rule 2: the friend code is accepted in any case, and a refusal never looks like a network
 * failure (or the other way round).
 */
class VsPromoTest {

    @Test
    fun every_case_of_the_code_normalises_to_one_value() {
        for (raw in listOf("kuban", "KUBAN", "Kuban", "kUbAn", "  kUbAn  ", "KUBAN\n", "\tKubaN ")) {
            assertEquals(raw, "kuban", VsPromo.normalize(raw))
        }
    }

    @Test
    fun the_code_is_recognised_in_any_case() {
        for (raw in listOf("kuban", "KUBAN", "Kuban", "kUbAn", " KuBaN ", "kuBAN")) {
            assertTrue(raw, VsPromo.isKuban(raw))
        }
    }

    @Test
    fun near_misses_are_not_the_code() {
        for (raw in listOf("kubans", "kuban1", "kub an", "kubaan", "", "   ", "ku ban", null)) {
            assertFalse("$raw", VsPromo.isKuban(raw as String?))
        }
    }

    @Test
    fun the_servers_answers_map_to_the_right_screen_message() {
        assertEquals(VsPromo.Result.OK, VsPromo.classify(200, true, ""))
        assertEquals(VsPromo.Result.EMPTY, VsPromo.classify(200, false, "empty"))
        assertEquals(VsPromo.Result.INVALID, VsPromo.classify(200, false, "invalid"))
        assertEquals(VsPromo.Result.USED, VsPromo.classify(200, false, "already_used"))
        assertEquals(VsPromo.Result.LIMIT, VsPromo.classify(200, false, "limit_reached"))
    }

    @Test
    fun a_request_that_never_got_through_is_not_a_bad_code() {
        assertEquals(VsPromo.Result.OFFLINE, VsPromo.classify(0, false, ""))
        assertEquals(VsPromo.Result.OFFLINE, VsPromo.classify(502, false, "invalid"))
        assertEquals(VsPromo.Result.OFFLINE, VsPromo.classify(401, false, ""))
        assertEquals(VsPromo.Result.ERROR, VsPromo.classify(200, false, "something_new"))
        assertEquals(VsPromo.Result.ERROR, VsPromo.classify(200, false, ""))
    }
}
