package com.kiktor.v2whitelist.ui.visoraa

/**
 * Visoraa VPN — the ONE subscription state every screen paints from.
 *
 * The bug this exists for (reported 2026-12-20): after closing and reopening the app the Home card read
 * "No active subscription" while the Account tab was right. The card's layout default IS the unpaid text
 * and the only thing that corrected it was the asynchronous network answer, so every cold start showed
 * the wrong state for as long as that round trip took — through a fresh tunnel that is up to 15 s — and
 * then flipped on its own ("appears with a delay"). [VsHome.hydrate] now paints the stored snapshot
 * first; this object is what both screens paint from, so they cannot disagree.
 *
 * Rules, in the order they matter:
 *  - the snapshot stored on the device is the first truth and is applied synchronously, with no network
 *    call, before the screen is painted;
 *  - a subscription is only ever taken away by a decisive server answer (a 2xx that actually carries a
 *    status) or by its own expiry date — never by a timeout, a 4xx/5xx body or a missing field;
 *  - until something is known the state is [VsSubscription.STATE_LOADING], which is NOT "no
 *    subscription": the screens show a neutral line instead of the unpaid one.
 *
 * Pure Kotlin — no Android imports — so those rules are unit-tested (see VsSubStateTest).
 */
object VsSubState {

    private var snapshot: VsSubscription.Info? = null

    /** True when the current state came from a server answer, so a stale cache must not replace it. */
    private var fromServer = false

    private val listeners = LinkedHashMap<String, (VsSubscription.Info) -> Unit>()

    /** True once something — the cache or the server — has settled the state. */
    val known: Boolean get() = snapshot != null

    /** What the screens paint right now; [VsSubscription.STATE_LOADING] while nothing is known yet. */
    fun current(): VsSubscription.Info =
        snapshot ?: VsSubscription.Info(VsSubscription.STATE_LOADING)

    fun active(): Boolean = current().active

    /**
     * Applies the snapshot stored on this device. Synchronous and network-free: screens call it before
     * their first paint. A server answer already in hand is never replaced by it — the cache may be
     * older than the answer the user just triggered.
     */
    fun foldCached(cached: VsSubscription.Info): VsSubscription.Info {
        if (snapshot == null || !fromServer) {
            snapshot = cached
            fromServer = false
        }
        repaintAll()
        return current()
    }

    /**
     * Applies the answer of a network call.
     *
     * Only a decisive answer — a 2xx that carries a status — may change the state. Everything else says
     * nothing about the subscription, so the last known state is kept: the user's own expiry date is
     * what turns a paid device unpaid while offline, never a failed request.
     */
    fun foldServer(
        httpCode: Int,
        status: String?,
        paidUntil: String?,
        plan: String? = null,
        kind: String? = null,
        trialEndsAt: String? = null
    ): VsSubscription.Info {
        val decisive = httpCode in 200..299 && !status.isNullOrEmpty()
        if (decisive) {
            val carried = plan?.takeIf { it.isNotEmpty() } ?: current().plan
            val carriedKind = kind?.takeIf {
                it.isNotEmpty() && it != VsSubscription.KIND_NO_PERIOD
            } ?: current().kind
            snapshot = VsSubscription.info(
                status, paidUntil, carried, kind = carriedKind, trialEndsAt = trialEndsAt
            )
            fromServer = true
        }
        repaintAll()
        return current()
    }

    /** Registers a screen's repaint. One listener per owner; registering again replaces it. */
    fun observe(owner: String, listener: (VsSubscription.Info) -> Unit) {
        listeners[owner] = listener
    }

    fun release(owner: String) {
        listeners.remove(owner)
    }

    private fun repaintAll() {
        val now = current()
        for (listener in ArrayList(listeners.values)) listener(now)
    }

    /** Test seam: forgets everything, so a test starts from "nothing known". */
    fun reset() {
        snapshot = null
        fromServer = false
        listeners.clear()
    }
}
