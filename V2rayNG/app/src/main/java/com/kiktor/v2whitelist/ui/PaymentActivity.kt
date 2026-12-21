package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.visoraa.VsPlans

/**
 * Visoraa VPN — payment screen.
 *
 * The two plans on sale: 30 days for 100 ₽ and 12 months for 1000 ₽, one active device per
 * subscription. The first 7 days are free and switch on by themselves, so no plan is offered for them and
 * none of this copy may describe paying for that week. No payment method is named anywhere: instructions
 * come from the operator, and are only shown when this build was given verified ones
 * (see BuildConfig.PAY_SBP_ENABLED).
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
        findViewById<android.view.View>(R.id.btn_plan_month)?.setOnClickListener { createOrder(VsPlans.CODE_MONTH) }
        findViewById<android.view.View>(R.id.btn_plan_year)?.setOnClickListener { createOrder(VsPlans.CODE_YEAR) }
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

    /** Registers an order on our API; the operator is pinged in Telegram and confirms it by hand. */
    private fun createOrder(plan: String) {
        setStatus(getString(R.string.vs_order_sending))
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
                    setStatus(getString(R.string.vs_error_offline))
                    return@Thread
                }
                val res = post(
                    "$API_BASE/api/v1/order",
                    org.json.JSONObject().put("token", token).put("plan", plan).toString()
                )
                val amount = res.optDouble("amount", 0.0)
                val ref = res.optString("order_ref")
                if (ref.isEmpty()) {
                    setStatus(getString(R.string.vs_order_failed))
                    return@Thread
                }
                // Keep the order flow working (the operator is notified) but never show requisites that
                // were not verified for this build, and never name a payment method in the copy.
                val when_ = getString(
                    if (plan == VsPlans.CODE_YEAR) R.string.vs_plan_year else R.string.vs_plan_month
                )
                setStatus(
                    getString(R.string.vs_order_created, ref, when_) + "\n" +
                        getString(R.string.vs_order_amount, String.format("%.2f", amount)) + "\n" +
                        getString(R.string.vs_payment_unavailable_body)
                )
                if (BuildConfig.PAY_SBP_ENABLED) openUrl(SBP_LINK)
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
