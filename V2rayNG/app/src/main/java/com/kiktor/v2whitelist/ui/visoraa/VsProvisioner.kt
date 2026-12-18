package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import com.kiktor.v2whitelist.handler.AngConfigManager
import com.kiktor.v2whitelist.handler.MmkvManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Visoraa VPN — automatic provisioning.
 *
 * After a subscription is confirmed the app asks the backend for THIS device's authorized servers,
 * turns them into configurations and puts them into the app's own server list, selecting one. The
 * user never pastes a link and the APK never carries a credential: whatever is imported here only
 * exists after the backend answered for an entitled device.
 */
object VsProvisioner {

    /** Everything the provisioning step can report back to the UI. */
    const val OK = "ok"
    const val NO_SUBSCRIPTION = "subscription"
    const val OFFLINE = "offline"
    const val NO_SERVERS = "no_servers"

    private const val SUB_ID = "visoraa"

    fun nodesOf(array: JSONArray?): List<VsLink.Node> {
        val out = ArrayList<VsLink.Node>()
        if (array == null) return out
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val node = nodeOf(o) ?: continue
            out.add(node)
        }
        return out
    }

    fun nodeOf(o: JSONObject): VsLink.Node? {
        val host = o.optString("host")
        val uuid = o.optString("uuid")
        if (host.isEmpty() || uuid.isEmpty()) return null
        val port = o.optInt("port", 443)
        val node = VsLink.Node(
            id = o.optInt("id", 0),
            name = o.optString("name"),
            host = host,
            port = if (port == 0) 443 else port,
            uuid = uuid,
            sni = o.optString("sni"),
            pbk = o.optString("pbk"),
            sid = o.optString("sid"),
            fp = o.optString("fp").ifEmpty { "chrome" },
            flow = o.optString("flow").ifEmpty { "xtls-rprx-vision" },
            network = o.optString("network").ifEmpty { "tcp" }
        )
        return if (node.usable) node else null
    }

    /**
     * Registers the device, reads the authorized servers, imports the missing ones and selects the
     * first available node. [onDone] runs on the main thread.
     */
    fun provision(context: Context, onDone: (result: String, added: Int, nodes: Int) -> Unit) {
        val deviceId = VsSession.deviceId(context)
        VsApi.background {
            val register = VsApi.register(deviceId, android.os.Build.MODEL)
            val reg = register.obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isNotEmpty()) {
                VsSession.save(token, reg?.optString("status").orEmpty(), reg?.optString("paid_until").orEmpty())
            }
            if (token.isEmpty()) {
                VsApi.ui { onDone(OFFLINE, 0, 0) }
                return@background
            }
            val answer = VsApi.servers(token)
            if (answer.subscriptionRequired) {
                VsApi.ui { onDone(NO_SUBSCRIPTION, 0, 0) }
                return@background
            }
            if (answer.offline || !answer.ok) {
                VsApi.ui { onDone(OFFLINE, 0, 0) }
                return@background
            }
            val nodes = nodesOf(answer.arr())
            if (nodes.isEmpty()) {
                VsApi.ui { onDone(NO_SERVERS, 0, 0) }
                return@background
            }
            val added = importMissing(nodes)
            VsApi.ui { onDone(OK, added, nodes.size) }
        }
    }

    /**
     * Same as [provision] but also hands the caller every node together with the guid of the profile
     * that now carries it, so the server screen can show and switch servers.
     */
    fun load(
        context: Context,
        onDone: (result: String, items: List<Pair<VsLink.Node, String>>) -> Unit
    ) {
        val deviceId = VsSession.deviceId(context)
        VsApi.background {
            val register = VsApi.register(deviceId, android.os.Build.MODEL)
            val reg = register.obj()
            val token = reg?.optString("token").orEmpty()
            if (token.isNotEmpty()) {
                VsSession.save(token, reg?.optString("status").orEmpty(), reg?.optString("paid_until").orEmpty())
            }
            if (token.isEmpty()) {
                VsApi.ui { onDone(OFFLINE, emptyList()) }
                return@background
            }
            val answer = VsApi.servers(token)
            if (answer.subscriptionRequired) {
                VsApi.ui { onDone(NO_SUBSCRIPTION, emptyList()) }
                return@background
            }
            if (answer.offline || !answer.ok) {
                VsApi.ui { onDone(OFFLINE, emptyList()) }
                return@background
            }
            val nodes = nodesOf(answer.arr())
            if (nodes.isEmpty()) {
                VsApi.ui { onDone(NO_SERVERS, emptyList()) }
                return@background
            }
            importMissing(nodes)
            val rows = ArrayList<Pair<VsLink.Node, String>>()
            for (node in nodes) {
                val guid = guidFor(node)
                if (guid != null) rows.add(node to guid)
            }
            VsApi.ui { onDone(OK, rows) }
        }
    }

    /** The guid of the profile that carries [node], or null when it is not in the app yet. */
    fun guidFor(node: VsLink.Node): String? =
        importedProfiles().firstOrNull { VsLink.matches(it.second, node) }?.first

    /** The profile the app is currently pointed at. */
    fun selectedGuid(): String? = MmkvManager.getSelectServer()

    /** Imports every node that is not in the app yet and selects the first available one. */
    private fun importMissing(nodes: List<VsLink.Node>): Int {
        var added = 0
        var existing = importedProfiles()
        for (node in nodes) {
            if (existing.any { VsLink.matches(it.second, node) }) continue
            val link = VsLink.build(node)
            if (link.isEmpty()) continue
            try {
                val imported = AngConfigManager.importBatchConfig(link, SUB_ID, true)
                if (imported.first > 0) added++
            } catch (ignored: Exception) {
                // a broken import must never break the connect flow
            }
            existing = importedProfiles()
        }
        for (node in nodes) {
            val hit = existing.firstOrNull { VsLink.matches(it.second, node) }
            if (hit != null) {
                MmkvManager.setSelectServer(hit.first)
                break
            }
        }
        return added
    }

    /** (guid, raw configuration) for every profile currently in the app. */
    fun importedProfiles(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        try {
            for (guid in MmkvManager.decodeServerList()) {
                out.add(guid to (MmkvManager.decodeServerRaw(guid) ?: ""))
            }
        } catch (ignored: Exception) {
            // an empty list is a valid answer
        }
        return out
    }
}
