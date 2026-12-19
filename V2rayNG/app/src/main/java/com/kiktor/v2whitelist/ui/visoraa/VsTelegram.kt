package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.content.Intent
import android.net.Uri
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Visoraa VPN — reaching Telegram from a network that may block it.
 *
 * A Russian mobile network can drop Telegram entirely (DNS, IPs or the app itself), and then a
 * "Sign in with Telegram" tap looks like a broken button. Nothing here throws: the caller asks
 * [reachable] and [open], and shows the blocked-network instructions when both answers are bad.
 */
object VsTelegram {

    /** The payment bot this build talks to. */
    const val BOT = "VisoraaVPNbot"

    /** Telegram data-centre addresses, so a blocked DNS cannot fake a reachable network. */
    private val PROBES = listOf("149.154.167.51" to 443, "91.108.56.130" to 443, "149.154.175.50" to 443)

    private const val PROBE_TIMEOUT_MS = 3000

    /** Deep link into the bot, carrying the device's link code. */
    fun botUrl(start: String): String {
        val base = "tg://resolve?domain=$BOT"
        return if (start.isEmpty()) base else "$base&start=$start"
    }

    /** Browser fallback (t.me) for a phone without the Telegram app. */
    fun webUrl(start: String): String {
        val base = "https://t.me/$BOT"
        return if (start.isEmpty()) base else "$base?start=$start"
    }

    /**
     * True when at least one Telegram address accepts a TCP connection. A blocked network usually
     * fails all of them within the timeout, which is the signal the first screen reacts to.
     * Runs on a worker thread (the caller already is one).
     */
    fun reachable(): Boolean {
        for ((host, port) in PROBES) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), PROBE_TIMEOUT_MS)
                }
                return true
            } catch (ignored: Throwable) {
                // try the next address
            }
        }
        return false
    }

    /**
     * Opens Telegram for [start]; falls back to the https link and reports what happened:
     * "app", "web" or "none". Must be called on the main thread.
     */
    fun open(activity: Activity, start: String): String {
        try {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(botUrl(start)))
            appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(appIntent)
            return "app"
        } catch (ignored: Throwable) {
            // no Telegram app, or the scheme is not allowed — try the browser
        }
        try {
            VsUi.openUrl(activity, webUrl(start))
            return "web"
        } catch (ignored: Throwable) {
            return "none"
        }
    }
}
