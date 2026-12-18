package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — welcome / registration.
 *
 * The first screen of the app. Registration is the device registration our backend already knows:
 * the phone asks for a token, keeps it in the encrypted storage and the subscription state comes back
 * with it. Telegram sign-in stays available for the operator's side of the account.
 */
class VsWelcomeActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_welcome)

        findViewById<TextView>(R.id.tv_vs_welcome_version).text = VsHome.versionLabel(this)
        findViewById<Button>(R.id.btn_vs_continue).setOnClickListener { register() }
        findViewById<Button>(R.id.btn_vs_telegram).setOnClickListener {
            VsUi.openUrl(this, VsSupport.TELEGRAM_BOT)
        }

        // A session that survived a restart is announced instead of being silently re-created.
        if (VsSession.signedIn() && VsSession.cached().active) {
            setStatus(getString(R.string.vs_signed_in))
        }
    }

    private fun setStatus(text: String) {
        findViewById<TextView>(R.id.tv_vs_welcome_status).text = text
    }

    private fun register() {
        setStatus(getString(R.string.vs_registering))
        findViewById<Button>(R.id.btn_vs_continue).isEnabled = false
        val deviceId = VsSession.deviceId(this)
        if (deviceId.isEmpty()) {
            findViewById<Button>(R.id.btn_vs_continue).isEnabled = true
            setStatus(getString(R.string.vs_error_device))
            return
        }
        VsApi.background {
            val answer = VsApi.register(deviceId, android.os.Build.MODEL)
            val json = answer.obj()
            val token = json?.optString("token").orEmpty()
            VsApi.ui {
                findViewById<Button>(R.id.btn_vs_continue).isEnabled = true
                if (token.isEmpty()) {
                    setStatus(
                        getString(
                            if (answer.offline) R.string.vs_error_offline else R.string.vs_error_device
                        )
                    )
                    return@ui
                }
                val status = json?.optString("status").orEmpty()
                val paidUntil = json?.optString("paid_until").orEmpty()
                VsSession.save(token, status, paidUntil)
                setStatus(getString(R.string.vs_register_ok))
                val info = VsSubscription.info(status, paidUntil)
                if (info.active) {
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                } else {
                    startActivity(Intent(this, VsPlansActivity::class.java))
                }
            }
        }
    }

    /** Shown when the build has no explicit version string anywhere else. */
    private fun fallbackVersion(): String = BuildConfig.VERSION_NAME
}
