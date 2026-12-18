package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import android.provider.Settings
import com.kiktor.v2whitelist.handler.MmkvManager

/**
 * Visoraa VPN — the signed-in session.
 *
 * The device token and the last subscription snapshot live in the app's encrypted settings storage
 * (MMKV opened with the Android-Keystore-derived key), so a signed-in device stays signed in across
 * restarts without keeping any VPN credential on the phone.
 */
object VsSession {

    private const val K_TOKEN = "token"
    private const val K_STATUS = "status"
    private const val K_PAID_UNTIL = "paid_until"
    private const val K_PLAN = "plan"
    private const val K_CHECKED_AT = "checked_at"

    /** Stable device identity: the Android id survives a reinstall, so a plan is tied to the phone. */
    fun deviceId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""

    fun token(): String = MmkvManager.getVisoraaValue(K_TOKEN)

    fun signedIn(): Boolean = token().isNotEmpty()

    fun save(token: String, status: String, paidUntil: String, plan: String = "") {
        if (token.isNotEmpty()) MmkvManager.putVisoraaValue(K_TOKEN, token)
        if (status.isNotEmpty()) MmkvManager.putVisoraaValue(K_STATUS, status)
        if (paidUntil.isNotEmpty()) MmkvManager.putVisoraaValue(K_PAID_UNTIL, paidUntil)
        if (plan.isNotEmpty()) MmkvManager.putVisoraaValue(K_PLAN, plan)
        MmkvManager.putVisoraaValue(K_CHECKED_AT, System.currentTimeMillis().toString())
    }

    /** Stores only the subscription part of a later answer (the token stays as it is). */
    fun saveStatus(status: String, paidUntil: String, plan: String = "") {
        if (status.isNotEmpty()) MmkvManager.putVisoraaValue(K_STATUS, status)
        if (paidUntil.isNotEmpty()) MmkvManager.putVisoraaValue(K_PAID_UNTIL, paidUntil)
        if (plan.isNotEmpty()) MmkvManager.putVisoraaValue(K_PLAN, plan)
        MmkvManager.putVisoraaValue(K_CHECKED_AT, System.currentTimeMillis().toString())
    }

    fun status(): String = MmkvManager.getVisoraaValue(K_STATUS)

    fun paidUntil(): String = MmkvManager.getVisoraaValue(K_PAID_UNTIL)

    fun plan(): String = MmkvManager.getVisoraaValue(K_PLAN)

    fun checkedAt(): Long = MmkvManager.getVisoraaValue(K_CHECKED_AT).toLongOrNull() ?: 0L

    /** The snapshot the UI may show before the network answers. */
    fun cached(): VsSubscription.Info = VsSubscription.info(status(), paidUntil(), plan())

    fun clear() {
        MmkvManager.putVisoraaValue(K_TOKEN, "")
        MmkvManager.putVisoraaValue(K_STATUS, "")
        MmkvManager.putVisoraaValue(K_PAID_UNTIL, "")
        MmkvManager.putVisoraaValue(K_PLAN, "")
        MmkvManager.putVisoraaValue(K_CHECKED_AT, "0")
    }
}
