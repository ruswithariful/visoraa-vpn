package com.kiktor.v2whitelist.ui.visoraa

import com.kiktor.v2whitelist.R
import java.util.Locale

/**
 * Visoraa VPN — friend code (owner's rules 2026-12-20).
 *
 * The code is "KUBAN" and is accepted in ANY case. Nothing in the app ever compares what the user
 * typed: everything goes through [normalize] first, so "kuban", "KUBAN", "Kuban", "kUbAn" and
 * "  kUbAn  " are one and the same code. The normalised value is also what is sent to the server, so
 * the two ends cannot disagree about which code was meant.
 *
 * The server stays the authority on "once per device" and on the global limit; this object only
 * normalises the input and turns the server's answer into something a screen can print.
 *
 * Pure Kotlin apart from the string ids, so every rule here is unit-tested (see VsPromoTest).
 */
object VsPromo {

    const val KUBAN = "kuban"

    /** Trimmed and lower-cased: the only form ever compared or sent. */
    fun normalize(raw: String?): String = (raw ?: "").trim().lowercase(Locale.US)

    /** True when [raw] is the friend code, whatever case and spacing it arrived in. */
    fun isKuban(raw: String?): Boolean = normalize(raw) == KUBAN

    /** What a redemption attempt led to. */
    enum class Result { OK, EMPTY, INVALID, USED, LIMIT, OFFLINE, ERROR }

    /**
     * Maps the server's answer.
     *
     * The endpoint always answers 200 with an explicit ok/error — a refused code is never an HTTP
     * error — so anything outside 2xx means the request did not get through, and an error string this
     * build does not know must not be printed as "not valid", which would blame the user's code for a
     * server-side oddity.
     */
    fun classify(httpCode: Int, ok: Boolean, error: String): Result = when {
        httpCode !in 200..299 -> Result.OFFLINE
        ok -> Result.OK
        else -> when (error.trim().lowercase(Locale.US)) {
            "empty" -> Result.EMPTY
            "invalid" -> Result.INVALID
            "already_used" -> Result.USED
            "limit_reached" -> Result.LIMIT
            else -> Result.ERROR
        }
    }

    /** The line the screen prints for an outcome (the OK line takes the new expiry date as %1$s). */
    fun messageRes(result: Result): Int = when (result) {
        Result.OK -> R.string.vs_promo_ok
        Result.EMPTY -> R.string.vs_promo_empty
        Result.INVALID -> R.string.vs_promo_invalid
        Result.USED -> R.string.vs_promo_used
        Result.LIMIT -> R.string.vs_promo_limit
        else -> R.string.vs_promo_error
    }
}
