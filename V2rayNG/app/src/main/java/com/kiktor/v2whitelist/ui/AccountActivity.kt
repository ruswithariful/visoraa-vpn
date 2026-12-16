package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Visoraa VPN — Account screen: registers the device and starts Telegram sign-in. */
class AccountActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentViewWithToolbar(R.layout.activity_account, showHomeAsUp = true, title = getString(R.string.nav_account))
        fillAccountInfo()

        findViewById<Button>(R.id.btn_telegram_signin).setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://t.me/VisoraaVPNbot")
                )
            )
        }
        findViewById<Button>(R.id.btn_open_payment).setOnClickListener {
            startActivity(
                android.content.Intent(this, PaymentActivity::class.java)
                    .putExtra(PaymentActivity.EXTRA_STATUS, findViewById<TextView>(R.id.tv_account_status).text.toString())
            )
        }
        // Support: a real person on the other side, not a bot.
        findViewById<Button>(R.id.btn_support_telegram).setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://t.me/HelloVisoraa")
                )
            )
        }
        registerDevice()
    }

    private fun registerDevice() {
        val status = findViewById<TextView>(R.id.tv_account_status)
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        Thread {
            val text = try {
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
                when (json.optString("status")) {
                    "trial" -> getString(R.string.account_status_trial, json.optInt("trial_days", 0))
                    "paid" -> getString(R.string.account_status_paid)
                    "expired" -> getString(R.string.account_status_expired)
                    else -> getString(R.string.account_status_offline)
                }
            } catch (e: Exception) {
                getString(R.string.account_status_offline)
            }
            runOnUiThread { status.text = text }
        }.start()
    }

    companion object {
        private const val API_BASE = "https://vpn.visoraa.com"
    }

    private fun fillAccountInfo() {
        findViewById<android.view.View>(R.id.btn_telegram_signin)?.visibility = android.view.View.GONE
        val details = findViewById<TextView>(R.id.tv_account_details)
        var info = "Visoraa VPN " + com.kiktor.v2whitelist.BuildConfig.VERSION_NAME
        try {
            val j = org.json.JSONObject(Entitlement.lastJson)
            val until = j.optString("paid_until", "")
            val trial = j.optInt("trial_days", 0)
            if (until.isNotEmpty()) {
                val rawFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                val end = rawFmt.parse(until.substring(0, 19))
                val days = ((end.time - System.currentTimeMillis()) / 86400000L).toInt()
                val out = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(end)
                info += "
" + getString(R.string.accountUntil, out) +
                        "
" + getString(R.string.accountDaysLeft, if (days > 0) days else 0)
            } else if (trial > 0) {
                info += "
" + getString(R.string.accountDaysLeft, trial)
            }
        } catch (e: Exception) { }
        details?.text = info
        val base = "https://vpn.visoraa.com"
        findViewById<android.view.View>(R.id.btn_privacy)?.setOnClickListener { openUrl("$base/privacy/") }
        findViewById<android.view.View>(R.id.btn_terms)?.setOnClickListener { openUrl("$base/terms/") }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (e: Exception) {
        }
    }

}
