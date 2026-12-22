package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import com.kiktor.v2whitelist.AppConfig
import com.kiktor.v2whitelist.dto.ProfileItem
import com.kiktor.v2whitelist.enums.EConfigType
import com.kiktor.v2whitelist.handler.AngConfigManager
import com.kiktor.v2whitelist.handler.MmkvManager
import com.kiktor.v2whitelist.util.Utils
import org.json.JSONArray
import org.json.JSONObject

/**
 * Visoraa VPN — automatic provisioning.
 *
 * After a subscription is confirmed the app asks the backend for THIS device's authorized servers,
 * turns them into configurations and puts them into the app's own server list, selecting one. The
 * user never pastes a link and the APK never carries a credential: whatever is imported here only
 * exists after the backend answered for an entitled device.
 *
 * Two facts about the host app shape everything below:
 *  - a profile is identified by the *parsed* configuration ([MmkvManager.decodeServerConfig]), not by
 *    the raw link text — importing a batch config writes the parsed config only, so any comparison on
 *    the raw text silently finds nothing and the app looks like it has no servers;
 *  - the home screen purges every subscription whose id does not match "visoraa-own-<n>", so [SUB_ID]
 *    has to match that shape or the imported server disappears on the next start.
 */
object VsProvisioner {

    /** Everything the provisioning step can report back to the UI. */
    const val OK = "ok"
    const val NO_SUBSCRIPTION = "subscription"
    const val OFFLINE = "offline"
    const val NO_SERVERS = "no_servers"

    /** Must match the home screen's keep-pattern (VISORAA-PURGE in MainActivity). */
    const val SUB_ID = "visoraa-own-1"

    /**
     * Where the fingerprint of the last imported catalogue is kept. When the served list changes the
     * provisioner drops its own profiles and imports the new list, so a replaced server can never keep
     * an old SNI or key.
     */
    private const val REV_KEY = "vs_catalog_revision"

    private const val CACHE_KEY = "vs_servers_cache"

    /**
     * Report VV-10: the last server answer is kept on the device. The Servers tab used to re-fetch on every
     * open; with the tunnel up those requests go through the VPN and time out, so the screen hung even though
     * Home had already fetched the very same list.
     */
    fun saveCache(raw: String) {
        if (raw.isEmpty()) return
        try {
            MmkvManager.encodeSettings(CACHE_KEY, raw)
        } catch (ignored: Throwable) {
            // the cache is an optimisation: never let it break a screen
        }
    }

    private fun cachedRaw(): String = try {
        MmkvManager.decodeSettingsString(CACHE_KEY).orEmpty()
    } catch (ignored: Throwable) {
        ""
    }

    /** True when a list is already stored, i.e. a screen can be drawn without the network. */
    fun hasCache(): Boolean = cachedRaw().isNotEmpty()

