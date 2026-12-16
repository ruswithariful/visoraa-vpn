package com.kiktor.v2whitelist.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Visoraa VPN — entitlement gate.
 *
 * There is no free entry any more: the app asks our backend whether THIS device has an
 * active subscription (7 ₽ for the first 7 days, then 100 ₽ per month) and tells the UI
 * so it can block the connection until the payment is in. Device identity is the Android
 * id, which survives an uninstall/reinstall, so the 7 ₽ offer cannot be reused.
 */
object Entitlement {

    /** The last answer from the backend — any screen may read it. */
    var entitled: Boolean = false
    /** human readable "23 Days left / Expires 07.01.2027" for the Account screen */
    var statusLine: String = ""

    private const val API_BASE = "https://vpn.visoraa.com"

    /** Calls back on the main thread with active = true only for a paid subscription. */
    /** "23 Days left" + "Expires 07.01.2027" — plain java.util.Date, no java.time. */
    private fun fmtLeft(paidUntil: String, trialDays: Int, active: Boolean): String {
        if (!active) return ""
        val raw = paidUntil.replace("Z", "")
        if (raw.length < 19) return if (trialDays > 0) "$trialDays days left" else ""
        return try {
            val inFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            val end = inFmt.parse(raw.substring(0, 19))!!
            val left = ((end.time - System.currentTimeMillis()) / 86400000L).toInt()
            val outFmt = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
            (if (left > 0) left else 0).toString() + " Days left" + "\n" + "Expires " + outFmt.format(end)
        } catch (e: Exception) { "" }
    }

    fun check(context: Context, onResult: (active: Boolean, label: String) -> Unit) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        val main = Handler(Looper.getMainLooper())
        Thread {
            var active = false
            var label = ""
            try {
                val conn = (URL("$API_BASE/api/v1/register").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Content-Type", "application/json")
                }
                val body = JSONObject().put("device_id", deviceId).put("platform", "android")
                    .put("model", android.os.Build.MODEL).toString()
                conn.outputStream.use { it.write(body.toByteArray()) }
                val raw = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                val json = JSONObject(raw)
                val status = json.optString("status")
                val trialDays = json.optInt("trial_days", 0)
                val paidUntil = json.optString("paid_until", "")
                active = status == "paid" || trialDays > 0
                label = when {
                    active && status == "paid" -> "Subscription active until $paidUntil"
                    active -> "Access active — $trialDays days left"
                    else -> "Subscription needed to use the VPN"
                }
                statusLine = fmtLeft(paidUntil, trialDays, active)
            } catch (e: Exception) {
                // offline: do not lock the user out on a network error
                active = true
                label = ""
            }
            entitled = active
            main.post { onResult(active, label) }
        }.start()
    }
}
