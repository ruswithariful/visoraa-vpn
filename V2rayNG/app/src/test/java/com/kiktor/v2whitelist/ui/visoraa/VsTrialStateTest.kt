package com.kiktor.v2whitelist.ui.visoraa

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The free trial and the friend code are real subscription states (owner's rules 2026-12-20).
 *
 * The trap this pins: a trial has no paid_until — the backend keeps its end date in trial_ends_at — so
 * a build that read only paid_until reported a device in the middle of its free week as having no
 * subscription.
 */
class VsTrialStateTest {

    private val longPast = "2020-01-01T00:00:00Z"

    /**
     * An ISO stamp [daysAhead] days from now (plus an hour, so whole-day flooring cannot land a day
     * short). A fixed far-future date would make "7 days left" an assertion about the year 2199.
     */
    private fun iso(daysAhead: Int): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
        fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
        val at = System.currentTimeMillis() + daysAhead * 86_400_000L + 3_600_000L
        return fmt.format(java.util.Date(at))
    }

    private val in7Days: String get() = iso(7)
    private val in30Days: String get() = iso(30)

    @After fun tearDown() = VsSubState.reset()

    @Test
    fun a_running_trial_is_active_from_its_own_end_date() {
        val info = VsSubscription.info(
            "trial", "", kind = VsSubscription.KIND_TRIAL, trialEndsAt = in7Days
        )
        assertTrue(info.active)
        assertTrue(info.trial)
        assertFalse(info.promo)
        assertEquals(7, info.daysLeft)
        // the card prints an expiry date for a trial too
        assertTrue(VsSubscription.formatExpiry(info.paidUntil).isNotEmpty())
    }

    @Test
    fun a_trial_without_an_end_date_is_not_active() {
        val info = VsSubscription.info("trial", "", kind = VsSubscription.KIND_TRIAL, trialEndsAt = "")
        assertFalse(info.active)
    }

    @Test
    fun an_expired_trial_is_expired_and_keeps_its_source_for_the_upsell() {
        val info = VsSubscription.info(
            "expired", "", kind = VsSubscription.KIND_TRIAL, trialEndsAt = longPast
        )
        assertEquals(VsSubscription.STATE_EXPIRED, info.state)
        assertFalse(info.active)
        assertTrue(info.trial)
    }

    @Test
    fun the_friend_code_reports_as_promo_not_as_a_paid_plan() {
        val info = VsSubscription.info("paid", in30Days, kind = VsSubscription.KIND_PROMO)
        assertTrue(info.active)
        assertTrue(info.promo)
        assertFalse(info.trial)
        assertEquals(VsSubscription.KIND_PROMO, info.kind)
    }

    @Test
    fun a_paid_plan_is_reported_as_paid() {
        val info = VsSubscription.info("paid", in30Days, VsPlans.CODE_YEAR, kind = VsSubscription.KIND_PAID)
        assertTrue(info.active)
        assertEquals(VsSubscription.KIND_PAID, info.kind)
        assertFalse(info.trial)
        assertFalse(info.promo)
    }

    @Test
    fun the_source_survives_a_cold_start() {
        // what VsSession.cached() rebuilds from the stored snapshot
        val cached = VsSubscription.info(
            "trial", "", plan = "", kind = VsSubscription.KIND_TRIAL, trialEndsAt = in7Days
        )
        val painted = VsSubState.foldCached(cached)
        assertTrue(painted.active)
        assertTrue(painted.trial)
        assertEquals(7, painted.daysLeft)
    }

    @Test
    fun a_server_answer_carries_the_source_into_the_shared_state() {
        val info = VsSubState.foldServer(200, "trial", "", null, VsSubscription.KIND_TRIAL, in7Days)
        assertTrue(info.active)
        assertTrue(info.trial)
        assertTrue(VsSubState.active())
    }

    @Test
    fun an_answer_without_a_source_keeps_the_one_already_known() {
        VsSubState.foldServer(200, "trial", "", null, VsSubscription.KIND_TRIAL, in7Days)
        // an older server that does not send "kind" must not turn a trial into a purchase
        val info = VsSubState.foldServer(200, "paid", in30Days, null, "", null)
        assertEquals(VsSubscription.KIND_TRIAL, info.kind)
    }

    @Test
    fun the_server_reporting_no_period_does_not_erase_the_trial_it_just_ended() {
        VsSubState.foldServer(200, "trial", "", null, VsSubscription.KIND_TRIAL, in7Days)
        // this is the answer that arrives the moment the free week is over: status expired, no source —
        // and the upsell line depends on the trial still being remembered here
        val info = VsSubState.foldServer(
            200, "expired", "", null, VsSubscription.KIND_NO_PERIOD, in7Days
        )
        assertEquals(VsSubscription.STATE_EXPIRED, info.state)
        assertFalse(info.active)
        assertTrue(info.trial)
    }

    @Test
    fun a_failed_call_never_takes_the_trial_away() {
        VsSubState.foldServer(200, "trial", "", null, VsSubscription.KIND_TRIAL, in7Days)
        val info = VsSubState.foldServer(500, "", "", null, null, null)
        assertTrue(info.active)
        assertTrue(info.trial)
    }

    /**
     * The bug of 2026-12-22, pinned twice.
     *
     * The backend answers a device whose only period is the trial with `"paid_until": null`, and
     * org.json's optString() hands that over as the literal word "null". Read as a date it made
     * daysLeft 0 and every fresh install was told "A subscription is required" while its free week
     * was running. [VsJson] blanks the word at the call sites; [VsSubscription] refuses it as a date
     * as well, so no path can resurrect the bug.
     */
    @Test
    fun the_json_word_null_is_not_a_date() {
        assertNull(VsSubscription.parse("null"))
        assertNull(VsSubscription.parse("NULL"))
        assertNull(VsSubscription.parse("nil"))
        assertNull(VsSubscription.parse(""))
    }

    @Test
    fun a_trial_reported_with_a_null_paid_until_is_active() {
        val info = VsSubscription.info(
            "trial", "null", kind = VsSubscription.KIND_TRIAL, trialEndsAt = in7Days
        )
        assertTrue(info.active)
        assertTrue(info.trial)
        assertEquals(7, info.daysLeft)
    }

    @Test
    fun the_later_of_the_two_dates_is_the_period_that_runs() {
        // a KUBAN code on top of a payment: the customer keeps the later end
        assertEquals(in30Days, VsSubscription.laterOf(in7Days, in30Days))
        assertEquals(in30Days, VsSubscription.laterOf(in30Days, in7Days))
        // a trial on its own: paid_until absent, trial_ends_at carries the period
        assertEquals(in7Days, VsSubscription.laterOf("", in7Days))
        assertEquals(in7Days, VsSubscription.laterOf("null", in7Days))
        assertEquals(in7Days, VsSubscription.laterOf(null, in7Days))
        assertEquals(in30Days, VsSubscription.laterOf(in30Days, "null"))
        // nothing at all
        assertEquals("", VsSubscription.laterOf("", ""))
        assertEquals("", VsSubscription.laterOf("null", "null"))
    }
}
