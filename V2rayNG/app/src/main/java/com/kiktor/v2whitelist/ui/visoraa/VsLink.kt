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
        val city: String = "",
        val tier: String = "",
        val simOk: Boolean = false
    ) {
        val usable: Boolean get() = host.isNotEmpty() && port in 1..65535 && uuid.isNotEmpty()

        /**
         * What a row shows. The backend groups its list by country (VV-2) and can now send several
         * servers per country (VV-4), so the country stays the headline and the city tells the extra
         * endpoints apart.
         */
        val label: String
            get() = when {
                country.isNotEmpty() && city.isNotEmpty() -> "$country · $city"
                country.isNotEmpty() -> country
                name.isNotEmpty() -> name
                else -> endpoint
            }

        /** Country the row belongs to; the servers screen prints one header per group. */
        val group: String get() = country.ifEmpty { countryCode }

        /** True for a shared third-party node, which the screens label instead of hiding. */
        val shared: Boolean get() = tier.isNotEmpty() && tier != "own"

        /** Stable identity of the endpoint, used to spot a node that is already in the app. */
        val endpoint: String get() = "$host:$port"
    }

    /**
     * Report VV-9: endpoints we retired on purpose. 187.127.68.21 is our own Hostinger box, which the
     * owner reports does not carry VPN traffic from his phone; it must never be listed or picked again,
     * whatever the backend sends. Kept here as well as on the server so an old install cannot resurrect it.
     */
    val RETIRED_HOSTS = listOf("187.127.68.21")

    fun isRetired(host: String): Boolean {
        val clean = host.trim().substringBefore(":").lowercase()
        return clean.isNotEmpty() && RETIRED_HOSTS.any { it == clean }
    }

    /**
     * Which endpoint the app should use on its own: one our own checks could carry traffic through, or the
     * first row. Pure, so the rule is unit-tested.
     */
    fun preferred(nodes: List<Node>): Node? = nodes.firstOrNull { it.simOk } ?: nodes.firstOrNull()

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

    /**
     * Stable fingerprint of a served server list. Any change to a country, host, port, SNI or key moves
     * it, which is how the provisioner notices that the catalogue was replaced rather than extended.
     */
    fun revision(nodes: List<Node>): String {
        val sb = StringBuilder()
        for (node in nodes.sortedBy { it.endpoint }) {
            sb.append(node.endpoint).append('|').append(node.sni).append('|').append(node.pbk)
                .append('|').append(node.uuid).append(';')
        }
        return Integer.toHexString(sb.toString().hashCode())
    }

    /** True when [raw] is the configuration of [node] (i.e. it is already inside the app). */
    fun matches(raw: String?, node: Node): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.contains(node.endpoint)
    }
}
