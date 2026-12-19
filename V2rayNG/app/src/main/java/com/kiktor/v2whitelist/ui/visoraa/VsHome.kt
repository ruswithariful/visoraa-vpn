package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.view.View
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
                if (active) R.string.vs_subscription_active else R.string.vs_servers_need_subscription
            )
            VsUi.pillStyle(it, active)
        }

        val days = activity.findViewById<TextView>(R.id.tv_vs_home_days)
        days?.let {
            it.text = when {
                // "Subscription required / Choose a plan" on the card while nothing is paid (report VV-5)
                !active -> activity.getString(R.string.vs_go_to_plans)
                info.daysLeft <= 1 -> activity.getString(R.string.vs_day_left)
                else -> activity.getString(R.string.vs_days_left, info.daysLeft)
            }
            it.setTextColor(ContextCompat.getColor(activity, if (active) R.color.vs_text else R.color.vs_text_dim))
        }

        bindChrome(activity, active)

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
     * The home screen's own chrome (report VV-3): the language switcher on top, the payment option
     * while no subscription is active, and the notice that explains why Telegram has to be reached
     * through a VPN from a Russian network. The QR/scan buttons of the host screen stay right below it.
     */
    private fun bindChrome(activity: Activity, active: Boolean) {
        for ((viewId, tag) in listOf(
            R.id.btn_vs_home_lang_en to VsLocale.EN,
            R.id.btn_vs_home_lang_ru to VsLocale.RU,
            R.id.btn_vs_home_lang_de to VsLocale.DE
        )) {
            activity.findViewById<TextView>(viewId)?.let { view ->
                val current = VsLocale.current()
                val on = current == tag || (current.isEmpty() && tag == VsLocale.EN)
                view.setTextColor(ContextCompat.getColor(activity, if (on) R.color.vs_cyan else R.color.vs_text_dim))
                view.alpha = if (on) 1f else 0.7f
                view.setOnClickListener {
                    if (VsLocale.current() == tag) return@setOnClickListener
                    // Report VV-8: the choice lands in memory (instant — no store, no network) and the
                    // screen is rebuilt so every string on it comes from the new locale. Nothing is
                    // re-fetched: the subscription and the server list are already loaded.
                    VsLocale.set(activity, tag)
                    for ((id, t) in listOf(
                        R.id.btn_vs_home_lang_en to VsLocale.EN,
                        R.id.btn_vs_home_lang_ru to VsLocale.RU,
                        R.id.btn_vs_home_lang_de to VsLocale.DE
                    )) {
                        activity.findViewById<TextView>(id)?.let { pill ->
                            val on = t == tag
                            pill.setTextColor(ContextCompat.getColor(
                                activity, if (on) R.color.vs_cyan else R.color.vs_text_dim
                            ))
                            pill.alpha = if (on) 1f else 0.7f
                        }
                    }
                    activity.recreate()
                }
            }
        }
        val activate = activity.findViewById<View>(R.id.btn_vs_home_activate)
        activate?.visibility = if (active) View.GONE else View.VISIBLE
        activate?.setOnClickListener { VsPurchase.start(activity) }
        activity.findViewById<View>(R.id.tv_vs_home_notice)?.visibility =
            if (active) View.GONE else View.VISIBLE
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
        // the stored profile name is the English one it was imported with; show it in the app's
        // language while we still know which node it is
        val name = VsProvisioner.placeLabel(activity, guid)
            ?: if (profile.remarks.isNotEmpty()) profile.remarks else profile.server.orEmpty()
        if (name.isNotEmpty()) tv.text = name
    }

    fun versionLabel(activity: Activity): String =
        activity.getString(R.string.vs_app_version, BuildConfig.VERSION_NAME)
}
