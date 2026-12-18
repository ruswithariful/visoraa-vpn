package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.kiktor.v2whitelist.R

/** Small shared UI helpers for the Visoraa screens (bottom navigation, pills, links). */
object VsUi {

    const val TAB_HOME = "home"
    const val TAB_SERVERS = "servers"
    const val TAB_ACCOUNT = "account"

    /** Tints the active bottom-navigation tab blue and leaves the others dim. */
    fun bindNav(activity: Activity, active: String) {
        paint(activity, R.id.nav_home, R.id.iv_nav_home, R.id.tv_nav_home, active == TAB_HOME)
        paint(activity, R.id.nav_servers, R.id.iv_nav_servers, R.id.tv_nav_servers, active == TAB_SERVERS)
        paint(activity, R.id.nav_account, R.id.iv_nav_account, R.id.tv_nav_account, active == TAB_ACCOUNT)
    }

    private fun paint(activity: Activity, tabId: Int, iconId: Int, labelId: Int, active: Boolean) {
        val colour = ContextCompat.getColor(activity, if (active) R.color.vs_primary else R.color.vs_text_dim)
        activity.findViewById<ImageView>(iconId)?.let {
            it.setColorFilter(colour)
            it.alpha = if (active) 1f else 0.75f
        }
        activity.findViewById<TextView>(labelId)?.setTextColor(colour)
        activity.findViewById<View>(tabId)?.isSelected = active
    }

    /** Green pill for an active subscription, red one when it is missing or expired. */
    fun pillStyle(view: TextView?, positive: Boolean) {
        if (view == null) return
        view.setBackgroundResource(if (positive) R.drawable.vs_pill_success else R.drawable.vs_pill_danger)
        view.setTextColor(ContextCompat.getColor(view.context, if (positive) R.color.vs_success else R.color.vs_danger))
    }

    fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (ignored: Exception) {
            // no browser installed — the screen shows the address as text instead
        }
    }

    /** Sends the user to the plans screen, carrying the reason they are being asked to choose. */
    fun openPlans(activity: Activity, status: String) {
        val intent = Intent(activity, VsPlansActivity::class.java)
        if (status.isNotEmpty()) intent.putExtra(VsPlansActivity.EXTRA_STATUS, status)
        activity.startActivity(intent)
    }
}
