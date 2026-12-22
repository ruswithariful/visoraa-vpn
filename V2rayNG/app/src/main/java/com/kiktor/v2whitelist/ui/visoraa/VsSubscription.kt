package com.kiktor.v2whitelist.ui.visoraa

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Visoraa VPN — subscription state, derived only from what the backend answers.
 * Plain Kotlin so the rules (days left, active/expired, label) can be unit-tested.
 */
object VsSubscription {

    const val STATE_PAID = "paid"
    /**
     * Nothing is known yet: the stored snapshot has not been read and no answer has arrived
     * (report VV-12b). This is NOT "no subscription" — the screens must not print the unpaid
     * line for it, or a paying device sees the unpaid state on every cold start.
     */
    const val STATE_LOADING = "loading"
    const val STATE_NONE = "none"
    const val STATE_EXPIRED = "expired"
    const val STATE_OFFLINE = "offline"

    /**
     * Where an active period comes from (owner's rules 2026-12-20): the 7-day free trial, the KUBAN
     * friend code, or a real payment. The screens label the card with it, so a trial is never presented
     * as something the customer bought.
     */
    const val KIND_TRIAL = "trial"
    const val KIND_PROMO = "promo"
    const val KIND_PAID = "paid"
    const val KIND_NONE = ""

    /**
     * The backend's word for "no period is running". It is NOT a source: once a trial has run out the
     * server keeps reporting this, and a card that forgot the trial with it could never say "Trial ended"
     * — it would fall back to a neutral line on a device that clearly had a free week.
     */
    const val KIND_NO_PERIOD = "none"

    data class Info(
        val state: String,
        val paidUntil: String = "",
        val daysLeft: Int = 0,
        val plan: String = "",
        val online: Boolean = true,
        /** [KIND_TRIAL], [KIND_PROMO] or [KIND_PAID]; empty when nothing is known. */
        val kind: String = KIND_NONE
    ) {
        val active: Boolean get() = state == STATE_PAID

        /** The 7-day free trial is running. */
        val trial: Boolean get() = kind == KIND_TRIAL

        /** The KUBAN friend code is running. */
        val promo: Boolean get() = kind == KIND_PROMO

        /** True while the shared state has not settled yet (see [VsSubState]). */
        val loading: Boolean get() = state == STATE_LOADING
    }

    private val PATTERNS = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    /** Parses the backend's ISO timestamp. Returns null when it cannot be read. */
    fun parse(value: String?): Date? {
        if (value.isNullOrBlank()) return null
        val cleaned = value.trim().replace("+00:00", "Z")
        // org.json's optString() hands a JSON null over as the literal word "null" — a value that reads
        // as a date in no pattern below and used to make a running trial look like no subscription.
        if (cleaned.equals("null", ignoreCase = true) || cleaned.equals("nil", ignoreCase = true)) return null
        for (p in PATTERNS) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US)
                if (!p.endsWith("XXX")) fmt.timeZone = TimeZone.getTimeZone("UTC")
                return fmt.parse(cleaned)
            } catch (ignored: Exception) {
                // try the next pattern
            }
        }
        return null
    }

    /**
     * The date the running period actually ends: whichever of the backend's two dates is later.
     *
     * A trial reports its end in `trial_ends_at` and leaves `paid_until` null, while a paid plan is the
     * other way round, and a device can carry both (KUBAN code on top of a payment). The later date is
     * the one the user's access runs to, and it is returned exactly as the backend wrote it so the UI
     * can print it without reformatting.
     */
    fun laterOf(paidUntil: String?, trialEndsAt: String?): String {
        val paid = paidUntil?.takeIf { it.isNotBlank() }
        val trial = trialEndsAt?.takeIf { it.isNotBlank() }
        // Decide on the PARSED dates only: a field can hold a non-blank string that is no date at all
        // (org.json hands a JSON null over as the word "null"), and returning such a string here made the
        // caller read a period that does not exist.
        val p = parse(paid)
        val t = parse(trial)
        return when {
            p == null && t == null -> ""
            p == null -> trial.orEmpty()
            t == null -> paid.orEmpty()
            t.after(p) -> trial.orEmpty()
            else -> paid.orEmpty()
        }
    }

    /** Whole days between now and paid_until, floored at 0. */
    fun daysLeft(paidUntil: String?, nowMs: Long = System.currentTimeMillis()): Int {
        val until = parse(paidUntil) ?: return 0
        val diff = until.time - nowMs
        if (diff <= 0) return 0
        return (diff / 86400000L).toInt()
    }

    /** The state the UI must show, computed from the backend answer. */
    fun stateOf(backendStatus: String?, paidUntil: String?, online: Boolean = true): String {
        if (!online) return STATE_OFFLINE
        val days = daysLeft(paidUntil)
        return when {
            backendStatus == STATE_PAID && days > 0 -> STATE_PAID
            backendStatus == STATE_PAID -> STATE_EXPIRED
            backendStatus == "trial" && days > 0 -> STATE_PAID
            backendStatus == STATE_EXPIRED -> STATE_EXPIRED
            backendStatus == null || backendStatus.isEmpty() -> STATE_NONE
            else -> STATE_NONE
        }
    }

    /**
     * The state the UI paints.
     *
     * A free trial has no paid_until of its own — the backend keeps its end date in trial_ends_at — so
     * the trial's date has to be read as the period that runs, or a trial device would be told it has
     * no subscription while its week is still running.
     */
    fun info(
        backendStatus: String?,
        paidUntil: String?,
        plan: String = "",
        online: Boolean = true,
        kind: String = KIND_NONE,
        trialEndsAt: String? = null
    ): Info {
        val runsTo = laterOf(paidUntil, trialEndsAt)
        val state = stateOf(backendStatus, runsTo, online)
        val source = when {
            kind.isNotEmpty() -> kind
            backendStatus == KIND_TRIAL -> KIND_TRIAL
            state == STATE_PAID -> KIND_PAID
            else -> KIND_NONE
        }
        return Info(state, runsTo, daysLeft(runsTo), plan, online, source)
    }

    /** "07 Jan 2027" — the format the design reference uses on the account card (UTC, deterministic). */
    fun formatExpiry(paidUntil: String?): String {
        val d = parse(paidUntil) ?: return ""
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(d)
    }

    /** "30 days" / "7 days" — a plan is described by its own length, never as a renewal. */
    fun describe(planCode: String?): String {
        val days = VsPlans.daysOf(planCode)
        if (days <= 0) return ""
        return "$days days"
    }
}
