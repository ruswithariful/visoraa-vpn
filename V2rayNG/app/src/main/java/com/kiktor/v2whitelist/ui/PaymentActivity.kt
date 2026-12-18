package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R

/**
 * Visoraa VPN — payment screen.
 *
 * Two plans, both available from the first purchase: 7 ₽ for 7 days and 100 ₽ for 30 days, one active
 * device per subscription. Payment instructions are supplied by the operator and are only shown when this
 * build was given verified ones (see BuildConfig.PAY_SBP_ENABLED).
 */
class PaymentActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wirePlans()
        setContentViewWithToolbar(
            R.layout.activity_payment,
            showHomeAsUp = true,
            title = getString(R.string.payment_title)
        )

        findViewById<TextView>(R.id.tv_payment_status).text = intent.getStringExtra(EXTRA_STATUS).orEmpty()

        val payButton = findViewById<Button>(R.id.btn_pay_telegram)
        if (BuildConfig.PAY_SBP_ENABLED) {
            payButton.setOnClickListener { openUrl(SBP_LINK) }
        } else {
            // No verified payment instructions in this build: show no payment details at all.
            payButton.visibility = android.view.View.GONE
        }
    }

    companion object {
        const val EXTRA_STATUS = "status_text"
        private const val API_BASE = "https://vpn.visoraa.com"
    }

    // Back must not drop the user onto the home screen and leave the VPN usable:
    // send the app to the background instead, so the payment step has to be faced.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }

    // Supplied at build time; empty unless verified payment instructions were provided for the build.
    private val SBP_LINK: String = BuildConfig.PAY_SBP_URL

    private fun wirePlans() {
        findViewById<android.view.View>(R.id.btn_plan_7)?.setOnClickListener { createOrder("7") }
        findViewById<android.view.View>(R.id.btn_plan_100)?.setOnClickListener { createOrder("100") }
    }

    private fun setStatus(text: String) {
        runOnUiThread { findViewById<TextView>(R.id.tv_payment_status).text = text }
    }

    private fun openUrl(url: String) {
        runOnUiThread {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            } catch (e: Exception) {
            }
        }
    }

    /** Registers an order on our API (the owner is pinged in Telegram), then opens SBP. */
    private fun createOrder(plan: String) {
        setStatus("Creating the order…")
        Thread {
            try {
                val deviceId = android.provider.Settings.Secure.getString(
                    contentResolver, android.provider.Settings.Secure.ANDROID_ID
                ) ?: ""
                val reg = post(
                    "$API_BASE/api/v1/register",
                    org.json.JSONObject().put("device_id", deviceId)
                        .put("platform", "android")
                        .put("model", android.os.Build.MODEL).toString()
                )
                val token = reg.optString("token")
                if (token.isEmpty()) {
                    setStatus("Order failed — no access token. Check your connection.")
                    return@Thread
                }
                val planCode = if (plan == "100") "month" else "week"
                val res = post(
                    "$API_BASE/api/v1/order",
                    org.json.JSONObject().put("token", token).put("plan", planCode).toString()
                )
                val amount = res.optDouble("amount", 0.0)
                val ref = res.optString("order_ref")
                if (ref.isEmpty()) {
                    setStatus("Order failed. Please try again.")
                    return@Thread
                }
                val days = if (planCode == "month") "30 days" else "7 days"
                if (BuildConfig.PAY_SBP_ENABLED) {
                    setStatus(
                        "Order " + ref + " — " + days + "\n" +
                            "Send exactly " + String.format("%.2f", amount) + " ₽ via SBP (Sber / T-Bank).\n" +
                            "Activates right after the payment is confirmed."
                    )
                    openUrl(SBP_LINK)
                } else {
                    // Keep the order flow working (the operator is notified) but never show requisites
                    // that were not verified for this build.
                    setStatus(
                        "Order " + ref + " — " + days + "\n" +
                            "Amount due: " + String.format("%.2f", amount) + " ₽\n" +
                            "Payment instructions are sent by the operator."
                    )
                }
            } catch (e: Exception) {
                setStatus("Network error: " + (e.message ?: "unknown"))
            }
        }.start()
    }

    private fun post(url: String, body: String): org.json.JSONObject {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val raw = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        return org.json.JSONObject(raw)
    }

}
