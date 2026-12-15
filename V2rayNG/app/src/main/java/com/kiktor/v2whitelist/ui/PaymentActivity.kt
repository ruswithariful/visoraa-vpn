package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R

/**
 * Visoraa VPN — payment screen.
 *
 * 7 days are free; after that 50 ₽ per device per month. The payment itself is settled in
 * our Telegram bot (SBP QR or card, one order per device), so this screen states the price,
 * opens the bot and shows whether the device is still in trial or already paid.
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

        findViewById<Button>(R.id.btn_pay_telegram).setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://t.me/VisoraaVPNbot")
                )
            )
        }
    }

    companion object {
        const val EXTRA_STATUS = "status_text"
    }

    // Back must not drop the user onto the home screen and leave the VPN usable:
    // send the app to the background instead, so the payment step has to be faced.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }

    private val PLAN_URL = "https://t.me/VisoraaVPNbot"

    private fun wirePlans() {
        findViewById<android.view.View>(R.id.btn_plan_7)?.setOnClickListener { openBot("7") }
        findViewById<android.view.View>(R.id.btn_plan_100)?.setOnClickListener { openBot("100") }
    }

    private fun openBot(plan: String) {
        val url = if (plan == "7") "$PLAN_URL?start=7" else "$PLAN_URL?start=100"
        try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        catch (e: Exception) { }
    }

}
