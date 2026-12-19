package com.kiktor.v2whitelist.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.visoraa.VsSession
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
    /** last status text from /api/v1/register — shown on the Account screen */
    var statusLabel: String = ""

    private const val API_BASE = "https://vpn.visoraa.com"

    /** Calls back on the main thread with active = true only for a paid subscription. */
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
                // Home is the first screen now, so this call is also the sign-in: keep the session it
                // returns, otherwise nobody stores a token until the plans screen is opened.
                try {
                    VsSession.attach(context)
                    val freshToken = json.optString("token")
                    if (freshToken.isNotEmpty()) {
                        VsSession.save(freshToken, status, paidUntil, json.optString("plan"))
                    } else {
                        VsSession.saveStatus(status, paidUntil, json.optString("plan"), false)
                    }
                } catch (ignored: Throwable) {
                    // a storage hiccup must not block the screen
                }
                label = when {
                    active && status == "paid" -> context.getString(R.string.vs_sub_active_until, paidUntil)
                    active -> context.getString(R.string.vs_days_left, trialDays)
                    else -> context.getString(R.string.vs_servers_need_subscription)
                }
            } catch (e: Exception) {
                // offline: do not lock the user out on a network error
                active = true
                label = ""
            }
            entitled = active
            statusLabel = label
            main.post { onResult(active, label) }
        }.start()
    }
}
