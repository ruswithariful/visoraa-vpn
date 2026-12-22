package com.kiktor.v2whitelist.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.visoraa.VsJson
import com.kiktor.v2whitelist.ui.visoraa.VsSession
import com.kiktor.v2whitelist.ui.visoraa.VsSubState
import com.kiktor.v2whitelist.ui.visoraa.VsSubscription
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
    fun decide(httpCode: Int, backendStatus: String?, daysLeft: Int, knownActive: Boolean): Boolean {
        val decisive = httpCode in 200..299 && !backendStatus.isNullOrEmpty()
        return when {
            // "trial_days" is the LENGTH of the trial (7), so it cannot be the test: a device whose
            // trial ran out still gets trial_days=7 and would count as active for ever. The end date
            // the backend sent decides, which is why the caller passes the days left, not the length.
            decisive -> daysLeft > 0 && (backendStatus == "paid" || backendStatus == "trial")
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

    /**
     * One register round trip: the HTTP code and the parsed body (null when it could not be read).
     *
     * Never throws — a dead network comes back as code 0, which [decide] treats as "no information".
     */
    private fun attempt(deviceId: String): Pair<Int, JSONObject?> {
        var code = 0
        var json: JSONObject? = null
        try {
            val conn = (URL("$API_BASE/api/v1/register").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Content-Type", "application/json")
            }
            val body = JSONObject().put("device_id", deviceId).put("platform", "android")
                .put("model", android.os.Build.MODEL)
                .put("app_version", BuildConfig.VERSION_NAME)
                .toString()
            conn.outputStream.use { it.write(body.toByteArray()) }
            code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            json = try {
                JSONObject(raw)
            } catch (ignored: Exception) {
                null
            }
        } catch (ignored: Exception) {
            code = 0
            json = null
        }
        return code to json
    }

    /**
     * Calls back on the main thread with active = true when the backend states a running period —
     * a paid plan, the 7-day free trial or the KUBAN friend code — and retries twice on a dead network
     * so a fresh install cannot be left looking unpaid.
     */
    fun check(context: Context, onResult: (active: Boolean, label: String) -> Unit) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        val main = Handler(Looper.getMainLooper())
        Thread {
            var active = false
            var label = ""
            // what this device already knew before this call — a failed request must never overrule it
            val known = entitled || cachedActive(context)
            // the raw answer of THIS call, folded into the one shared state below (report VV-12b)
            var code = 0
            var json: JSONObject? = null
            var status = ""
            var paidUntil = ""
            var plan = ""
            var kind = ""
            var trialUntil = ""
            // First launch used to be one single attempt: a timeout on a phone that has just installed the
            // app left it looking unpaid for ever, with no retry anywhere (trial brief, item 5).
            for (waitMs in longArrayOf(0L, 1500L, 4000L)) {
                if (waitMs > 0L) {
                    try {
                        Thread.sleep(waitMs)
                    } catch (ignored: InterruptedException) {
                        break
                    }
                }
                val (attemptCode, attemptJson) = attempt(deviceId)
                code = attemptCode
                json = attemptJson
                if (attemptCode in 200..299 && attemptJson != null) break
            }
            try {
                status = VsJson.str(json, "status")
                kind = VsJson.str(json, "kind")
                paidUntil = VsJson.str(json, "paid_until")
                trialUntil = VsJson.str(json, "trial_ends_at")
                plan = VsJson.str(json, "plan")
                // A trial keeps its end date in trial_ends_at and leaves paid_until as JSON null, so the
                // period that actually runs is whichever of the two dates is later. Reading "null" as a
                // date (the 2026-12-22 bug) made daysLeft 0 and showed a running trial as "required".
                val runsTo = VsSubscription.laterOf(paidUntil, trialUntil)
                val daysLeft = VsSubscription.daysLeft(runsTo)
                active = decide(code, status, daysLeft, known)
                // Home is the first screen now, so this call is also the sign-in: keep the session it
                // returns, otherwise nobody stores a token until the plans screen is opened. Only a real
                // answer is stored — an error body must not overwrite a good snapshot (report VV-7).
                val decisive = code in 200..299 && status.isNotEmpty()
                if (decisive) {
                    try {
                        VsSession.attach(context)
                        val freshToken = VsJson.str(json, "token")
                        if (freshToken.isNotEmpty()) VsSession.save(freshToken, status, paidUntil, plan)
                        VsSession.saveStatus(status, paidUntil, plan, null, kind, trialUntil)
                    } catch (ignored: Throwable) {
                        // a storage hiccup must not block the screen
                    }
                }
                label = when {
                    active && status == "paid" ->
                        context.getString(R.string.vs_sub_active_until, paidUntil)
                    active -> context.getString(R.string.vs_days_left, daysLeft)
                    isNotEmptyStatus(status) ->
                        context.getString(R.string.vs_servers_need_subscription)
                    else -> ""
                }
            } catch (e: Exception) {
                // offline (or the request went through a tunnel that is not up yet): never lock a paying
                // user out on a network error — keep what we already knew (report VV-7)
                active = known
                label = ""
            }
            entitled = active
            statusLabel = label
            main.post {
                // Report VV-12b: Home, Account and the banner paint from this one state. Only a
                // decisive answer changes it — a timeout or an error body keeps what we already had.
                VsSubState.foldServer(code, status, paidUntil, plan, kind, trialUntil)
                onResult(active, label)
            }
        }.start()
    }
}
