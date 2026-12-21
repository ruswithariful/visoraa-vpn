package com.kiktor.v2whitelist.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The entitlement gate with the free trial back in (owner's rules 2026-12-20).
 *
 * The trap: the backend always reports trial_days=7 — it is the LENGTH of the trial — so a build that
 * treated "trial_days > 0" as "has a subscription" would keep an expired device connected for ever.
 * Only the end date decides.
 */
class VsEntitlementDecideTest {

    @Test
    fun a_running_trial_is_entitled() {
        assertTrue(Entitlement.decide(200, "trial", 3, false))
        assertTrue(Entitlement.decide(200, "trial", 7, false))
    }

    @Test
    fun the_trial_length_is_not_a_subscription() {
        assertFalse(Entitlement.decide(200, "expired", 7, false))
        assertFalse(Entitlement.decide(200, "paid", 0, false))
    }

    @Test
    fun a_paid_plan_is_entitled() {
        assertTrue(Entitlement.decide(200, "paid", 30, false))
    }

    @Test
    fun a_failed_or_empty_call_keeps_what_was_known() {
        assertTrue(Entitlement.decide(500, "", 0, true))
        assertTrue(Entitlement.decide(200, "", 0, true))
        assertFalse(Entitlement.decide(401, "", 0, false))
    }
}
