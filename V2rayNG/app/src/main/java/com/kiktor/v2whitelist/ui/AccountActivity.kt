package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Visoraa VPN — Account screen.
 *
 * Sign-in runs through Telegram: the button opens @VisoraaVPNbot, which hands the app a token.
 * The in-app handshake replaces the plain link once the bot flow is finished; until then the
 * screen states honestly what it does.
 */
class AccountActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentViewWithToolbar(R.layout.activity_account, showHomeAsUp = true, title = getString(R.string.nav_account))

        findViewById<Button>(R.id.btn_telegram_signin).setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://t.me/VisoraaVPNbot")
                )
            )
        }
        // Register this device with the Visoraa backend; the returned token is the device's identity.
        registerDevice()
    }

    /** Calls POST /api/v1/register with the device id and shows the account state it answers with. */
    private fun registerDevice() {
        val status = findViewById<TextView>(R.id.tv_account_status)
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        status.text = getString(R.string.account_status_checking)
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
                val days = json.optInt("trial_days", 0)
                when (json.optString("status")) {
                    "trial" -> getString(R.string.account_status_trial, days)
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
}
