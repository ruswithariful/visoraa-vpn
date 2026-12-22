package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.handler.MmkvManager
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — server list and selection.
 *
 * Before a subscription the screen says a subscription is required instead of showing an empty list.
 * After activation the list is the one our backend issued for THIS device; a server is chosen
 * automatically and can be switched by hand. Nothing is pasted by the user and no credential is
 * stored in the app package.
 */
class VsServersActivity : BaseActivity() {

    private var refreshing = false
    private val timeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_servers)
        VsUi.bindNav(this, VsUi.TAB_SERVERS)

        findViewById<View>(R.id.btn_vs_servers_settings).setOnClickListener {
            startActivity(Intent(this, VsSettingsActivity::class.java))
        }
        findViewById<View>(R.id.btn_vs_go_plans).setOnClickListener {
            startActivity(Intent(this, VsPlansActivity::class.java))
        }
        // Report VV-10: pick from the list we already have — this has to work with the tunnel up, so it
        // deliberately does not touch the network.
        findViewById<View>(R.id.btn_vs_auto_server).setOnClickListener {
            // this device's own default endpoint, derived from its id (owner's rule 4)
            val pick = VsProvisioner.autoSelect(this)
            if (pick == null) {
                Toast.makeText(this, getString(R.string.vs_servers_load_failed), Toast.LENGTH_SHORT).show()
                load()
            } else {
                val name = VsLocale.placeName(this, pick.countryCode, pick.country, pick.city)
                Toast.makeText(this, getString(R.string.vs_servers_auto_picked, name), Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }
        findViewById<View>(R.id.nav_home)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.btn_vs_servers_retry)?.setOnClickListener { load() }
        findViewById<View>(R.id.nav_account)?.setOnClickListener {
            startActivity(Intent(this, VsAccountActivity::class.java))
            finish()
        }

        // Report VV-10: draw whatever we already have before asking the network for anything.
        if (VsProvisioner.cachedItems().isNotEmpty()) {
            showCached(first = true)
            refresh()
        } else {
            load()
        }
    }

    /** The stored list, instantly — no spinner, no request. */
    private fun showCached(first: Boolean) {
        findViewById<ProgressBar>(R.id.pb_vs_servers).visibility = View.GONE
        findViewById<View>(R.id.btn_vs_servers_retry)?.visibility = View.GONE
        findViewById<View>(R.id.card_vs_need_sub)?.visibility = View.GONE
        val status = findViewById<TextView>(R.id.tv_vs_servers_status)
        status.visibility = View.VISIBLE
        status.text = getString(if (first) R.string.vs_servers_cached else R.string.vs_servers_stale)
        val list = findViewById<LinearLayout>(R.id.ll_vs_server_list)
        list.removeAllViews()
        render(list, VsProvisioner.cachedItems())
    }

    /**
     * A silent background refresh: the list stays on screen and a failure keeps the stored copy — which is the
     * whole point, because while the tunnel is up this request often does not get through.
     */
    private fun refresh() {
        refreshing = true
        VsProvisioner.load(this) { result, items ->
            refreshing = false
            when (result) {
                VsProvisioner.OK -> if (items.isNotEmpty()) {
                    val status = findViewById<TextView>(R.id.tv_vs_servers_status)
                    status.visibility = View.VISIBLE
                    status.text = if (items.size > 1) {
                        getString(R.string.vs_servers_count, items.size)
                    } else {
                        getString(R.string.vs_servers_hint)
                    }
                    val list = findViewById<LinearLayout>(R.id.ll_vs_server_list)
                    list.removeAllViews()
                    render(list, items)
                }
                VsProvisioner.NO_SUBSCRIPTION -> {
                    findViewById<View>(R.id.card_vs_need_sub)?.visibility = View.VISIBLE
                    findViewById<TextView>(R.id.tv_vs_servers_status)?.visibility = View.GONE
                }
                else -> {
                    val status = findViewById<TextView>(R.id.tv_vs_servers_status)
                    status.visibility = View.VISIBLE
                    status.text = getString(R.string.vs_servers_stale)
                }
            }
        }
    }

    private fun load() {
        val status = findViewById<TextView>(R.id.tv_vs_servers_status)
        val progress = findViewById<ProgressBar>(R.id.pb_vs_servers)
        val list = findViewById<LinearLayout>(R.id.ll_vs_server_list)
        val needSub = findViewById<View>(R.id.card_vs_need_sub)

        status.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        status.text = getString(R.string.vs_servers_loading)
        list.removeAllViews()
        needSub.visibility = View.GONE

        // A spinner that never ends is exactly what the owner saw: give up after 12 s and offer the retry.
        refreshing = true
        timeoutHandler.removeCallbacksAndMessages(null)
        timeoutHandler.postDelayed({
            if (refreshing) {
                refreshing = false
                showFailure(getString(R.string.vs_servers_offline))
            }
        }, 12_000L)

        VsProvisioner.load(this) { result, items ->
            refreshing = false
            timeoutHandler.removeCallbacksAndMessages(null)
            val why = getString(R.string.vs_detail_label, VsProvisioner.lastReport())
            status.setOnClickListener { load() }
            when (result) {
                VsProvisioner.OK -> if (items.isEmpty()) {
                    showFailure(getString(R.string.vs_servers_empty))
                } else {
                    status.text = if (items.size > 1) {
                        getString(R.string.vs_servers_count, items.size)
                    } else {
                        getString(R.string.vs_servers_hint)
                    }
                    progress.visibility = View.GONE
                    list.removeAllViews()
                    render(list, items)
                }
                VsProvisioner.NO_SUBSCRIPTION -> {
                    progress.visibility = View.GONE
                    status.visibility = View.GONE
                    needSub.visibility = View.VISIBLE
                }
                else -> showFailure(why)
            }
        }
    }

    /** Nothing cached and the fetch did not land: say so and offer the retry instead of spinning. */
    private fun showFailure(detail: String) {
        timeoutHandler.removeCallbacksAndMessages(null)
        findViewById<ProgressBar>(R.id.pb_vs_servers).visibility = View.GONE
        val status = findViewById<TextView>(R.id.tv_vs_servers_status)
        status.visibility = View.VISIBLE
        status.text = if (detail.isBlank()) {
            getString(R.string.vs_servers_load_failed)
        } else {
            getString(R.string.vs_servers_load_failed) + "\n" + detail
        }
        findViewById<View>(R.id.btn_vs_servers_retry)?.visibility = View.VISIBLE
    }

    private fun render(container: LinearLayout, items: List<Pair<VsLink.Node, String>>) {
        // a previous failure may have left the retry on screen; a drawn list means we are fine
        findViewById<View>(R.id.btn_vs_servers_retry)?.visibility = View.GONE
        val selected = VsProvisioner.selectedGuid()
        val inflater = LayoutInflater.from(this)
        // The backend sends the list grouped by country; print a header whenever the group changes so
        // a country with 2-4 servers reads as one block instead of a flat wall of rows.
        var lastGroup = ""
        for ((node, guid) in items) {
            val group = VsLocale.countryName(this, node.countryCode, node.group)
            if (group != lastGroup) {
                lastGroup = group
                addGroupHeader(container, group, items.count { it.first.group == node.group })
            }
            val row = inflater.inflate(R.layout.item_vs_server, container, false)
            val isCurrent = guid == selected
            // one row per country: the country is the title, the endpoint the detail
            row.findViewById<TextView>(R.id.tv_vs_server_name).text =
                VsLocale.placeName(this, node.countryCode, node.country, node.city)
            row.findViewById<TextView>(R.id.tv_vs_server_host).text =
                if (node.shared) node.endpoint + " • " + getString(R.string.vs_server_shared)
                else node.endpoint
            val state = row.findViewById<TextView>(R.id.tv_vs_server_state)
            state.setText(if (isCurrent) R.string.vs_server_selected else R.string.vs_server_tap)
            VsUi.pillStyle(state, isCurrent)
            row.setOnClickListener { choose(node, guid) }
            container.addView(row)
        }
    }

    private fun addGroupHeader(container: LinearLayout, country: String, count: Int) {
        if (country.isEmpty()) return
        val tv = TextView(this)
        tv.text = getString(
            R.string.vs_servers_group, country.uppercase(),
            resources.getQuantityString(R.plurals.vs_servers_group_count, count, count)
        )
        tv.setTextColor(ContextCompat.getColor(this, R.color.vs_text_dim))
        tv.setTypeface(Typeface.DEFAULT_BOLD)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        tv.letterSpacing = 0.08f
        tv.setPadding(dp(4), dp(16), dp(4), dp(6))
        container.addView(tv)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /**
     * A tap means "use this server now" — not "remember it and hope". With a tunnel up, VsSelect takes it
     * down and brings it back on the new configuration; with the tunnel down it only stores the target.
     * The row's own label is the name the user just read, so the status lines match what they tapped.
     */
    private fun choose(node: VsLink.Node, guid: String) {
        val name = VsLocale.placeName(this, node.countryCode, node.country, node.city)
        VsSelect.useNow(this, guid, name)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
