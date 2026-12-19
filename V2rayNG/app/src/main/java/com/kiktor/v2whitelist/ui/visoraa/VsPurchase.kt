package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.kiktor.v2whitelist.R

/**
 * Visoraa VPN — the one place that starts a purchase.
 *
 * Report VV-3 moved the payment off the first screen: the app opens on the home screen and the payment
 * option is offered there (and on the plans screen). Everything that has to happen is the same as
 * before — register the device, take a link code, bind this phone to the Telegram account, open the
 * bot — plus the check for a Russian network where Telegram is unreachable, and a short poll so a
 * confirmed payment unlocks the app without a restart.
 */
object VsPurchase {

    private const val TAG = "VisoraaPurchase"
    private const val POLL_MS = 6000L
    private const val MAX_POLLS = 25

    private val main = Handler(Looper.getMainLooper())
    private var running = false

    /** Starts the Telegram purchase for [activity]; [onPaid] runs once the subscription is active. */
    fun start(activity: Activity, onPaid: (() -> Unit)? = null) {
        if (running) return
        running = true
        val deviceId = VsSession.deviceId(activity)
        if (deviceId.isEmpty()) {
            running = false
            toast(activity, activity.getString(R.string.vs_error_device))
            return
        }

        VsApi.background {
            var token = ""
            var code = 0
            var raw = ""
            var thrown: Throwable? = null
            var linkedAlready = false
            var status = ""
            var paidUntil = ""
            var plan = ""
            var telegramUp = false
            var link = ""
            try {
                val registered = VsApi.register(deviceId, android.os.Build.MODEL)
                code = registered.code
                raw = registered.raw
                val regJson = registered.obj()
                token = regJson?.optString("token").orEmpty()
                status = regJson?.optString("status").orEmpty()
                paidUntil = regJson?.optString("paid_until").orEmpty()
                plan = regJson?.optString("plan").orEmpty()
                if (token.isEmpty()) throw IllegalStateException(VsFailure.summary(code, raw))
                val answer = VsApi.linkCode(token)
                code = answer.code
                raw = answer.raw
                val json = answer.obj()
                if (!answer.ok || json == null) throw IllegalStateException(VsFailure.summary(code, raw))
                linkedAlready = json.optBoolean("linked")
                link = json.optString("code").orEmpty()
                telegramUp = VsTelegram.reachable()
            } catch (t: Throwable) {
                thrown = t
            }

            VsApi.ui {
                running = false
                if (token.isNotEmpty()) VsSession.save(token, status, paidUntil, plan)
                if (thrown != null) {
                    Log.i(TAG, "purchase failed: " + VsFailure.line("link", code, raw, thrown))
                    toast(activity, activity.getString(R.string.vs_link_failed))
                    return@ui
                }
                if (!telegramUp) {
                    showBlocked(activity, link, onPaid)
                    return@ui
                }
                val opened = VsTelegram.open(activity, link)
                val hint = if (link.isEmpty()) {
                    activity.getString(R.string.vs_tg_opening)
                } else {
                    activity.getString(R.string.vs_link_code_toast, link, VsSupport.TELEGRAM_BOT)
                }
                toast(activity, hint)
                if (opened == "none") showBlocked(activity, link, onPaid)
                pollStatus(activity, onPaid)
            }
        }
    }

    /**
     * Telegram cannot be reached from this network (the usual case on Russian mobile data): say so,
     * keep the code visible and offer the alternative payment path.
     */
    fun showBlocked(activity: Activity, link: String, onPaid: (() -> Unit)? = null) {
        Log.i(TAG, "telegram unreachable — showing the blocked-network dialog")
        val text = if (link.isEmpty()) {
            activity.getString(R.string.vs_tg_blocked_body)
        } else {
            activity.getString(R.string.vs_link_hint, link) + "\n\n" +
                activity.getString(R.string.vs_tg_blocked_body)
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.vs_tg_blocked_title))
            .setMessage(text)
            .setPositiveButton(activity.getString(R.string.vs_tg_payment_options)) { _, _ ->
                VsUi.openPlans(activity, VsSession.status())
            }
            .setNeutralButton(activity.getString(R.string.vs_tg_retry)) { _, _ ->
                start(activity, onPaid)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Watches the backend for the activation and reports it once, without a restart. */
    private fun pollStatus(activity: Activity, onPaid: (() -> Unit)?) {
        val token = VsSession.token()
        if (token.isEmpty()) return
        var polls = 0
        val tick = object : Runnable {
            override fun run() {
                polls += 1
                if (polls > MAX_POLLS || activity.isFinishing) return
                VsApi.background {
                    val answer = VsApi.me(token)
                    val json = answer.obj()
                    if (answer.ok && json != null) {
                        val status = json.optString("status")
                        val paidUntil = json.optString("paid_until")
                        val plan = json.optString("plan")
                        val linked = json.optBoolean("linked") || json.optBoolean("telegram_linked")
                        VsApi.ui {
                            VsSession.saveStatus(status, paidUntil, plan, linked)
                            if (VsSubscription.info(status, paidUntil, plan).active) {
                                toast(activity, activity.getString(R.string.vs_paid_found))
                                VsHome.refresh(activity)
                                onPaid?.invoke()
                            } else {
                                main.postDelayed(this, POLL_MS)
                            }
                        }
                    } else {
                        VsApi.ui { main.postDelayed(this, POLL_MS) }
                    }
                }
            }
        }
        main.postDelayed(tick, POLL_MS)
    }

    private fun toast(activity: Activity, text: String) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
    }
}
