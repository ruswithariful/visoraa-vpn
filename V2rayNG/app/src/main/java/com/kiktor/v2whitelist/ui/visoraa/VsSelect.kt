package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.kiktor.v2whitelist.R
import com.kiktor.v2whitelist.handler.MmkvManager
import com.kiktor.v2whitelist.handler.NetworkManager
import com.kiktor.v2whitelist.handler.V2RayServiceManager

/**
 * Using the server the user picked — privileged in exactly one place.
 *
 * A tap used to mean "remember this and go back to Home", which left a running tunnel on the previous
 * endpoint: the app printed the new name while every packet still left through the old server. Picking a
 * server now means one thing everywhere in the app:
 *
 *  * no tunnel up — the choice is stored and the next Start uses it (nothing connects on its own);
 *  * tunnel up — that tunnel is stopped, the new configuration is loaded and the service is started on it.
 *
 * The restart is deliberate rather than an in-place swap: it is the shape the owner asked for
 * (disconnect → load the new profile → reconnect), and it is what makes the state observers see the
 * connection drop and come back, which resets the home screen's uptime counter.
 *
 * v0.2.6 — the switch must not go through SmartConnect. That path chooses "send a switch message" or
 * "start the service" from `isRunning()`, and this call runs seconds after a stop: a still-true
 * `isRunning()` sent the switch message into a service that was already going away, so the tapped server
 * never came up and the screen said "Could not switch to … — tap Start to connect" (report 2026-12-22).
 * Start on the tapped guid explicitly, and require the old tunnel to be down first.
 */
object VsSelect {

    /** How long the old tunnel is given to go down, and how long the new one is given to come up. */
    private const val DOWN_MS = 6_000L
    private const val UP_MS = 12_000L
    private const val UP_RETRY_MS = 15_000L

    fun useNow(context: Context, guid: String, name: String, onDone: (Boolean) -> Unit = {}) {
        val app = context.applicationContext
        val known = try {
            MmkvManager.decodeServerConfig(guid) != null
        } catch (t: Throwable) {
            false
        }
        if (!known) {
            toast(app, app.getString(R.string.vs_server_switch_failed, name))
            onDone(false)
            return
        }

        // The state moves on the tap, not when the network answers.
        MmkvManager.setSelectServer(guid)

        if (!V2RayServiceManager.isRunning()) {
            toast(app, app.getString(R.string.vs_server_selected) + ": " + name)
            onDone(true)
            return
        }

        toast(app, app.getString(R.string.vs_server_switching, name))
        Thread {
            var up = false
            try {
                V2RayServiceManager.stopVService(app)
                // Really down before starting the new one — otherwise the start lands on a service that
                // is still tearing down and nothing comes up.
                settled(DOWN_MS) { !V2RayServiceManager.isRunning() }
                if (NetworkManager.hasTunInterface()) {
                    // the same cleanup the Start button does, or a leftover tun device can swallow the
                    // new connection
                    V2RayServiceManager.forceCleanupZombieVpn(app)
                }
                start(app, guid)
                up = settled(UP_MS) { V2RayServiceManager.isRunning() }
                if (!up) {
                    start(app, guid)
                    up = settled(UP_RETRY_MS) { V2RayServiceManager.isRunning() }
                }
            } catch (t: Throwable) {
                up = false
            }
            toast(app, app.getString(
                if (up) R.string.vs_server_connected_now else R.string.vs_server_switch_failed, name
            ))
            onDone(up)
        }.start()
    }

    /** `startVService` touches service/binding state and must run on the main thread. */
    private fun start(context: Context, guid: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                V2RayServiceManager.startVService(context, guid)
            } catch (t: Throwable) {
                // the outcome is read back through isRunning() below; a throw here must not kill the switch
            }
        }
    }

    /** Polls [cond] until it holds or [ms] runs out — a started service takes a moment to report. */
    private fun settled(ms: Long, cond: () -> Boolean): Boolean {
        var waited = 0L
        while (waited < ms) {
            if (cond()) return true
            try {
                Thread.sleep(200)
            } catch (e: InterruptedException) {
                return false
            }
            waited += 200
        }
        return cond()
    }

    private fun toast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                // a toast that cannot be shown is never a reason to fail the switch
            }
        }
    }
}
