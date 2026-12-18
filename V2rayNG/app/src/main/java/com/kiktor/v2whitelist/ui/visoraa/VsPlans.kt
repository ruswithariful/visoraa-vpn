package com.kiktor.v2whitelist.ui.visoraa

/**
 * Visoraa VPN — the approved plan catalogue.
 *
 * Two independent plans. Both are purchasable as the first purchase; the 30-day plan is a plan of its
 * own and is never an automatic renewal of the 7-day plan. Real money is not collected yet: payments
 * stay behind [PAYMENTS_ENABLED] until the operator clears them legally and confirms the details.
 */
object VsPlans {

    const val CODE_WEEK = "week"
    const val CODE_MONTH = "month"

    /** Payments are off (legal + payment approval pending). */
    const val PAYMENTS_ENABLED = false

    data class Plan(val code: String, val days: Int, val priceRub: Int) {
        /** Both plans are bought on their own; nothing here renews anything automatically. */
        val independent: Boolean get() = true
    }

    val WEEK = Plan(CODE_WEEK, 7, 7)
    val MONTH = Plan(CODE_MONTH, 30, 100)

    val ALL: List<Plan> = listOf(WEEK, MONTH)

    fun byCode(code: String?): Plan? = ALL.firstOrNull { it.code == code }

    fun daysOf(code: String?): Int = byCode(code)?.days ?: 0

    fun priceOf(code: String?): Int = byCode(code)?.priceRub ?: 0
}
