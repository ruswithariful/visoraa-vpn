package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.kiktor.v2whitelist.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Visoraa VPN — adding a server from a QR code or a pasted link (report VV-8).
 *
 * The host app answered every failure with one generic "Failed" toast. This screens the payload first, so
 * the user is told what is actually wrong, and it always offers the manual paste as the way out when a
 * camera or a code does not cooperate.
 */
object VsImport {

    const val CONFIG = "config"
    const val SUBSCRIPTION = "subscription"
    const val INVALID = "invalid"

    private val SCHEMES = listOf(
        "vless://", "vmess://", "trojan://", "ss://", "ssr://", "socks://", "socks5://", "http://", "https://"
    )

    /**
     * What the scanned or pasted text is. Pure, so the classification is unit-tested: a subscription link
     * is not the same thing as one server's configuration, and neither is "invalid".
     */
    fun classify(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return INVALID
        val lower = text.lowercase()
        if (SCHEMES.none { lower.startsWith(it) }) return INVALID
        if (text.lines().size > 1) return SUBSCRIPTION
        return if (lower.startsWith("http://") || lower.startsWith("https://")) SUBSCRIPTION else CONFIG
    }

    /** What the home screen's QR button opens: scan, or paste the link. */
    fun start(activity: Activity, onScan: () -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.vs_qr_title)
            .setMessage(R.string.vs_qr_note)
            .setPositiveButton(R.string.vs_qr_scan) { _, _ -> onScan() }
            .setNeutralButton(R.string.vs_qr_paste) { _, _ -> paste(activity, onScan) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Manual fallback: a field to drop a vless:// link or a subscription URL into. */
    fun paste(activity: Activity, onScan: () -> Unit) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = activity.getString(R.string.vs_qr_pasted_hint)
            minLines = 2
        }
        val pad = (activity.resources.displayMetrics.density * 20).toInt()
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(input, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.vs_qr_paste)
            .setView(wrap)
            .setPositiveButton(R.string.vs_qr_add) { _, _ ->
                (activity as? com.kiktor.v2whitelist.ui.MainActivity)?.importTextFromUser(input.text.toString())
                    ?: explainInvalid(activity, onScan)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Nothing came back, or the payload is not a VPN link: say which, and offer the paste path. */
    fun explain(activity: Activity, raw: String?, onScan: () -> Unit) {
        val message = if (raw.isNullOrBlank()) {
            activity.getString(R.string.vs_qr_empty)
        } else {
            activity.getString(R.string.vs_qr_invalid)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.vs_qr_title)
            .setMessage(message)
            .setPositiveButton(R.string.vs_qr_paste) { _, _ -> paste(activity, onScan) }
            .setNeutralButton(R.string.vs_qr_scan) { _, _ -> onScan() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun explainInvalid(activity: Activity, onScan: () -> Unit) {
        explain(activity, "invalid", onScan)
    }

    /** The camera was refused: the scanner cannot open, so point at the paste path. */
    fun explainNoCamera(activity: Activity, onScan: () -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.vs_qr_title)
            .setMessage(R.string.vs_qr_need_camera)
            .setPositiveButton(R.string.vs_qr_paste) { _, _ -> paste(activity, onScan) }
            .setNeutralButton(R.string.vs_qr_scan) { _, _ -> onScan() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
