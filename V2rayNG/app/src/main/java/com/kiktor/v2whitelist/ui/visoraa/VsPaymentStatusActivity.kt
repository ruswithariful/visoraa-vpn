package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — payment status.
 *
 * Reads the reserved order and asks the backend whether it has been confirmed. While payments are
 * disabled this screen says plainly that nothing is charged yet; once the operator confirms the
 * payment the subscription becomes active and the device is provisioned.
 */
class VsPaymentStatusActivity : BaseActivity() {

    companion object {
        const val EXTRA_ORDER = "vs_order_ref"
    }

    private var orderRef: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_payment_status)

        orderRef = intent?.getStringExtra(EXTRA_ORDER).orEmpty()
        findViewById<TextView>(R.id.tv_vs_status_ref).text =
            if (orderRef.isEmpty()) getString(R.string.vs_no_order) else orderRef
        findViewById<TextView>(R.id.tv_vs_status_plan).text = VsSession.cached().let { info ->
            val described = VsSubscription.describe(info.plan)
            if (described.isEmpty()) getString(R.string.vs_plans_title)
            else getString(R.string.vs_plan_expires, described, VsSubscription.formatExpiry(info.paidUntil))
        }

        findViewById<Button>(R.id.btn_vs_check_status).setOnClickListener { checkStatus() }
        findViewById<Button>(R.id.btn_vs_status_back).setOnClickListener { finish() }
        findViewById<Button>(R.id.btn_vs_status_home).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }

        if (orderRef.isNotEmpty()) checkStatus()
    }

    private fun checkStatus() {
        setState(getString(R.string.vs_status_pending), false)
        val deviceId = VsSession.deviceId(this)
        VsApi.background {
            val reg = VsApi.register(deviceId, android.os.Build.MODEL).obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isEmpty()) {
                VsApi.ui { setState(getString(R.string.vs_servers_offline), false) }
                return@background
            }
            VsSession.save(token, reg?.optString("status").orEmpty(), reg?.optString("paid_until").orEmpty())
            val status = reg?.optString("status").orEmpty()
            val paidUntil = reg?.optString("paid_until").orEmpty()
            var orderState = ""
            if (orderRef.isNotEmpty()) {
                orderState = VsApi.orderStatus(token, orderRef).obj()?.optString("status").orEmpty()
            }
            VsApi.ui {
                val paid = status == VsSubscription.STATE_PAID || orderState == "paid"
                when {
                    paid -> {
                        setState(getString(R.string.vs_status_paid), true)
                        VsSession.saveStatus(VsSubscription.STATE_PAID, paidUntil)
                        VsProvisioner.provision(this) { _, _, _ -> }
                    }
                    orderState == "cancelled" -> setState(getString(R.string.vs_status_cancelled), false)
                    else -> setState(getString(R.string.vs_status_pending), false)
                }
            }
        }
    }

    private fun setState(text: String, positive: Boolean) {
        val pill = findViewById<TextView>(R.id.tv_vs_status_state)
        pill.text = text
        VsUi.pillStyle(pill, positive)
    }
}
