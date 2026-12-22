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

    /** Who owns the home screen's registration on the shared subscription state. */
    private const val OWNER = "vs_home"

    /**
     * Report VV-12b — the first paint, and the reason the card used to be wrong on every restart.
     *
     * The card's layout default is the unpaid text and the only thing that corrected it was the
     * asynchronous answer from [Entitlement], so a paying device showed "No active subscription" until
     * the network call returned (up to the 15 s timeout) and then flipped on its own. This reads the
     * snapshot stored on the device synchronously, with no network call, and paints it straight away.
     */
    fun hydrate(activity: Activity) {
        VsSubState.foldCached(VsSession.hydrate(activity))
        fillCards(activity, Entitlement.entitled)
    }

    /** Stops repainting a home screen that is going away. */
    fun release() = VsSubState.release(OWNER)

    /**
     * Fills the subscription card from the one shared state ([VsSubState]) — the same source the
     * Account tab paints from, so the two screens cannot disagree — and keeps repainting it whenever
     * that state changes.
     */
    fun fillCards(activity: Activity, entitled: Boolean) {
        VsSubState.observe(OWNER) { fillCards(activity, Entitlement.entitled) }
        val info = VsSubState.current()
        val active = info.active || entitled

        val state = activity.findViewById<TextView>(R.id.tv_vs_home_state)
        state?.let {
            it.text = activity.getString(
                when {
                    // never the unpaid line while the state is still unknown (report VV-12b)
                    info.loading -> R.string.vs_subscription_checking
                    active && info.trial -> R.string.vs_state_free_trial
                    active && info.promo -> R.string.vs_state_promo
                    active -> R.string.vs_subscription_active
                    else -> R.string.vs_servers_need_subscription
                }
            )
            VsUi.pillStyle(it, active)
        }

        val days = activity.findViewById<TextView>(R.id.tv_vs_home_days)
        days?.let {
            it.text = when {
                // an unknown state says nothing at all: it must not claim the subscription is missing
                info.loading -> ""
                // "Subscription required / Choose a plan" on the card while nothing is paid (report VV-5)
                !active -> activity.getString(R.string.vs_go_to_plans)
                info.daysLeft <= 1 -> activity.getString(R.string.vs_day_left)
                else -> activity.getString(R.string.vs_days_left, info.daysLeft)
            }
            it.setTextColor(ContextCompat.getColor(activity, if (active) R.color.vs_text else R.color.vs_text_dim))
        }

        bindChrome(activity, active)

        // The card names the server in use, so every repaint of the card refreshes that name too: it used
        // to be written only while provisioning, which left the previous server's name on screen after a
        // switch (report v0.2.4).
        showCurrentServer(activity)

        val plan = activity.findViewById<TextView>(R.id.tv_vs_home_plan)
        plan?.let {
            val described = VsSubscription.describe(info.plan)
            val expiry = VsSubscription.formatExpiry(info.paidUntil)
            it.text = when {
                info.loading -> ""
                // The value the following branches print is the same date an expired period carries, so
                // the upsell has to be asked for FIRST or nothing would ever reach it. Only the trial's
                // own end gets the "Trial ended" wording — the source survives in the snapshot after the
                // period runs out — while an expired paid plan keeps the neutral line (owner's rule 3).
                !active && info.state == VsSubscription.STATE_EXPIRED && info.kind == VsSubscription.KIND_TRIAL ->
                    activity.getString(R.string.vs_upsell_trial_ended)
                !active -> activity.getString(R.string.vs_upsell_continue)
                described.isNotEmpty() && expiry.isNotEmpty() ->
                    activity.getString(R.string.vs_plan_expires, described, expiry)
                expiry.isNotEmpty() -> activity.getString(R.string.vs_plan_expires, "", expiry)
                else -> activity.getString(R.string.vs_upsell_continue)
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
        // report VV-12b: whatever this device already knows is painted before the answer arrives
        VsSubState.foldCached(VsSession.hydrate(activity))
        fillCards(activity, Entitlement.entitled)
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
                        // VsJson: a JSON null comes back from optString() as the literal "null", which
                        // used to be read as a date and hid a running trial (bug of 2026-12-22).
                        val status = VsJson.str(json, "status")
                        val paidUntil = VsJson.str(json, "paid_until")
                        val trialUntil = VsJson.str(json, "trial_ends_at")
                        val kind = VsJson.str(json, "kind")
                        val plan = VsJson.str(json, "plan")
                        VsSession.saveStatus(
                            status, paidUntil, plan,
                            json.optBoolean("linked") || json.optBoolean("telegram_linked"), kind, trialUntil
                        )
                        VsSubState.foldServer(200, status, paidUntil, plan, kind, trialUntil)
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
