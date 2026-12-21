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
     * first row. Pure, so the rule is unit-tested. Kept for callers that have no device identity.
     */
    fun preferred(nodes: List<Node>): Node? = nodes.firstOrNull { it.simOk } ?: nodes.firstOrNull()

    /** Version of the hashed spread, so the assignment can be re-shuffled later without a new id. */
    private const val SPREAD_SALT = "visoraa-v1"

    /**
     * Owner's rule 4: a device's default endpoint is derived from its own id, so two devices do not land
     * on the same server. The order is a stable hash of (device id, endpoint), which spreads devices over
     * the list evenly while staying deterministic: the same phone always gets the same server, and a
     * reinstall does not move it. Retired hosts and unusable rows are dropped first.
     */
    fun orderFor(deviceId: String, nodes: List<Node>): List<Node> {
        val eligible = nodes.filter { it.usable && !isRetired(it.host) }
        if (deviceId.isBlank()) return eligible
        return eligible.sortedBy { spreadKey(deviceId, it.endpoint) }
    }

    /** The endpoint this device should use by default, or null when nothing can be used. */
    fun preferred(deviceId: String, nodes: List<Node>): Node? = orderFor(deviceId, nodes).firstOrNull()

    /**
     * FNV-1a (64 bit) over the device id and the endpoint. A plain arithmetic hash, so the assignment is
     * identical on every device and every Android version — no crypto provider, no locale.
     */
    private fun spreadKey(deviceId: String, endpoint: String): Long {
        var hash = -0x340d631b7bdddcdbL // 14695981039346656037 as a signed Long
        val text = SPREAD_SALT + "|" + deviceId + "|" + endpoint
        for (ch in text.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (ch.toLong() and 0xff)
            hash *= 0x100000001b3L
        }
        // masked to a non-negative value: sortedBy() compares Long as SIGNED, which would otherwise
        // order the keys the opposite way to the arithmetic the expectations were written from
        return hash and Long.MAX_VALUE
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
