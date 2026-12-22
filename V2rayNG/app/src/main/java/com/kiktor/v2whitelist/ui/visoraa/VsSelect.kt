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
 * A tap means "use this server now", and it means it in every state:
 *
 *  * tunnel down — the choice is stored and the tunnel is brought up on it immediately, with no second
 *    tap on Start (owner's rule, 2026-12-22). The selection is never rolled back to the previous server:
 *    if the start fails the new server stays selected and the screen says to tap Start;
 *  * tunnel up — that tunnel is stopped, a leftover tun device is cleared, and the service is started on
 *    the new configuration.
 *
 * The restart is deliberate rather than an in-place swap: it is the shape the owner asked for
 * (disconnect → load the new profile → reconnect), and it makes the state observers see the drop and
 * the come-back, which resets the home screen's uptime counter.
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

        // The state moves on the tap, not when the network answers — the badge and the Home header must
        // already name this server while the tunnel is still coming up.
        MmkvManager.setSelectServer(guid)
        val wasUp = V2RayServiceManager.isRunning()
        toast(app, app.getString(R.string.vs_server_switching, name))
        Thread {
            var up = false
            try {
                if (wasUp) {
                    V2RayServiceManager.stopVService(app)
                    // Really down before starting the new one — otherwise the start lands on a service
                    // that is still tearing down and nothing comes up.
                    settled(DOWN_MS) { !V2RayServiceManager.isRunning() }
                }
                if (NetworkManager.hasTunInterface()) {
                    // the same cleanup the Start button does, or a leftover tun device can swallow the
                    // new connection
                    V2RayServiceManager.forceCleanupZombieVpn(app)
                }
                up = bringUp(app, guid)
            } catch (t: Throwable) {
                up = false
            }
            // A failure keeps the new server selected: the user asked for it, and silently falling back
            // to the previous one hides the problem.
            toast(app, app.getString(
                if (up) R.string.vs_server_connected_now else R.string.vs_server_switch_failed, name
            ))
            onDone(up)
        }.start()
    }

    /** Starts the tunnel on [guid] and waits for the service to report it is up. */
    private fun bringUp(context: Context, guid: String): Boolean {
        start(context, guid)
        if (settled(UP_MS) { V2RayServiceManager.isRunning() }) return true
        // one retry: the first start can land while the previous service is still tearing down
        start(context, guid)
        return settled(UP_RETRY_MS) { V2RayServiceManager.isRunning() }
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
