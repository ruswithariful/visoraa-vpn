package com.kiktor.v2whitelist.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import com.kiktor.v2whitelist.BuildConfig
import com.kiktor.v2whitelist.ui.visoraa.VsSession
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Visoraa VPN — connection accounting only.
 *
 * Posts a small ping to our backend so the owner's panel knows a device is alive
 * ("last seen", platform, network type). It sends no browsing history, no visited
 * sites and no traffic contents — only that the app was opened.
 */
object Heartbeat {

    private const val API_BASE = "https://vpn.visoraa.com"

    fun ping(context: Context) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: return
        val network = networkType(context)
        VsSession.attach(context)
        Thread {
            try {
                val conn = (URL("$API_BASE/api/v1/event").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Content-Type", "application/json")
                }
                val body = JSONObject()
                    .put("device_id", deviceId)
                    .put("kind", "ping")
                    .put("platform", "android")
                    .put("app_version", BuildConfig.VERSION_NAME)
                    .put("network", network)
                    // the backend keys events on the device token: without it every ping came back 401 and
                    // the panel never saw a device alive (fixed with the trial brief, 2026-12-22)
                    .put("token", VsSession.token())
                    .toString()
                conn.outputStream.use { it.write(body.toByteArray()) }
                conn.responseCode
            } catch (ignored: Exception) {
                // never disturb the user for a ping
            }
        }.start()
    }

    private fun networkType(context: Context): String = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            else -> "other"
        }
    } catch (e: Exception) {
        "unknown"
    }
}
