package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity

/**
 * Visoraa VPN — subscription & pricing.
 *
 * The two approved plans, both buyable as a first purchase and shown side by side. Nothing here
 * renews automatically and no plan is described as following another one. Payments are not enabled
 * yet, so the screen reserves the order with the operator and says so instead of asking for money.
 */
class VsPlansActivity : BaseActivity() {

    companion object {
        /** Optional explanation of why the user was sent here (the entitlement gate). */
        const val EXTRA_STATUS = "vs_status"
    }

    private var selected: String = VsPlans.CODE_WEEK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_plans)

        intent?.getStringExtra(EXTRA_STATUS)?.takeIf { it.isNotEmpty() }?.let { setStatus(it) }

        findViewById<View>(R.id.card_vs_plan_week).setOnClickListener {
            selected = VsPlans.CODE_WEEK
            render()
        }
        findViewById<View>(R.id.card_vs_plan_month).setOnClickListener {
            selected = VsPlans.CODE_MONTH
            render()
        }
        findViewById<Button>(R.id.btn_vs_pay).setOnClickListener { createOrder() }
        findViewById<View>(R.id.btn_vs_payment_status).setOnClickListener {
            startActivity(Intent(this, VsPaymentStatusActivity::class.java))
        }
        findViewById<View>(R.id.btn_vs_plans_close).setOnClickListener {
            startActivity(Intent(this, VsSettingsActivity::class.java))
        }

        // The 30-day plan is a plan of its own: a previous purchase never preselects it as a renewal.
        render()
    }

    private fun render() {
        val weekSelected = selected == VsPlans.CODE_WEEK
        findViewById<View>(R.id.card_vs_plan_week).setBackgroundResource(
            if (weekSelected) R.drawable.vs_card_accent else R.drawable.vs_card
        )
        findViewById<View>(R.id.card_vs_plan_month).setBackgroundResource(
            if (weekSelected) R.drawable.vs_card else R.drawable.vs_card_accent
        )
        val weekBadge = findViewById<TextView>(R.id.tv_vs_week_badge)
        val monthBadge = findViewById<TextView>(R.id.tv_vs_month_badge)
        weekBadge.setText(if (weekSelected) R.string.vs_plan_selected else R.string.vs_plan_select)
        monthBadge.setText(if (weekSelected) R.string.vs_plan_select else R.string.vs_plan_selected)
        weekBadge.setBackgroundResource(if (weekSelected) R.drawable.vs_pill_success else R.drawable.vs_pill)
        monthBadge.setBackgroundResource(if (weekSelected) R.drawable.vs_pill else R.drawable.vs_pill_success)
    }

    private fun setStatus(text: String) {
        findViewById<TextView>(R.id.tv_vs_plan_status).text = text
    }

    /** Reserves the order on our API. No money is collected while payments are disabled. */
    private fun createOrder() {
        setStatus(getString(R.string.vs_order_sending))
        val plan = selected
        val deviceId = VsSession.deviceId(this)
        VsApi.background {
            val reg = VsApi.register(deviceId, android.os.Build.MODEL).obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isEmpty()) {
                VsApi.ui { setStatus(getString(R.string.vs_error_offline)) }
                return@background
            }
            VsSession.save(token, reg?.optString("status").orEmpty(), reg?.optString("paid_until").orEmpty())
            val answer = VsApi.order(token, plan)
            val json = answer.obj()
            val ref = json?.optString("order_ref").orEmpty()
            val amount = json?.optDouble("amount", 0.0) ?: 0.0
            VsApi.ui {
                if (ref.isEmpty()) {
                    setStatus(getString(R.string.vs_order_failed))
                    return@ui
                }
                VsSession.saveStatus(VsSession.status(), VsSession.paidUntil(), plan)
                val header = getString(R.string.vs_order_created, ref, VsSubscription.describe(plan))
                val money = getString(R.string.vs_order_amount, String.format("%.2f", amount))
                val unavailable = getString(R.string.vs_payment_unavailable_body)
                setStatus(header + "\n" + money + "\n" + unavailable)
                startActivity(
                    Intent(this, VsPaymentStatusActivity::class.java)
                        .putExtra(VsPaymentStatusActivity.EXTRA_ORDER, ref)
                )
            }
        }
    }
}
