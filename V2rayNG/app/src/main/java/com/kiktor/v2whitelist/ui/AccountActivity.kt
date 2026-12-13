package com.kiktor.v2whitelist.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.kiktor.v2whitelist.R

/**
 * Visoraa VPN — Account screen.
 *
 * Sign-in runs through Telegram: the button opens @VisoraaVPNbot, which hands the app a token.
 * The in-app handshake replaces the plain link once the bot flow is finished; until then the
 * screen states honestly what it does.
 */
class AccountActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentViewWithToolbar(R.layout.activity_account, showHomeAsUp = true, title = getString(R.string.nav_account))

        findViewById<Button>(R.id.btn_telegram_signin).setOnClickListener {
            startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://t.me/VisoraaVPNbot")
                )
            )
        }
        findViewById<TextView>(R.id.tv_account_status).text = getString(R.string.account_status_signed_out)
    }
}
