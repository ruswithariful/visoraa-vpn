package com.kiktor.v2whitelist.ui.visoraa

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The shared subscription state (report VV-12b): a paying device paints "active" from the stored
 * snapshot with no network call, and a failed check never takes the subscription away.
 */
class VsSubStateTest {

    private val future = "2199-12-31T00:00:00Z"
    private val past = "2020-01-01T00:00:00Z"

    @Before fun setUp() = VsSubState.reset()

    @After fun tearDown() = VsSubState.reset()

    @Test
    fun nothing_is_known_before_a_fold_and_that_is_not_the_unpaid_state() {
        assertFalse(VsSubState.known)
        assertTrue(VsSubState.current().loading)
        assertFalse(VsSubState.current().active)
        // the unpaid wording must be unreachable while the state is unknown: that is the bug the
        // user saw on every restart (the card painted its layout default until the network answered)
        assertNotEquals(VsSubscription.STATE_NONE, VsSubState.current().state)
        assertNotEquals(VsSubscription.STATE_EXPIRED, VsSubState.current().state)
    }

    @Test
    fun the_stored_snapshot_paints_active_immediately_with_no_network() {
        val info = VsSubState.foldCached(VsSubscription.info("paid", future, VsPlans.CODE_MONTH))
        assertTrue(info.active)
        assertTrue(VsSubState.active())
        assertTrue(VsSubState.known)
        assertTrue("days left must be filled from the stored expiry", info.daysLeft > 0)
        assertEquals(VsPlans.CODE_MONTH, info.plan)
        assertFalse(info.loading)
    }

    @Test
    fun a_failed_check_keeps_the_cached_subscription() {
        VsSubState.foldCached(VsSubscription.info("paid", future))
        VsSubState.foldServer(0, "", "")          // offline: no code, no body (the try/catch path)
        assertTrue("a timeout must not lock a paying user out", VsSubState.active())
        VsSubState.foldServer(500, "", "")        // 5xx with an empty body
        assertTrue(VsSubState.active())
        VsSubState.foldServer(200, "", "")        // a 2xx that carries no status
        assertTrue(VsSubState.active())
        VsSubState.foldServer(402, "none", "")    // a paywall body is not this screen's answer
        assertTrue(VsSubState.active())
    }

    @Test
    fun only_an_explicit_unpaid_answer_takes_it_away() {
        VsSubState.foldCached(VsSubscription.info("paid", future))
        val after = VsSubState.foldServer(200, "none", "")
        assertFalse("the server said unpaid: that is decisive", after.active)
        assertEquals(VsSubscription.STATE_NONE, after.state)
    }

    @Test
    fun a_paid_device_expires_by_its_own_date_never_by_a_failed_call() {
        val cached = VsSubState.foldCached(VsSubscription.info("paid", past))
        assertFalse(cached.active)
        assertEquals(VsSubscription.STATE_EXPIRED, cached.state)
    }

    @Test
    fun a_stale_cache_never_overrides_an_answer_already_in_hand() {
        VsSubState.foldCached(VsSubscription.info("paid", future))
        VsSubState.foldServer(200, "none", "")
        assertFalse(VsSubState.active())
        VsSubState.foldCached(VsSubscription.info("paid", future))   // the cache is older than the answer
        assertFalse("the cache must not resurrect a subscription the server denied", VsSubState.active())
    }

    @Test
    fun a_fresh_paid_answer_carries_the_plan_and_the_days() {
        val info = VsSubState.foldServer(200, "paid", future, VsPlans.CODE_YEAR)
        assertTrue(info.active)
        assertEquals(VsPlans.CODE_YEAR, info.plan)
        assertTrue(info.daysLeft > 0)
        // and a later answer without a plan keeps the one we already showed
        val again = VsSubState.foldServer(200, "paid", future, "")
        assertEquals(VsPlans.CODE_YEAR, again.plan)
    }

    @Test
    fun a_paid_answer_without_a_date_reads_expired() {
        val info = VsSubState.foldServer(200, "paid", "")
        assertEquals(VsSubscription.STATE_EXPIRED, info.state)
        assertFalse(info.active)
    }

    @Test
    fun observers_are_repainted_on_change_and_stop_after_release() {
        var paints = 0
        var last: VsSubscription.Info? = null
        VsSubState.observe("screen") { last = it; paints++ }
        VsSubState.foldCached(VsSubscription.info("paid", future))
        assertEquals(1, paints)
        VsSubState.foldServer(200, "none", "")
        assertEquals(2, paints)
        assertEquals(VsSubscription.STATE_NONE, last?.state)
        VsSubState.release("screen")
        VsSubState.foldServer(200, "paid", future)
        assertEquals("a released screen must not be painted again", 2, paints)
    }
}
