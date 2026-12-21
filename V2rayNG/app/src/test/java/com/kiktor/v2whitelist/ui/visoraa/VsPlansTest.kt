package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The approved plan model: two plans on sale, each buyable first, the free-week rule honoured (no plan is
 * sold for the first 7 days), no automatic renewal wording, and payments still switched off.
 */
class VsPlansTest {

    @Test
    fun the_week_is_legacy_only_and_is_never_offered() {
        assertEquals(VsPlans.CODE_WEEK, VsPlans.WEEK.code)
        assertEquals(7, VsPlans.WEEK.priceRub)
        assertEquals(7, VsPlans.WEEK.days)
    }

    @Test
    fun month_plan_is_hundred_rubles_for_thirty_days() {
        assertEquals(VsPlans.CODE_MONTH, VsPlans.MONTH.code)
        assertEquals(100, VsPlans.MONTH.priceRub)
        assertEquals(30, VsPlans.MONTH.days)
    }

    @Test
    fun year_plan_is_a_thousand_roubles_for_three_hundred_sixty_five_days() {
        assertEquals(VsPlans.CODE_YEAR, VsPlans.YEAR.code)
        assertEquals(1000, VsPlans.YEAR.priceRub)
        assertEquals(365, VsPlans.YEAR.days)
        // 12 x 100 RUB is 1200 RUB, so the year plan saves 200 RUB — the two months the screen promises
        assertEquals(200, VsPlans.yearSavingRub)
        assertEquals(2, VsPlans.yearFreeMonths)
        assertEquals(365, VsPlans.daysOf(VsPlans.CODE_YEAR))
        assertEquals(1000, VsPlans.priceOf(VsPlans.CODE_YEAR))
    }

    @Test
    fun two_plans_are_offered_and_each_is_independent() {
        assertEquals(2, VsPlans.ALL.size)
        assertFalse("the free week must not be sold", VsPlans.ALL.any { it.code == VsPlans.CODE_WEEK })
        assertTrue(VsPlans.MONTH.independent)
        assertTrue(VsPlans.YEAR.independent)
        assertNotNull("earlier week orders must still resolve", VsPlans.byCode(VsPlans.CODE_WEEK))
        assertNotNull(VsPlans.byCode(VsPlans.CODE_MONTH))
        assertNotNull(VsPlans.byCode(VsPlans.CODE_YEAR))
        assertEquals(30, VsPlans.daysOf(VsPlans.CODE_MONTH))
        assertEquals(7, VsPlans.priceOf(VsPlans.CODE_WEEK))
    }

    @Test
    fun payments_stay_disabled_until_the_operator_clears_them() {
        assertFalse(VsPlans.PAYMENTS_ENABLED)
    }

    @Test
    fun plan_copy_never_describes_a_renewal() {
        val file = File("src/main/res/values/strings_visoraa.xml")
        org.junit.Assume.assumeTrue("string resources not reachable from the test working dir", file.exists())
        val text = file.readText().lowercase()
        // The phrase itself is fine only when it is denied: the note must say nothing renews automatically.
        for (forbidden in listOf("auto-renew", "автоматическ", "продлевается автоматически")) {
            assertFalse("plan copy must not promise automatic renewal: $forbidden", text.contains(forbidden))
        }
        assertTrue("the plans note must say nothing renews automatically", text.contains("nothing renews automatically"))
        assertFalse("a renewal must never be promised without the denial", text.contains("renews automatically") && !text.contains("nothing renews automatically"))
    }
}
