package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.kiktor.v2whitelist.handler.MmkvManager

/**
 * Visoraa VPN — the signed-in session.
 *
 * The device token and the last subscription snapshot live in the app's encrypted settings storage
 * (MMKV opened with the Android-Keystore-derived key), so a signed-in device stays signed in across
 * restarts without keeping any VPN credential on the phone.
 *
 * Storage must never be able to wedge the app: every read and write is guarded, and if the encrypted
 * store is unavailable the session falls back to a private preferences file for this install only.
 * A reported hang was traced to an unguarded write on the UI thread, so nothing here throws.
 */
object VsSession {

    private const val K_TOKEN = "token"
    private const val K_STATUS = "status"
    private const val K_PAID_UNTIL = "paid_until"
    private const val K_PLAN = "plan"
    private const val K_CHECKED_AT = "checked_at"
    private const val K_LINKED = "linked"
    private const val K_DEVICE = "device_id"
    private const val K_KIND = "kind"
    private const val K_TRIAL_UNTIL = "trial_until"
    private const val PREFS = "vs_session"

    private var prefs: SharedPreferences? = null
    private var degraded = false
    private var storageError = ""

    /** Called by the screens before the first read; safe to call repeatedly. */
    fun attach(context: Context) {
        if (prefs == null) {
            prefs = try {
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            } catch (t: Throwable) {
                note(t)
                null
            }
        }
    }

    /** True once the encrypted store failed and the fallback is carrying the session. */
    fun storageDegraded(): Boolean = degraded

    fun storageError(): String = storageError

    private fun note(t: Throwable) {
        degraded = true
        storageError = "${t.javaClass.simpleName}: ${t.message.orEmpty()}".trim()
    }

    private fun write(key: String, value: String) {
        try {
            MmkvManager.putVisoraaValue(key, value)
            return
        } catch (t: Throwable) {
            note(t)
        }
        try {
            prefs?.edit()?.putString(key, value)?.apply()
        } catch (t: Throwable) {
            note(t)
        }
    }

    private fun read(key: String, def: String = ""): String = try {
        val stored = MmkvManager.getVisoraaValue(key, def)
        if (stored.isNotEmpty()) stored else prefs?.getString(key, def) ?: def
    } catch (t: Throwable) {
        note(t)
        try {
            prefs?.getString(key, def) ?: def
        } catch (t2: Throwable) {
            note(t2)
            def
        }
    }

    /**
     * Stable device identity: the Android id survives a reinstall, so a plan stays tied to the phone.
     * Falls back to a stored random id when the system value is unavailable (some custom ROMs).
     */
    fun deviceId(context: Context): String {
        attach(context)
        val system = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        } catch (t: Throwable) {
            note(t)
            ""
        }
        if (system.isNotEmpty()) {
            if (read(K_DEVICE) != system) write(K_DEVICE, system)
            return system
        }
        val stored = read(K_DEVICE)
        if (stored.isNotEmpty()) return stored
        val generated = "and-" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16)
        write(K_DEVICE, generated)
        return generated
    }

    fun token(): String = read(K_TOKEN)

    fun signedIn(): Boolean = token().isNotEmpty()

    /** True when the server confirmed that this device is bound to a Telegram account. */
    fun linked(): Boolean = read(K_LINKED) == "1"

    fun save(token: String, status: String, paidUntil: String, plan: String = "") {
        if (token.isNotEmpty()) write(K_TOKEN, token)
        saveStatus(status, paidUntil, plan)
    }

    /** Stores only the subscription part of a later answer (the token stays as it is). */
    fun saveStatus(
        status: String,
        paidUntil: String,
        plan: String = "",
        linked: Boolean? = null,
        kind: String? = null,
        trialUntil: String? = null
    ) {
        if (status.isNotEmpty()) write(K_STATUS, status)
        if (paidUntil.isNotEmpty()) write(K_PAID_UNTIL, paidUntil)
        if (plan.isNotEmpty()) write(K_PLAN, plan)
        if (linked != null) write(K_LINKED, if (linked) "1" else "0")
        // the source and a trial's own end date are part of the snapshot: without them a cold start
        // could not tell "free trial, 4 days left" from "no subscription" (owner's rules 2026-12-20)
        // Only a real source overwrites the memory: "none" from the server means "nothing is running
        // now", which is exactly when the last source still matters (owner's rule 3 upsell).
        if (kind != null && kind.isNotEmpty() && kind != VsSubscription.KIND_NO_PERIOD) write(K_KIND, kind)
        if (trialUntil != null) write(K_TRIAL_UNTIL, trialUntil)
        write(K_CHECKED_AT, System.currentTimeMillis().toString())
    }

    fun status(): String = read(K_STATUS)

    fun paidUntil(): String = read(K_PAID_UNTIL)

    fun plan(): String = read(K_PLAN)

    /** What the current period comes from: the free trial, the friend code, or a payment. */
    fun kind(): String = read(K_KIND)

    /** The end of the free trial, when one was granted to this device. */
    fun trialUntil(): String = read(K_TRIAL_UNTIL)

    fun checkedAt(): Long = read(K_CHECKED_AT).toLongOrNull() ?: 0L

    /** The snapshot the UI may show before the network answers. */
    fun cached(): VsSubscription.Info =
        VsSubscription.info(status(), paidUntil(), plan(), kind = kind(), trialEndsAt = trialUntil())

    /**
     * Reads that snapshot synchronously, on the calling thread, with no network call (report VV-12b).
     * Screens call this before their first paint, so a device with an active subscription shows the
     * active state immediately after a restart; it is also what attaches the storage fallback.
     */
    fun hydrate(context: Context): VsSubscription.Info {
        attach(context)
        return cached()
    }

    fun clear() {
        for (key in listOf(K_TOKEN, K_STATUS, K_PAID_UNTIL, K_PLAN, K_LINKED, K_KIND, K_TRIAL_UNTIL)) {
            write(key, "")
        }
        write(K_CHECKED_AT, "0")
    }
}
