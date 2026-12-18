package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity
import org.json.JSONObject

/**
 * Visoraa VPN — welcome / registration.
 *
 * Registration is the device registration our backend already knows: the phone asks for a token, keeps
 * it in the session storage and the subscription state comes back with it. Telegram sign-in binds that
 * device to the owner's Telegram account, which is where a payment may have already happened.
 *
 * Every step is bounded and reports itself: a timeout, a failed call or a storage error ends up as text
 * on this screen (never an endless "Registering…"), and the same text goes to logcat under TAG.
 */
class VsWelcomeActivity : BaseActivity() {

    private lateinit var statusView: TextView
    private lateinit var detailView: TextView
    private lateinit var codeView: TextView
    private lateinit var continueButton: Button
    private lateinit var telegramButton: Button
    private lateinit var checkButton: Button

    private val main = Handler(Looper.getMainLooper())
    private var busy = false
    private var polls = 0
    private var pendingCode = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_welcome)
        VsSession.attach(this)

        statusView = findViewById(R.id.tv_vs_welcome_status)
        detailView = findViewById(R.id.tv_vs_welcome_detail)
        codeView = findViewById(R.id.tv_vs_welcome_code)
        continueButton = findViewById(R.id.btn_vs_continue)
        telegramButton = findViewById(R.id.btn_vs_telegram)
        checkButton = findViewById(R.id.btn_vs_check)

        findViewById<TextView>(R.id.tv_vs_welcome_version).text = VsHome.versionLabel(this)

        continueButton.setOnClickListener { register() }
        telegramButton.setOnClickListener { linkTelegram() }
        checkButton.setOnClickListener { checkStatus(manual = true) }

        if (VsSession.signedIn()) {
            setStatus(getString(R.string.vs_signed_in))
            if (VsSession.linked()) setDetail(getString(R.string.vs_linked))
        }
        if (VsSession.storageDegraded()) {
            setDetail(getString(R.string.vs_storage_degraded) + " (" + VsSession.storageError() + ")")
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    //region small view helpers
    private fun setStatus(text: String) {
        statusView.text = text
        Log.i(TAG, "status: $text")
    }

    private fun setDetail(text: String) {
        detailView.text = text
        detailView.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        if (text.isNotEmpty()) Log.i(TAG, "detail: $text")
    }

    private fun setCode(text: String) {
        codeView.text = text
        codeView.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun setBusy(value: Boolean) {
        busy = value
        continueButton.isEnabled = !value
        telegramButton.isEnabled = !value
        continueButton.alpha = if (value) 0.65f else 1f
        telegramButton.alpha = if (value) 0.65f else 1f
    }

    /** Shows why a step stopped: the exception, or the server's own answer. */
    private fun fail(step: String, thrown: Throwable?, code: Int, raw: String) {
        setStatus(getString(R.string.vs_error_device))
        setDetail(getString(R.string.vs_detail_label, VsFailure.line(step, code, raw, thrown)))
    }
    //endregion

    private fun deviceIdOrFail(): String {
        val deviceId = VsSession.deviceId(this)
        if (deviceId.isEmpty()) {
            setDetail(getString(R.string.vs_detail_label, "ANDROID_ID unavailable and no fallback id"))
        }
        return deviceId
    }

    /** Plain registration: token in, then straight to Home or to the plans screen. */
    private fun register() {
        if (busy) return
        val deviceId = deviceIdOrFail()
        if (deviceId.isEmpty()) {
            setStatus(getString(R.string.vs_error_device))
            return
        }
        setBusy(true)
        setCode("")
        setStatus(getString(R.string.vs_registering))
        setDetail("")

        VsApi.background {
            var token = ""
            var code = 0
            var raw = ""
            var thrown: Throwable? = null
            var status = ""
            var paidUntil = ""
            var linked = false
            try {
                val answer = VsApi.register(deviceId, android.os.Build.MODEL)
                code = answer.code
                raw = answer.raw
                val json = answer.obj()
                token = json?.optString("token").orEmpty()
                status = json?.optString("status").orEmpty()
                paidUntil = json?.optString("paid_until").orEmpty()
                linked = json?.optBoolean("linked") ?: json?.optBoolean("telegram_linked") ?: false
            } catch (t: Throwable) {
                thrown = t
            }
            VsApi.ui {
                setBusy(false)
                if (token.isEmpty()) {
                    fail("register", thrown, code, raw)
                    return@ui
                }
                VsSession.save(token, status, paidUntil)
                VsSession.saveStatus(status, paidUntil, linked = linked)
                setStatus(getString(R.string.vs_register_ok))
                setDetail(VsFailure.line("register", code, raw, null))
                if (VsSubscription.info(status, paidUntil).active) {
                    openHome()
                } else {
                    startActivity(Intent(this, VsPlansActivity::class.java))
                }
            }
        }
    }

    /** Telegram sign-in: ask the server for a binding code, hand it to the bot, then watch for payment. */
    private fun linkTelegram() {
        if (busy) return
        val deviceId = deviceIdOrFail()
        if (deviceId.isEmpty()) {
            setStatus(getString(R.string.vs_error_device))
            return
        }
        setBusy(true)
        setCode("")
        setStatus(getString(R.string.vs_linking))
        setDetail("")

        VsApi.background {
            var token = ""
            var code = 0
            var raw = ""
            var thrown: Throwable? = null
            var url = ""
            var linkedAlready = false
            var status = ""
            var paidUntil = ""
            try {
                val registered = VsApi.register(deviceId, android.os.Build.MODEL)
                code = registered.code
                raw = registered.raw
                val regJson = registered.obj()
                token = regJson?.optString("token").orEmpty()
                status = regJson?.optString("status").orEmpty()
                paidUntil = regJson?.optString("paid_until").orEmpty()
                if (token.isEmpty()) {
                    throw IllegalStateException(VsFailure.summary(code, raw))
                }
                val answer = VsApi.linkCode(token)
                code = answer.code
                raw = answer.raw
                val json = answer.obj()
                if (!answer.ok || json == null) {
                    throw IllegalStateException(VsFailure.summary(code, raw))
                }
                linkedAlready = json.optBoolean("linked")
                val fresh = json.optString("code").orEmpty()
                url = json.optString("url").orEmpty()
                if (!linkedAlready && (fresh.isEmpty() || url.isEmpty())) {
                    throw IllegalStateException("no link code: " + VsFailure.summary(code, raw))
                }
                pendingCode = fresh
            } catch (t: Throwable) {
                thrown = t
            }
            VsApi.ui {
                setBusy(false)
                if (token.isEmpty()) {
                    fail("link", thrown, code, raw)
                    return@ui
                }
                VsSession.save(token, status, paidUntil)
                if (thrown != null) {
                    setStatus(getString(R.string.vs_link_failed))
                    setDetail(getString(R.string.vs_detail_label, VsFailure.line("link", code, raw, thrown)))
                    return@ui
                }
                if (linkedAlready) {
                    setStatus(getString(R.string.vs_linked))
                    checkStatus(manual = false)
                    return@ui
                }
                setStatus(getString(R.string.vs_link_code_label))
                setCode(pendingCode)
                setDetail(getString(R.string.vs_link_hint, pendingCode) + "\n" + VsSupport.TELEGRAM_BOT)
                checkButton.visibility = View.VISIBLE
                VsUi.openUrl(this, url)
                startPolling()
            }
        }
    }

    /** Asks the backend whether this device is paid now; the server is the only source of truth. */
    fun checkStatus(manual: Boolean) {
        val token = VsSession.token()
        if (token.isEmpty()) {
            if (manual) register()
            return
        }
        if (manual) {
            setStatus(getString(R.string.vs_checking))
            setDetail("")
        }
        VsApi.background {
            var status = ""
            var paidUntil = ""
            var plan = ""
            var linked = false
            var ok = false
            var code = 0
            var raw = ""
            var thrown: Throwable? = null
            try {
                val answer = VsApi.me(token)
                code = answer.code
                raw = answer.raw
                val json: JSONObject? = answer.obj()
                ok = answer.ok && json != null
                status = json?.optString("status").orEmpty()
                paidUntil = json?.optString("paid_until").orEmpty()
                plan = json?.optString("plan").orEmpty()
                linked = json?.optBoolean("linked") ?: json?.optBoolean("telegram_linked") ?: false
            } catch (t: Throwable) {
                thrown = t
            }
            VsApi.ui {
                if (!ok) {
                    if (manual) {
                        setStatus(getString(R.string.vs_error_offline))
                        setDetail(getString(R.string.vs_detail_label, VsFailure.line("me", code, raw, thrown)))
                    }
                    return@ui
                }
                VsSession.saveStatus(status, paidUntil, plan, linked)
                VsSession.save(token, status, paidUntil, plan)
                if (VsSubscription.info(status, paidUntil, plan).active) {
                    setStatus(getString(R.string.vs_paid_found))
                    openHome()
                } else if (manual) {
                    setStatus(getString(R.string.vs_still_unpaid, status))
                }
            }
        }
    }

    /** After sending the code to the bot, watch for the activation for a few minutes. */
    private fun startPolling() {
        polls = 0
        val tick = object : Runnable {
            override fun run() {
                polls += 1
                if (polls > MAX_POLLS) {
                    setStatus(getString(R.string.vs_link_code_label))
                    return
                }
                if (!isFinishing) {
                    checkStatus(manual = false)
                    main.postDelayed(this, POLL_MS)
                }
            }
        }
        main.postDelayed(tick, POLL_MS)
    }

    private fun openHome() {
        main.removeCallbacksAndMessages(null)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        private const val TAG = "VisoraaWelcome"
        private const val POLL_MS = 5000L
        private const val MAX_POLLS = 36
    }
}
