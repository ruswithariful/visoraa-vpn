package com.kiktor.v2whitelist.ui.visoraa

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.ui.BaseActivity
import com.kiktor.v2whitelist.ui.GeekModeActivity
import com.kiktor.v2whitelist.ui.MainActivity
import com.kiktor.v2whitelist.ui.SettingsActivity

/**
 * Visoraa VPN — settings, privacy and support.
 *
 * Reuses the app's existing connection settings and diagnostics screens instead of replacing them;
 * everything else (support, policies, version) is one tap from here.
 */
class VsSettingsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_vs_settings)
        VsUi.bindNav(this, VsUi.TAB_ACCOUNT)

        findViewById<View>(R.id.row_vs_set_connection).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.row_vs_set_diagnostics).setOnClickListener {
            startActivity(Intent(this, GeekModeActivity::class.java))
        }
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
