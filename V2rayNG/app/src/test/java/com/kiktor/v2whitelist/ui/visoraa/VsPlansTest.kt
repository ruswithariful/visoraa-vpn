package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The approved plan model: two independent plans, both buyable first, no automatic renewal wording,
 * and payments still switched off.
 */
class VsPlansTest {

    @Test
    fun week_plan_is_seven_rubles_for_seven_days() {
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
    fun both_plans_are_offered_and_each_is_independent() {
        assertEquals(2, VsPlans.ALL.size)
        assertTrue(VsPlans.WEEK.independent)
        assertTrue(VsPlans.MONTH.independent)
        assertNotNull(VsPlans.byCode(VsPlans.CODE_WEEK))
        assertNotNull(VsPlans.byCode(VsPlans.CODE_MONTH))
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
