package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.handler.MmkvManager
import com.kiktor.v2whitelist.ui.Entitlement

/**
 * Visoraa VPN — the parts the home screen needs.
 *
 * Kept apart from [com.kiktor.v2whitelist.ui.MainActivity] so the working connect logic there is only
 * touched where it must be: this object fills the subscription card, shows the selected server and
 * asks [VsProvisioner] for this device's servers once the subscription is known to be active.
 */
object VsHome {

    /** The selection the home screen has already been reloaded for, so the reload happens once. */
    private var lastSelected = ""

    /** Fills the subscription card on the home screen from the cached snapshot. */
    fun fillCards(activity: Activity, entitled: Boolean) {
        val info = VsSession.cached()
        val active = info.active || entitled

        val state = activity.findViewById<TextView>(R.id.tv_vs_home_state)
        state?.let {
            it.text = activity.getString(
                if (active) R.string.vs_subscription_active else R.string.vs_subscription_inactive
            )
            VsUi.pillStyle(it, active)
        }

        val days = activity.findViewById<TextView>(R.id.tv_vs_home_days)
        days?.let {
            it.text = when {
                !active -> activity.getString(R.string.vs_servers_need_subscription)
                info.daysLeft <= 1 -> activity.getString(R.string.vs_day_left)
                else -> activity.getString(R.string.vs_days_left, info.daysLeft)
            }
            it.setTextColor(ContextCompat.getColor(activity, if (active) R.color.vs_text else R.color.vs_text_dim))
        }

        val plan = activity.findViewById<TextView>(R.id.tv_vs_home_plan)
        plan?.let {
            val described = VsSubscription.describe(info.plan)
            val expiry = VsSubscription.formatExpiry(info.paidUntil)
            it.text = when {
                described.isNotEmpty() && expiry.isNotEmpty() ->
                    activity.getString(R.string.vs_plan_expires, described, expiry)
                expiry.isNotEmpty() -> activity.getString(R.string.vs_plan_expires, "", expiry)
                else -> activity.getString(R.string.vs_subscription_inactive)
            }
        }
    }

    /**
     * Re-reads the subscription from the backend. A purchase made in the Telegram bot must unlock the
     * home screen without a restart, so this re-runs the same gate the screen starts with.
     */
    fun refresh(activity: Activity, onUnlocked: () -> Unit = {}) {
        Entitlement.check(activity) { active, _ ->
            fillCards(activity, active)
            if (!active) return@check
            val token = VsSession.token()
            if (token.isEmpty()) {
                provision(activity)
                onUnlocked()
                return@check
            }
            // the cached snapshot may predate the payment: take the fresh one before showing the plan
            VsApi.background {
                val answer = VsApi.me(token)
                val json = answer.obj()
                val fresh = answer.ok && json != null
                VsApi.ui {
                    if (fresh && json != null) {
                        VsSession.saveStatus(
                            json.optString("status"), json.optString("paid_until"), json.optString("plan"),
                            json.optBoolean("linked") || json.optBoolean("telegram_linked")
                        )
                        fillCards(activity, active)
                    }
                    provision(activity)
                    onUnlocked()
                }
            }
        }
    }

    /** Asks the backend for this device's servers and selects one (only when entitled). */
    fun provision(activity: Activity, onDone: (String) -> Unit = {}) {
        VsProvisioner.provision(activity) { result, _, _ ->
            val server = activity.findViewById<TextView>(R.id.tv_server_name)
            when (result) {
                VsProvisioner.OK -> {
                    showCurrentServer(activity)
                    // The host home screen loaded its server list before these servers existed. Without
                    // this reload the Connect button works off the selection but the list looks empty,
                    // which is what the 2026-12-19 report showed. Reloading once per new selection is
                    // enough, so this cannot loop.
                    val guid = VsProvisioner.selectedGuid().orEmpty()
                    if (guid.isNotEmpty() && guid != lastSelected) {
                        lastSelected = guid
                        (activity as? com.kiktor.v2whitelist.ui.MainActivity)?.recreate()
                    }
                }
                VsProvisioner.NO_SUBSCRIPTION ->
                    server?.text = activity.getString(R.string.vs_servers_need_subscription)
                else -> server?.text = activity.getString(R.string.vs_servers_offline)
            }
            onDone(result)
        }
    }

    /** Shows which server is in use, read from the app's own configuration store. */
    fun showCurrentServer(activity: Activity) {
        val tv = activity.findViewById<TextView>(R.id.tv_server_name) ?: return
        val guid = VsProvisioner.selectedGuid() ?: return
        val profile = MmkvManager.decodeServerConfig(guid) ?: return
        val name = if (profile.remarks.isNotEmpty()) profile.remarks else profile.server.orEmpty()
        if (name.isNotEmpty()) tv.text = name
    }

    fun versionLabel(activity: Activity): String =
        activity.getString(R.string.vs_app_version, BuildConfig.VERSION_NAME)
}
