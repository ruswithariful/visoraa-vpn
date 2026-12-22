package com.kiktor.v2whitelist.ui.visoraa

import org.json.JSONObject

/**
 * Visoraa VPN — reading the backend's JSON safely.
 *
 * Why this exists (bug found 2026-12-22): a device whose only period is the free trial gets
 * `"paid_until": null` from /register and /me, and org.json's `optString()` answers the literal string
 * `"null"` for a JSON null — never an empty string. The old call sites therefore read a date that does
 * not exist, `daysLeft("null")` came out 0, and the Home card told every fresh user "A subscription is
 * required" while the backend was serving them a running 7-day trial. Devices with a real `paid_until`
 * were unaffected, which is how the bug survived several releases.
 *
 * Rule: only a real, non-empty value is a value — `null`, `"null"`, `"0"` and blanks are all "absent".
 */
object VsJson {

    /** [key] of [json] as a string, or "" when the field is missing, a JSON null or a null-ish word. */
    fun str(json: JSONObject?, key: String): String {
        if (json == null) return ""
        val raw = json.opt(key) ?: return ""
        if (raw === JSONObject.NULL) return ""
        val text = raw.toString().trim()
        return if (text.isEmpty() || text.equals("null", ignoreCase = true) || text == "0") "" else text
    }

    /** [str], or null when the field carries no value — for callers that take a nullable date. */
    fun date(json: JSONObject?, key: String): String? = str(json, key).ifEmpty { null }
}