    /** The stored nodes, with no network call. */
    fun cachedNodes(): List<VsLink.Node> {
        val raw = cachedRaw()
        if (raw.isEmpty()) return emptyList()
        return try {
            nodesOf(org.json.JSONArray(raw))
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    /** Stored nodes paired with the profile that already carries them — that mapping is local too. */
    fun cachedItems(): List<Pair<VsLink.Node, String>> {
        val out = ArrayList<Pair<VsLink.Node, String>>()
        for (node in cachedNodes()) {
            val guid = configGuidFor(node)
            if (guid != null) out.add(node to guid)
        }
        return out
    }

    /**
     * Report VV-10: "Choose a server automatically" from the stored list — no network, so it works while the
     * tunnel is up. Returns the endpoint it picked, or null when nothing is cached yet.
     */
    fun autoSelect(context: android.content.Context): VsLink.Node? {
        val nodes = cachedNodes().ifEmpty { lastNodes }
        val pick = VsLink.preferred(VsSession.deviceId(context), nodes) ?: return null
        val guid = configGuidFor(pick) ?: return null
        MmkvManager.setSelectServer(guid)
        return pick
    }

    /** The nodes of the last successful fetch, so a screen can name a server in its own language. */
    private var lastNodes: List<VsLink.Node> = emptyList()

    fun lastNodes(): List<VsLink.Node> = lastNodes

    /**
     * The localised "Country · City" of an imported node, or null when the node is not one of ours
     * (the host app's own servers stay untouched).
     */
    fun placeLabel(context: Context, guid: String): String? {
        val profile = try {
            MmkvManager.decodeServerConfig(guid)
        } catch (ignored: Throwable) {
            null
        } ?: return null
        val endpoint = profile.server.orEmpty() + ":" + profile.serverPort.orEmpty()
        val node = lastNodes.firstOrNull { it.endpoint == endpoint } ?: return null
        return VsLocale.placeName(context, node.countryCode, node.country, node.city)
    }

    /** A one-line summary of the last provisioning run, for the server screen and logcat. */
    private var report = ""
    private var fetched = 0

    fun lastReport(): String = report

    fun lastFetched(): Int = fetched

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
        // Report VV-9: a retired endpoint is not even built into a node, so it cannot be listed, imported
        // or picked — no matter what the backend answer contains.
        if (VsLink.isRetired(host)) return null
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
            network = o.optString("network").ifEmpty { "tcp" },
            country = o.optString("country"),
            countryCode = o.optString("country_code"),
            city = o.optString("city"),
            tier = o.optString("tier"),
            simOk = o.optInt("sim_ok", 0) == 1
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
            val token = VsJson.str(reg, "token")
            if (token.isNotEmpty()) {
                VsSession.save(
                    token, VsJson.str(reg, "status"), VsJson.str(reg, "paid_until"),
                    VsJson.str(reg, "plan")
                )
                // the snapshot needs the source and a trial's own end date too, or a cold start cannot
                // tell "free trial, 4 days left" from "no subscription"
                VsSession.saveStatus(
                    VsJson.str(reg, "status"), VsJson.str(reg, "paid_until"), VsJson.str(reg, "plan"),
                    null, VsJson.str(reg, "kind"), VsJson.str(reg, "trial_ends_at")
                )
            }
            if (token.isEmpty()) {
                report = "register failed (code=${register.code})"
                VsApi.ui { onDone(OFFLINE, 0, 0) }
                return@background
            }
            val answer = VsApi.servers(token)
            if (answer.subscriptionRequired) {
                report = "subscription required (402)"
                VsApi.ui { onDone(NO_SUBSCRIPTION, 0, 0) }
                return@background
            }
            if (answer.offline || !answer.ok) {
                report = "servers request failed (code=${answer.code}, ${answer.raw.length} bytes)"
                VsApi.ui { onDone(OFFLINE, 0, 0) }
                return@background
            }
            val nodes = nodesOf(answer.arr())
            fetched = nodes.size
            lastNodes = nodes
            saveCache(answer.raw)
            if (nodes.isEmpty()) {
                report = "servers answer had no usable node (body ${answer.raw.length} bytes)"
                VsApi.ui { onDone(NO_SERVERS, 0, 0) }
                return@background
            }
            val added = importMissing(nodes)
            // Owner's rule 4: this device's default endpoint comes from its own id, so two phones do not
            // share one server. Retired hosts are dropped inside VsLink; every other row stays in the list,
            // so the user can still switch by hand.
            val guid = VsLink.preferred(deviceId, nodes)?.let { configGuidFor(it) }
            report = "nodes=${nodes.size} imported=$added selected=${if (guid == null) "no" else "yes"}"
            VsApi.ui { onDone(if (guid == null) NO_SERVERS else OK, added, nodes.size) }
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
            val token = VsJson.str(reg, "token")
            if (token.isNotEmpty()) {
                VsSession.save(
                    token, VsJson.str(reg, "status"), VsJson.str(reg, "paid_until"),
                    VsJson.str(reg, "plan")
                )
                // the snapshot needs the source and a trial's own end date too, or a cold start cannot
                // tell "free trial, 4 days left" from "no subscription"
                VsSession.saveStatus(
                    VsJson.str(reg, "status"), VsJson.str(reg, "paid_until"), VsJson.str(reg, "plan"),
                    null, VsJson.str(reg, "kind"), VsJson.str(reg, "trial_ends_at")
                )
            }
            if (token.isEmpty()) {
                report = "register failed (code=${register.code})"
                VsApi.ui { onDone(OFFLINE, emptyList()) }
                return@background
            }
            val answer = VsApi.servers(token)
            if (answer.subscriptionRequired) {
                report = "subscription required (402)"
                VsApi.ui { onDone(NO_SUBSCRIPTION, emptyList()) }
                return@background
            }
            if (answer.offline || !answer.ok) {
                report = "servers request failed (code=${answer.code}, ${answer.raw.length} bytes)"
                VsApi.ui { onDone(OFFLINE, emptyList()) }
                return@background
            }
            val nodes = nodesOf(answer.arr())
            fetched = nodes.size
            lastNodes = nodes
            saveCache(answer.raw)
            if (nodes.isEmpty()) {
                report = "servers answer had no usable node (body ${answer.raw.length} bytes)"
                VsApi.ui { onDone(NO_SERVERS, emptyList()) }
                return@background
            }
            val added = importMissing(nodes)
            val rows = ArrayList<Pair<VsLink.Node, String>>()
            for (node in nodes) {
                val guid = configGuidFor(node)
                if (guid != null) rows.add(node to guid)
            }
            report = "nodes=${nodes.size} imported=$added listed=${rows.size}"
            VsApi.ui { onDone(if (rows.isEmpty()) NO_SERVERS else OK, rows) }
        }
    }

