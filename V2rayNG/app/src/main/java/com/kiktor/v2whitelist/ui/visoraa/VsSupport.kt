package com.kiktor.v2whitelist.ui.visoraa

import android.app.Activity
import android.app.AlertDialog
import android.widget.EditText
import android.widget.Toast
import com.kiktor.v2whitelist.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * Visoraa VPN — the in-app support chat.
 *
 * A message goes to our backend (and to the operator's Telegram); the reply comes back into this same
 * dialog, so nothing has to be typed twice. Telegram stays available as a fallback.
 */
object VsSupport {

    const val TELEGRAM_SUPPORT = "https://t.me/HelloVisoraa"
    const val TELEGRAM_BOT = "https://t.me/VisoraaVPNbot"

    private var cache = ""

    fun open(activity: Activity) {
        val input = EditText(activity).apply {
            minLines = 2
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.vs_support_title))
            .setMessage(if (cache.isEmpty()) activity.getString(R.string.vs_support_hint) else cache)
            .setView(input)
            .setPositiveButton(activity.getString(R.string.vs_support_send)) { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) send(activity, text)
            }
            .setNeutralButton("Telegram") { _, _ -> VsUi.openUrl(activity, TELEGRAM_SUPPORT) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun send(activity: Activity, text: String) {
        Toast.makeText(activity, activity.getString(R.string.vs_support_sending), Toast.LENGTH_SHORT).show()
        VsApi.background {
            val deviceId = VsSession.deviceId(activity)
            val reg = VsApi.register(deviceId, android.os.Build.MODEL).obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isEmpty()) {
                VsApi.ui {
                    Toast.makeText(activity, activity.getString(R.string.vs_support_failed), Toast.LENGTH_LONG).show()
                }
                return@background
            }
            VsApi.supportSend(token, text)
            val answer = VsApi.supportList(token)
            val messages: JSONArray = answer.obj()?.optJSONArray("messages") ?: JSONArray()
            val sb = StringBuilder()
            for (i in 0 until messages.length()) {
                val m: JSONObject = messages.optJSONObject(i) ?: continue
                sb.append(if (m.optString("dir") == "out") "> " else "- ")
                    .append(m.optString("text"))
                    .append("\n")
            }
            cache = sb.toString()
            VsApi.ui { open(activity) }
        }
    }
}
