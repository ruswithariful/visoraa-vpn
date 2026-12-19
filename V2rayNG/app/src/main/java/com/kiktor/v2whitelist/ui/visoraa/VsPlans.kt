package com.kiktor.v2whitelist.ui.visoraa

/**
 * Visoraa VPN — the approved plan catalogue.
 *
 * Three independent plans. Each is purchasable as the first purchase; the 30-day and 12-month plans
 * are plans of their own and never automatic renewals of the 7-day plan. Real money is not collected
 * yet: payments stay behind [PAYMENTS_ENABLED] until the operator clears them legally.
 */
object VsPlans {

    const val CODE_WEEK = "week"
    const val CODE_MONTH = "month"
    const val CODE_YEAR = "year"

    /** Payments are off (legal + payment approval pending). */
    const val PAYMENTS_ENABLED = false

    data class Plan(val code: String, val days: Int, val priceRub: Int) {
        /** Both plans are bought on their own; nothing here renews anything automatically. */
        val independent: Boolean get() = true
    }

    val WEEK = Plan(CODE_WEEK, 7, 7)
    val MONTH = Plan(CODE_MONTH, 30, 100)
    val YEAR = Plan(CODE_YEAR, 365, 1000)

    val ALL: List<Plan> = listOf(WEEK, MONTH, YEAR)

    /** 12 monthly plans minus the yearly price — what the long plan saves, in roubles. */
    val yearSavingRub: Int get() = MONTH.priceRub * 12 - YEAR.priceRub

    /** The same saving expressed in whole months of the monthly plan (200 / 100 = 2). */
    val yearFreeMonths: Int get() = if (MONTH.priceRub > 0) yearSavingRub / MONTH.priceRub else 0

    fun byCode(code: String?): Plan? = ALL.firstOrNull { it.code == code }

    fun daysOf(code: String?): Int = byCode(code)?.days ?: 0

    fun priceOf(code: String?): Int = byCode(code)?.priceRub ?: 0
}
