package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.handler.MmkvManager

/**
 * Visoraa VPN — the parts the home screen needs.
 *
 * Kept apart from [com.kiktor.v2whitelist.ui.MainActivity] so the working connect logic there is only
 * touched where it must be: this object fills the subscription card, shows the selected server and
 * asks [VsProvisioner] for this device's servers once the subscription is known to be active.
 */
object VsHome {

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

    /** Asks the backend for this device's servers and selects one (only when entitled). */
    fun provision(activity: Activity, onDone: (String) -> Unit = {}) {
        VsProvisioner.provision(activity) { result, _, _ ->
            val server = activity.findViewById<TextView>(R.id.tv_server_name)
            when (result) {
                VsProvisioner.OK -> showCurrentServer(activity)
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