    /** The guid of the profile that carries [node], or null when it is not in the app yet. */
    fun guidFor(node: VsLink.Node): String? = configGuidFor(node)

    /** The profile the app is currently pointed at. */
    fun selectedGuid(): String? = MmkvManager.getSelectServer()

    /**
     * The guid whose stored configuration meets [node]. Compared on the parsed fields, because a
     * batch import stores the parsed configuration and leaves the raw link text empty.
     */
    fun configGuidFor(node: VsLink.Node): String? {
        try {
            for (guid in MmkvManager.decodeServerList()) {
                val profile = MmkvManager.decodeServerConfig(guid) ?: continue
                if (sameEndpoint(profile, node)) return guid
            }
        } catch (ignored: Throwable) {
            // an unreadable store is an empty store
        }
        return null
    }

    private fun sameEndpoint(profile: ProfileItem, node: VsLink.Node): Boolean {
        if (profile.server.orEmpty() != node.host) return false
        val port = profile.serverPort.orEmpty()
        if (port.isNotEmpty() && port != node.port.toString()) return false
        val user = profile.password.orEmpty()
        return user.isEmpty() || user == node.uuid
    }

    /** Imports every node that is not in the app yet and selects the first available one. */
    private fun importMissing(nodes: List<VsLink.Node>): Int {
        var added = 0
        // The owner replaces the catalogue as a whole, so a changed list must REPLACE what we put in
        // the app earlier: the same host:port can carry a new SNI/key and keeping the old profile
        // would leave a server that silently never connects. Our profiles are the ones under SUB_ID,
        // so only they are dropped.
        val revision = VsLink.revision(nodes)
        val stored = try {
            MmkvManager.decodeSettingsString(REV_KEY)
        } catch (ignored: Throwable) {
            null
        }
        if (stored != null && stored != revision) {
            try {
                MmkvManager.removeServerViaSubid(SUB_ID)
            } catch (ignored: Throwable) {
                // an empty group is the same as a wiped one for our purposes
            }
        }
        for (node in nodes) {
            val link = VsLink.build(node)
            if (link.isEmpty()) continue
            var guid = configGuidFor(node)
            if (guid == null) {
                try {
                    val imported = AngConfigManager.importBatchConfig(link, SUB_ID, true)
                    if (imported.first > 0) added++
                } catch (ignored: Throwable) {
                    // a broken import must never break the connect flow
                }
                guid = configGuidFor(node)
            }
            if (guid == null) {
                guid = saveDirectly(node)
                if (guid != null) added++
            }
            if (guid != null) {
                try {
                    MmkvManager.encodeServerRaw(guid, link)
                } catch (ignored: Throwable) {
                    // the parsed config is what the connect flow reads
                }
                try {
                    // the host app shows its favourite group as "★ Top servers" — our own servers belong there
                    MmkvManager.addVipServer(guid)
                } catch (ignored: Throwable) {
                    // a bonus section, never a requirement for connecting
                }
            }
        }
        for (node in nodes) {
            val guid = configGuidFor(node) ?: continue
            try {
                MmkvManager.setSelectServer(guid)
                MmkvManager.saveLastConnectedServer(guid)
            } catch (ignored: Throwable) {
                // selection is re-applied on the next run
            }
            break
        }
        try {
            MmkvManager.encodeSettings(REV_KEY, revision)
        } catch (ignored: Throwable) {
            // re-importing next time is harmless
        }
        return added
    }


    /**
     * Writes the node straight into the app's configuration store. This is the same path the app's own
     * editors use, so it is the safe fallback when the batch importer refuses a link.
     */
    private fun saveDirectly(node: VsLink.Node): String? = try {
        val profile = ProfileItem.create(EConfigType.VLESS)
        profile.remarks = node.label
        profile.server = node.host
        profile.serverPort = node.port.toString()
        profile.password = node.uuid
        profile.method = "none"
        profile.network = node.network.ifEmpty { "tcp" }
        profile.headerType = "none"
        profile.security = AppConfig.REALITY
        profile.sni = node.sni
        profile.fingerPrint = node.fp.ifEmpty { "chrome" }
        profile.publicKey = node.pbk
        profile.shortId = node.sid
        profile.flow = node.flow.ifEmpty { "xtls-rprx-vision" }
        profile.subscriptionId = SUB_ID
        profile.description = AngConfigManager.generateDescription(profile)
        val guid = Utils.getUuid()
        MmkvManager.encodeServerConfig(guid, profile)
        guid
    } catch (t: Throwable) {
        null
    }

    /** (guid, raw configuration) for every profile currently in the app. */
    fun importedProfiles(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        try {
            for (guid in MmkvManager.decodeServerList()) {
                out.add(guid to (MmkvManager.decodeServerRaw(guid) ?: ""))
            }
        } catch (ignored: Throwable) {
            // an empty list is a valid answer
        }
        return out
    }
}
