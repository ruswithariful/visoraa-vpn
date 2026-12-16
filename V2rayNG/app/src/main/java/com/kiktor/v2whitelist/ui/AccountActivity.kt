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
        // Support: an in-app chat — messages go straight to the operator's Telegram,
        // their reply comes back here (the button also offers the Telegram fallback).
        findViewById<Button>(R.id.btn_support_telegram).setOnClickListener { openSupportChat() }
        registerDevice()
    }

    private var chatCache = ""

    /** In-app support chat: shows the thread and sends a new message. */
    private fun openSupportChat() {
        val input = android.widget.EditText(this).apply {
            hint = "Напишите сообщение…"
            setPadding(48, 32, 48, 32)
            minLines = 2
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Поддержка Visoraa")
            .setMessage(chatCache.ifEmpty { "Опишите проблему — оператор ответит здесь. Ответ также можно получить в Telegram." })
            .setView(input)
            .setPositiveButton("Отправить") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) sendSupport(text)
            }
            .setNeutralButton("Telegram") { _, _ -> openUrl("https://t.me/HelloVisoraa") }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun sendSupport(text: String) {
        android.widget.Toast.makeText(this, "Отправляем…", android.widget.Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val token = registerToken()
                post("$API_BASE/api/v1/support/send", JSONObject().put("token", token).put("text", text))
                val res = post("$API_BASE/api/v1/support/list", JSONObject().put("token", token))
                val arr = res.optJSONArray("messages") ?: org.json.JSONArray()
                val sb = StringBuilder()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    sb.append(if (m.optString("dir") == "out") "▸ " else "• ")
                        .append(m.optString("text")).append("\n")
                }
                chatCache = sb.toString()
                runOnUiThread { openSupportChat() }
            } catch (e: Exception) {
                runOnUiThread {
                    android.widget.Toast.makeText(this, "Нет связи — попробуйте Telegram", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    /** Registers this device and returns its access token. */
    private fun registerToken(): String {
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val json = post(
            "$API_BASE/api/v1/register",
            JSONObject().put("device_id", deviceId).put("platform", "android").put("model", android.os.Build.MODEL)
        )
        return json.optString("token")
    }

    private fun post(url: String, body: JSONObject): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val raw = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        return JSONObject(raw)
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
        if (Entitlement.statusLabel.isNotEmpty()) {
            details?.text = details?.text.toString() + "\n" + Entitlement.statusLabel
        }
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
