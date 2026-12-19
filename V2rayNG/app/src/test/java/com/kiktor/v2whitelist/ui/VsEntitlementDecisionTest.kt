package com.kiktor.v2whitelist.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Report VV-7: tapping Stop opened the payment screen for an active subscriber. One of the causes was
 * that any parsable answer counted as a statement about the subscription.
 */
class VsEntitlementDecisionTest {

    @Test
    fun aPaidAnswerKeepsTheUserIn() {
        assertTrue(Entitlement.decide(200, "paid", 0, false))
    }

    @Test
    fun anExplicitExpiryIsHonoured() {
        assertFalse(Entitlement.decide(200, "expired", 0, true))
    }

    @Test
    fun anErrorBodyCannotTakeTheSubscriptionAway() {
        // 400 {"error":"device_id required"} — valid JSON, no status field
        assertTrue(Entitlement.decide(400, "", 0, true))
        assertTrue(Entitlement.decide(500, "", 0, true))
        assertTrue(Entitlement.decide(200, "", 0, true))
    }

    @Test
    fun anUnknownDeviceWithNoHistoryStaysUnpaid() {
        assertFalse(Entitlement.decide(400, "", 0, false))
        assertFalse(Entitlement.decide(200, "", 0, false))
    }

    @Test
    fun aTrialStillCountsAsAccess() {
        assertTrue(Entitlement.decide(200, "trial", 3, false))
    }
}
