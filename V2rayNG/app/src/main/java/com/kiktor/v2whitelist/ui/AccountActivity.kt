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
        details?.text = "Visoraa VPN " + com.kiktor.v2whitelist.BuildConfig.VERSION_NAME
        try {
            val rawEnt = Entitlement.lastJson
            if (rawEnt.isNotEmpty()) {
                val until = org.json.JSONObject(rawEnt).optString("paid_until", "")
                if (until.length >= 19) {
                    val fmtIn = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                    val end = fmtIn.parse(until.substring(0, 19))
                    if (end != null) {
                        val left = ((end.time - System.currentTimeMillis()) / 86400000L).toInt()
                        val fmtOut = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
                        info = info + "\n" + (if (left > 0) left else 0) + " Days left" + "\n" + "30-Day Plan · Expires " + fmtOut.format(end)
                    }
                }
            }
        } catch (e: Exception) { }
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
