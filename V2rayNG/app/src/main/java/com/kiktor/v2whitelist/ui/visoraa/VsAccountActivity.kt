package com.kiktor.v2whitelist.ui.visoraa

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.Entitlement
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — account and subscription management.
 *
 * Shows the subscription state the backend gave us (plan, days left, expiry) plus the ways to pay,
 * get support and read the policies. The device is identified by a masked id only.
 *
 * Report VV-12b: this screen and Home paint from the same shared state ([VsSubState]) and this screen
 * reads the stored snapshot before its network call — which is why it was already right when Home was
 * not. Home now does the same, and neither can drift from the other because there is one state.
 */
class VsAccountActivity : BaseActivity() {

    private companion object {
        /** This screen's registration on the shared subscription state. */
        const val OWNER = "vs_account"
    }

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
        // The FULL id, never truncated, plus a copy button: support and the admin panel find a device by
        // this exact value, and reading it off a masked label used to be impossible (trial brief, item B5).
        findViewById<TextView>(R.id.tv_vs_acc_device).text =
            getString(R.string.vs_device_id) + ": " + VsSession.deviceId(this).ifEmpty { "—" }
        findViewById<View>(R.id.btn_vs_acc_copy).setOnClickListener { copyDeviceId() }

        findViewById<View>(R.id.nav_home)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.nav_servers)?.setOnClickListener {
            startActivity(Intent(this, VsServersActivity::class.java))
            finish()
        }

        val promoInput = findViewById<EditText>(R.id.et_vs_promo)
        val promoResult = findViewById<TextView>(R.id.tv_vs_promo_result)
        val redeemInput = {
            redeem(promoInput.text?.toString().orEmpty(), promoResult)
            true
        }
        findViewById<View>(R.id.btn_vs_promo).setOnClickListener { redeemInput() }
        promoInput.setOnEditorActionListener { _, _, _ -> redeemInput() }

        VsSubState.observe(OWNER) { show(it) }
        VsSubState.foldCached(VsSession.hydrate(this))
        show(VsSubState.current())
        refresh()
    }

    override fun onDestroy() {
        VsSubState.release(OWNER)
        super.onDestroy()
    }

    /** Copies the FULL device id to the clipboard and says so. */
    private fun copyDeviceId() {
        val id = VsSession.deviceId(this)
        if (id.isEmpty()) return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("device_id", id))
        Toast.makeText(this, getString(R.string.vs_device_copied), Toast.LENGTH_SHORT).show()
    }

    private fun show(info: VsSubscription.Info) {
        val pill = findViewById<TextView>(R.id.tv_vs_acc_pill)
        pill.setText(
            when {
                // an unknown state is not a missing one: say nothing rather than "no subscription"
                info.loading -> R.string.vs_subscription_checking
                info.active && info.trial -> R.string.vs_state_free_trial
                info.active && info.promo -> R.string.vs_state_promo
                info.active -> R.string.vs_subscription_active
                else -> R.string.vs_subscription_inactive
            }
        )
        VsUi.pillStyle(pill, info.active)

        val days = findViewById<TextView>(R.id.tv_vs_acc_days)
        days.text = when {
            info.loading -> ""
            !info.active -> getString(R.string.vs_servers_need_subscription)
            info.daysLeft <= 1 -> getString(R.string.vs_day_left)
            else -> getString(R.string.vs_days_left, info.daysLeft)
        }

        val described = VsSubscription.describe(info.plan)
        val expiry = VsSubscription.formatExpiry(info.paidUntil)
        val planLine = findViewById<TextView>(R.id.tv_vs_acc_plan)
        planLine.text = when {
            info.loading -> ""
            described.isNotEmpty() && expiry.isNotEmpty() ->
                getString(R.string.vs_plan_expires, described, expiry)
            expiry.isNotEmpty() -> getString(R.string.vs_plan_expires, "", expiry)
            else -> getString(R.string.vs_subscription_inactive)
        }
    }

    /**
     * Redeems a friend code (owner's rule 2).
     *
     * The code is normalised here, on the device — trimmed and lower-cased — so "kuban", "KUBAN" and
     * "kUbAn" are the same code, and an obviously wrong one costs no request. The server is still the
     * authority on "once per device" and on the global limit, and its answer is folded straight into
     * the shared state, so Home shows the new 30 days without another round trip.
     */
    private fun redeem(raw: String, result: TextView): Boolean {
        val code = VsPromo.normalize(raw)
        if (!VsPromo.isKuban(code)) {
            showPromo(VsPromo.Result.INVALID, result, "")
            return true
        }
        val token = VsSession.token()
        if (token.isEmpty()) {
            showPromo(VsPromo.Result.ERROR, result, "")
            return true
        }
        val button = findViewById<View>(R.id.btn_vs_promo)
        button.isEnabled = false
        result.text = ""
        VsApi.background {
            val answer = VsApi.promo(token, code)
            val obj = answer.obj()
            val outcome = VsPromo.classify(
                answer.code,
                obj?.optBoolean("ok") == true,
                obj?.optString("error").orEmpty()
            )
            val status = VsJson.str(obj, "status")
            val paidUntil = VsJson.str(obj, "paid_until")
            val kind = VsJson.str(obj, "kind")
            val trialUntil = VsJson.str(obj, "trial_ends_at")
            VsApi.ui {
                button.isEnabled = true
                if (outcome == VsPromo.Result.OK && status.isNotEmpty()) {
                    VsSession.saveStatus(status, paidUntil, VsSession.plan(), null, kind, trialUntil)
                    VsSubState.foldServer(answer.code, status, paidUntil, VsSession.plan(), kind, trialUntil)
                }
                showPromo(outcome, result, VsSubscription.formatExpiry(paidUntil))
            }
        }
        return true
    }

    private fun showPromo(outcome: VsPromo.Result, view: TextView, until: String) {
        // one mapping, in VsPromo, so the screen and the tested rules cannot drift apart
        view.text = if (outcome == VsPromo.Result.OK) {
            getString(VsPromo.messageRes(outcome), until)
        } else {
            getString(VsPromo.messageRes(outcome))
        }
    }

    /**
     * Re-reads the state through the same gate Home uses: it stores the fresh snapshot and folds it
     * into the shared state, which repaints this screen through the observer above.
     */
    private fun refresh() {
        Entitlement.check(this) { _, _ -> }
    }
}
