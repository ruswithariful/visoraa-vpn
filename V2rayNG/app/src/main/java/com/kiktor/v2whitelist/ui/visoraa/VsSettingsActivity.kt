package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.MainActivity

/**
 * Visoraa VPN — settings, privacy and support.
 *
 * Report VV-3 (2026-12-19) asked for the "Connection settings" and "Diagnostics" rows to be removed
 * completely, so this screen now only carries support, the policies and the version — the language
 * switcher is on the home screen, and the QR/scan route to a self-hosted server stays on home too.
 */
class VsSettingsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_settings)
        VsUi.bindNav(this, VsUi.TAB_ACCOUNT)

        findViewById<View>(R.id.row_vs_set_support).setOnClickListener { VsSupport.open(this) }
        findViewById<View>(R.id.row_vs_set_telegram).setOnClickListener {
            VsUi.openUrl(this, VsSupport.TELEGRAM_SUPPORT)
        }
        findViewById<View>(R.id.row_vs_set_privacy).setOnClickListener {
            VsUi.openUrl(this, VsApi.BASE + "/privacy/")
        }
        findViewById<View>(R.id.row_vs_set_terms).setOnClickListener {
            VsUi.openUrl(this, VsApi.BASE + "/terms/")
        }
        findViewById<TextView>(R.id.tv_vs_set_version).text = VsHome.versionLabel(this)

        findViewById<View>(R.id.nav_home)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.nav_servers)?.setOnClickListener {
            startActivity(Intent(this, VsServersActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.nav_account)?.setOnClickListener {
            startActivity(Intent(this, VsAccountActivity::class.java))
            finish()
        }
    }
}
