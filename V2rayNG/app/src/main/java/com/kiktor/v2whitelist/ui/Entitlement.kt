package com.kiktor.v2whitelist.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.visoraa.VsSession
import com.kiktor.v2whitelist.ui.visoraa.VsSubState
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

    /** True when a backend answer actually stated a status. */
    private fun isNotEmptyStatus(status: String?): Boolean = !status.isNullOrEmpty()

    /** The last answer from the backend — any screen may read it. */
    var entitled: Boolean = false
    /** last status text from /api/v1/register — shown on the Account screen */
    var statusLabel: String = ""

    /**
     * The decision a network answer leads to (report VV-7).
     *
     * Only a successful answer that actually carries a status may take the subscription away. Anything
     * else — a 4xx/5xx body, an error object, an unreadable status — says nothing about the subscription,
     * so the last known state is kept. Treating an error body as "unpaid" is what sent an active user to
     * the payment screen. Pure on purpose: it is unit-tested.
     */
    fun decide(httpCode: Int, backendStatus: String?, trialDays: Int, knownActive: Boolean): Boolean {
        val decisive = httpCode in 200..299 && !backendStatus.isNullOrEmpty()
        return when {
            decisive && (backendStatus == "paid" || trialDays > 0) -> true
            decisive -> false
            else -> knownActive
        }
    }

    /** Active according to the snapshot stored on this device (survives connect/disconnect). */
    fun cachedActive(context: Context): Boolean = try {
        VsSession.attach(context)
        VsSession.cached().active
    } catch (t: Throwable) {
        false
    }

    /** Active by any source — in memory or the stored snapshot. Screens gate on this, never on one flag. */
    fun active(context: Context): Boolean =
        entitled || VsSubState.active() || cachedActive(context)

    private const val API_BASE = "https://vpn.visoraa.com"

    /** Calls back on the main thread with active = true only for a paid subscription. */
    fun check(context: Context, onResult: (active: Boolean, label: String) -> Unit) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        val main = Handler(Looper.getMainLooper())
        Thread {
            var active = false
            var label = ""
            // the raw answer of THIS call, folded into the one shared state below (report VV-12b)
            var code = 0
            var status = ""
            var paidUntil = ""
            var plan = ""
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
                code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                val json = try {
                    JSONObject(raw)
                } catch (ignored: Exception) {
                    null
                }
                status = json?.optString("status").orEmpty()
                val trialDays = json?.optInt("trial_days", 0) ?: 0
                paidUntil = json?.optString("paid_until").orEmpty()
                active = decide(code, status, trialDays, entitled || cachedActive(context))
                // Home is the first screen now, so this call is also the sign-in: keep the session it
                // returns, otherwise nobody stores a token until the plans screen is opened. Only a real
                // answer is stored — an error body must not overwrite a good snapshot (report VV-7).
                val decisive = code in 200..299 && status.isNotEmpty()
                if (decisive) {
                    try {
                        VsSession.attach(context)
                        val freshToken = json?.optString("token").orEmpty()
                        plan = json?.optString("plan").orEmpty()
                        if (freshToken.isNotEmpty()) {
                            VsSession.save(freshToken, status, paidUntil, plan)
                        } else {
                            VsSession.saveStatus(status, paidUntil, plan, null)
                        }
                    } catch (ignored: Throwable) {
                        // a storage hiccup must not block the screen
                    }
                }
                label = when {
                    active && status == "paid" ->
                        context.getString(R.string.vs_sub_active_until, paidUntil)
                    active -> context.getString(R.string.vs_days_left, trialDays)
                    isNotEmptyStatus(status) ->
                        context.getString(R.string.vs_servers_need_subscription)
                    else -> ""
                }
            } catch (e: Exception) {
                // offline (or the request went through a tunnel that is not up yet): never lock a paying
                // user out on a network error — keep what we already knew (report VV-7)
                active = entitled || cachedActive(context)
                label = ""
            }
            entitled = active
            statusLabel = label
            main.post {
                // Report VV-12b: Home, Account and the banner paint from this one state. Only a
                // decisive answer changes it — a timeout or an error body keeps what we already had.
                VsSubState.foldServer(code, status, paidUntil, plan)
                onResult(active, label)
            }
        }.start()
    }
}
