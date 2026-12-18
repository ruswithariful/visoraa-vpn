package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — account and subscription management.
 *
 * Shows the subscription state the backend gave us (plan, days left, expiry) plus the ways to pay,
 * get support and read the policies. The device is identified by a masked id only.
 */
class VsAccountActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_account)
        VsUi.bindNav(this, VsUi.TAB_ACCOUNT)

        findViewById<View>(R.id.btn_vs_account_settings).setOnClickListener {
            startActivity(Intent(this, VsSettingsActivity::class.java))
        }
        findViewById<View>(R.id.row_vs_pay).setOnClickListener {
            startActivity(Intent(this, VsPlansActivity::class.java))
        }
        findViewById<View>(R.id.row_vs_support).setOnClickListener { VsSupport.open(this) }
        findViewById<View>(R.id.row_vs_telegram).setOnClickListener {
            VsUi.openUrl(this, VsSupport.TELEGRAM_SUPPORT)
        }
        findViewById<View>(R.id.row_vs_privacy).setOnClickListener {
            VsUi.openUrl(this, VsApi.BASE + "/privacy/")
        }
        findViewById<View>(R.id.row_vs_terms).setOnClickListener {
            VsUi.openUrl(this, VsApi.BASE + "/terms/")
        }
        findViewById<TextView>(R.id.tv_vs_acc_version).text = VsHome.versionLabel(this)
        findViewById<TextView>(R.id.tv_vs_acc_device).text =
            getString(R.string.vs_device_id) + ": " + maskedDevice()

        findViewById<View>(R.id.nav_home)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.nav_servers)?.setOnClickListener {
            startActivity(Intent(this, VsServersActivity::class.java))
            finish()
        }

        show(VsSession.cached())
        refresh()
    }

    private fun maskedDevice(): String {
        val id = VsSession.deviceId(this)
        if (id.length <= 8) return "—"
        return id.substring(0, 4) + "…" + id.substring(id.length - 4)
    }

    private fun show(info: VsSubscription.Info) {
        val pill = findViewById<TextView>(R.id.tv_vs_acc_pill)
        pill.setText(if (info.active) R.string.vs_subscription_active else R.string.vs_subscription_inactive)
        VsUi.pillStyle(pill, info.active)

        val days = findViewById<TextView>(R.id.tv_vs_acc_days)
        days.text = when {
            !info.active -> getString(R.string.vs_servers_need_subscription)
            info.daysLeft <= 1 -> getString(R.string.vs_day_left)
            else -> getString(R.string.vs_days_left, info.daysLeft)
        }

        val described = VsSubscription.describe(info.plan)
        val expiry = VsSubscription.formatExpiry(info.paidUntil)
        val planLine = findViewById<TextView>(R.id.tv_vs_acc_plan)
        planLine.text = when {
            described.isNotEmpty() && expiry.isNotEmpty() ->
                getString(R.string.vs_plan_expires, described, expiry)
            expiry.isNotEmpty() -> getString(R.string.vs_plan_expires, "", expiry)
            else -> getString(R.string.vs_subscription_inactive)
        }
    }

    /** Re-reads the state from the backend so the card is never stale after a payment. */
    private fun refresh() {
        val deviceId = VsSession.deviceId(this)
        VsApi.background {
            val reg = VsApi.register(deviceId, android.os.Build.MODEL).obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isEmpty()) return@background
            val status = reg?.optString("status").orEmpty()
            val paidUntil = reg?.optString("paid_until").orEmpty()
            VsSession.save(token, status, paidUntil)
            val info = VsSubscription.info(status, paidUntil, VsSession.plan())
            VsApi.ui { show(info) }
        }
    }
}
