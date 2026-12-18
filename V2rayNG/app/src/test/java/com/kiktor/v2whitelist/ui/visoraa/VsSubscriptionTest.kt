package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subscription state rules, straight from the backend's answers. */
class VsSubscriptionTest {

    /** 2027-01-15T08:00:00Z */
    private val now = 1800000000000L

    @Test
    fun days_left_counts_whole_days_in_the_future() {
        assertEquals(10, VsSubscription.daysLeft("2027-01-25T08:00:00Z", now))
        assertEquals(0, VsSubscription.daysLeft("2027-01-01T00:00:00Z", now))
        assertEquals(0, VsSubscription.daysLeft("", now))
        assertEquals(0, VsSubscription.daysLeft(null, now))
    }

    @Test
    fun state_follows_the_backend_answer() {
        val future = "2199-12-31T00:00:00Z"
        val past = "2020-01-01T00:00:00Z"
        assertEquals(VsSubscription.STATE_PAID, VsSubscription.stateOf("paid", future))
        assertEquals(VsSubscription.STATE_EXPIRED, VsSubscription.stateOf("paid", past))
        assertEquals(VsSubscription.STATE_NONE, VsSubscription.stateOf("", ""))
        assertEquals(VsSubscription.STATE_EXPIRED, VsSubscription.stateOf("expired", past))
        assertEquals(VsSubscription.STATE_OFFLINE, VsSubscription.stateOf("paid", future, false))
    }

    @Test
    fun a_paid_answer_with_no_date_reads_as_expired_never_as_active() {
        assertEquals(VsSubscription.STATE_EXPIRED, VsSubscription.stateOf("paid", ""))
    }

    @Test
    fun expiry_is_rendered_like_the_design_reference() {
        assertEquals("07 Jan 2027", VsSubscription.formatExpiry("2027-01-07T00:00:00Z"))
        assertEquals("07 Jan 2027", VsSubscription.formatExpiry("2027-01-07"))
        assertEquals("", VsSubscription.formatExpiry(""))
        assertNull(VsSubscription.parse("not a date"))
    }

    @Test
    fun a_plan_is_described_by_its_own_length() {
        assertEquals("30 days", VsSubscription.describe(VsPlans.CODE_MONTH))
        assertEquals("7 days", VsSubscription.describe(VsPlans.CODE_WEEK))
        assertEquals("", VsSubscription.describe(""))
        assertEquals("", VsSubscription.describe(null))
    }

    @Test
    fun info_marks_active_only_for_a_real_subscription() {
        val active = VsSubscription.info("paid", "2199-12-31T00:00:00Z", VsPlans.CODE_MONTH)
        assertTrue(active.active)
        assertTrue(active.daysLeft > 0)
        assertEquals(VsPlans.CODE_MONTH, active.plan)
        assertFalse(VsSubscription.info("", "").active)
        assertFalse(VsSubscription.info(null, null).active)
        assertEquals(0, VsSubscription.info("", "").daysLeft)
    }
}
