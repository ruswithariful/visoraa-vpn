package com.kiktor.v2whitelist.ui.visoraa

import android.app.AlertDialog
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
 * Visoraa VPN — the first screen: the offer, the price and one action.
 *
 * There is no "Continue" button and no account form: the device registers itself the moment the
 * screen opens and one button opens the app (report VV-3: the payment option belongs on the home
 * screen, not on the very first launch). Both prices and the language switcher are visible here, and
 * the notice explains the Russian-network problem before the user ever needs it.
 *
 * Every step is bounded and reports itself: a timeout, a failed call or a blocked network ends up as
 * text on this screen (never an endless "Registering…"), and the same text goes to logcat as TAG.
 */
class VsWelcomeActivity : BaseActivity() {

    private lateinit var statusView: TextView
    private lateinit var detailView: TextView
    private lateinit var codeView: TextView
    private lateinit var ctaButton: Button
    private lateinit var checkButton: Button
    private lateinit var retryButton: Button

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
        ctaButton = findViewById(R.id.btn_vs_telegram)
        checkButton = findViewById(R.id.btn_vs_check)
        retryButton = findViewById(R.id.btn_vs_retry)

        findViewById<TextView>(R.id.tv_vs_welcome_version).text = VsHome.versionLabel(this)

        ctaButton.setOnClickListener { openApp() }
        checkButton.setOnClickListener { checkStatus(manual = true) }
        retryButton.setOnClickListener { register() }

        bindLanguage(R.id.btn_vs_lang_en, VsLocale.EN)
        bindLanguage(R.id.btn_vs_lang_ru, VsLocale.RU)
        bindLanguage(R.id.btn_vs_lang_de, VsLocale.DE)
        paintLanguage()

        if (VsSession.storageDegraded()) {
            setDetail(getString(R.string.vs_storage_degraded) + " (" + VsSession.storageError() + ")")
        }
        // no button for this: the phone states who it is as soon as the screen is up
        register()
    }

    override fun onResume() {
        super.onResume()
        // A payment confirmed in the bot must unlock this screen without a restart.
        if (!busy && VsSession.signedIn()) checkStatus(manual = false)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    //region view helpers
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
        ctaButton.isEnabled = !value
        checkButton.isEnabled = !value
        retryButton.isEnabled = !value
        val alpha = if (value) 0.65f else 1f
        ctaButton.alpha = alpha
        checkButton.alpha = alpha
    }

    /** Shows why a step stopped: the exception, or the server's own answer. */
    private fun fail(step: String, thrown: Throwable?, code: Int, raw: String) {
        setStatus(getString(R.string.vs_error_device))
        setDetail(getString(R.string.vs_detail_label, VsFailure.line(step, code, raw, thrown)))
        retryButton.visibility = View.VISIBLE
    }

    private fun deviceIdOrFail(): String {
        val deviceId = VsSession.deviceId(this)
        if (deviceId.isEmpty()) {
            setDetail(getString(R.string.vs_detail_label, "ANDROID_ID unavailable and no fallback id"))
        }
        return deviceId
    }
    //endregion

    //region language
    private fun bindLanguage(viewId: Int, tag: String) {
        findViewById<TextView>(viewId).setOnClickListener {
            if (VsLocale.current() == tag) return@setOnClickListener
            VsLocale.set(this, tag)
            recreate()
        }
    }

    /** The active language is bright, the others stay dimmed. */
    private fun paintLanguage() {
        val current = VsLocale.current()
        for ((viewId, tag) in listOf(
            R.id.btn_vs_lang_en to VsLocale.EN,
            R.id.btn_vs_lang_ru to VsLocale.RU,
            R.id.btn_vs_lang_de to VsLocale.DE
        )) {
            val view = findViewById<TextView>(viewId)
            val active = current == tag || (current.isEmpty() && tag == VsLocale.EN)
            view.setTextColor(
                getColor(if (active) R.color.vs_cyan else R.color.vs_text_dim)
            )
            view.alpha = if (active) 1f else 0.7f
        }
    }
    //endregion

    /** Device registration: the screen's own first step, and the retry behind the error text. */
    private fun register() {
        if (busy) return
        val deviceId = deviceIdOrFail()
        if (deviceId.isEmpty()) {
            setStatus(getString(R.string.vs_error_device))
            retryButton.visibility = View.VISIBLE
            return
        }
        setBusy(true)
        setStatus(getString(R.string.vs_preparing))
        setDetail("")
        retryButton.visibility = View.GONE

        VsApi.background {
            var token = ""
            var code = 0
            var raw = ""
            var thrown: Throwable? = null
            var status = ""
            var paidUntil = ""
            var plan = ""
            try {
                val answer = VsApi.register(deviceId, android.os.Build.MODEL)
                code = answer.code
                raw = answer.raw
                val json = answer.obj()
                token = json?.optString("token").orEmpty()
                status = json?.optString("status").orEmpty()
                paidUntil = json?.optString("paid_until").orEmpty()
                plan = json?.optString("plan").orEmpty()
            } catch (t: Throwable) {
                thrown = t
            }
            VsApi.ui {
                setBusy(false)
                if (token.isEmpty()) {
                    fail("register", thrown, code, raw)
                    return@ui
                }
                VsSession.save(token, status, paidUntil, plan)
                if (VsSubscription.info(status, paidUntil).active) {
                    setStatus(getString(R.string.vs_paid_found))
                    openHome()
                } else {
                    setStatus(getString(R.string.vs_register_ok))
                }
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

    /** The first screen is onboarding: it opens the app, the payment is offered inside it. */
    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java))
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
