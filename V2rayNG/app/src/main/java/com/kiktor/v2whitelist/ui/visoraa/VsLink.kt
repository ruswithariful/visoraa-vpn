package com.kiktor.v2whitelist.ui.visoraa

import java.net.URLEncoder

/**
 * Visoraa VPN — node model and VLESS link builder.
 *
 * The credential is fetched from our backend at runtime for THIS device and is never bundled in the
 * APK: [link] only runs on data that arrived over the API for an entitled device.
 */
object VsLink {

    data class Node(
        val id: Int = 0,
        val name: String = "",
        val host: String = "",
        val port: Int = 443,
        val uuid: String = "",
        val sni: String = "",
        val pbk: String = "",
        val sid: String = "",
        val fp: String = "chrome",
        val flow: String = "xtls-rprx-vision",
        val network: String = "tcp",
        val country: String = "",
        val countryCode: String = "",
        val tier: String = ""
    ) {
        val usable: Boolean get() = host.isNotEmpty() && port in 1..65535 && uuid.isNotEmpty()

        /** What a row shows: the country when the backend grouped the server by country (report VV-2). */
        val label: String
            get() = when {
                country.isNotEmpty() -> country
                name.isNotEmpty() -> name
                else -> endpoint
            }

        /** True for a shared third-party node, which the screens label instead of hiding. */
        val shared: Boolean get() = tier.isNotEmpty() && tier != "own"

        /** Stable identity of the endpoint, used to spot a node that is already in the app. */
        val endpoint: String get() = "$host:$port"
    }

    fun build(node: Node): String {
        if (!node.usable) return ""
        val label = node.label
        val sb = StringBuilder()
        sb.append("vless://").append(node.uuid).append("@").append(node.host).append(":").append(node.port)
        sb.append("?encryption=none")
        sb.append("&security=reality")
        sb.append("&flow=").append(enc(node.flow))
        sb.append("&fp=").append(enc(node.fp))
        sb.append("&pbk=").append(enc(node.pbk))
        sb.append("&sid=").append(enc(node.sid))
        sb.append("&sni=").append(enc(node.sni))
        sb.append("&type=").append(enc(node.network))
        sb.append("&headerType=none")
        sb.append("#").append(enc(label))
        return sb.toString()
    }

    private fun enc(value: String): String = try {
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    } catch (e: Exception) {
        value
    }

    /** True when [raw] is the configuration of [node] (i.e. it is already inside the app). */
    fun matches(raw: String?, node: Node): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.contains(node.endpoint)
    }
}
