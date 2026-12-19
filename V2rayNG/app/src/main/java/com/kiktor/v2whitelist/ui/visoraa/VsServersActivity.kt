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
        findViewById<View>(R.id.btn_vs_auto_server).setOnClickListener {
            Toast.makeText(this, getString(R.string.vs_servers_hint), Toast.LENGTH_SHORT).show()
            load()
        }
        findViewById<View>(R.id.nav_home)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.nav_account)?.setOnClickListener {
            startActivity(Intent(this, VsAccountActivity::class.java))
            finish()
        }

        load()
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

        VsProvisioner.load(this) { result, items ->
            progress.visibility = View.GONE
            val why = getString(R.string.vs_detail_label, VsProvisioner.lastReport())
            status.setOnClickListener { load() }
            when (result) {
                VsProvisioner.OK -> if (items.isEmpty()) {
                    status.text = getString(R.string.vs_servers_empty) + "\n" + why
                } else {
                    status.text = if (items.size > 1) {
                        getString(R.string.vs_servers_count, items.size)
                    } else {
                        getString(R.string.vs_servers_hint)
                    }
                    render(list, items)
                }
                VsProvisioner.NO_SUBSCRIPTION -> {
                    status.visibility = View.GONE
                    needSub.visibility = View.VISIBLE
                }
                VsProvisioner.NO_SERVERS -> status.text = getString(R.string.vs_servers_empty) + "\n" + why
                else -> status.text = getString(R.string.vs_servers_offline) + "\n" + why
            }
        }
    }

    private fun render(container: LinearLayout, items: List<Pair<VsLink.Node, String>>) {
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

    private fun choose(node: VsLink.Node, guid: String) {
        MmkvManager.setSelectServer(guid)
        val remarks = MmkvManager.decodeServerConfig(guid)?.remarks.orEmpty()
        // name it in the app's language, like the list above does
        val name = VsProvisioner.placeLabel(this, guid)
            ?: if (remarks.isNotEmpty()) remarks else node.endpoint
        Toast.makeText(this, getString(R.string.vs_server_selected) + ": " + name, Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
