package com.kiktor.v2whitelist.ui.visoraa

/**
 * Visoraa VPN — turning a failed answer into something a person can read.
 *
 * The welcome screen shows this text instead of spinning forever, and the same string is what a bug
 * report can quote. Nothing here touches the network or the storage, so it is unit-tested directly.
 */
object VsFailure {

    /** The server's explanation is trimmed to this many characters before it reaches the screen. */
    const val MAX_BODY = 160

    /** "network error: no answer from the server" / "HTTP 402 subscription required" / "HTTP 500 — …". */
    fun summary(code: Int, raw: String): String = when {
        code <= 0 -> "network error: no answer from the server"
        code == 402 -> "HTTP 402 subscription required"
        code in 200..299 -> "HTTP $code"
        else -> {
            val detail = body(raw)
            if (detail.isEmpty()) "HTTP $code" else "HTTP $code — $detail"
        }
    }

    /** The server's own message, without JSON punctuation and never longer than [MAX_BODY]. */
    fun body(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""
        for (key in listOf("\"error\"", "\"detail\"", "\"message\"")) {
            val at = text.indexOf(key)
            if (at < 0) continue
            val colon = text.indexOf(':', at + key.length)
            if (colon < 0) continue
            text = text.substring(colon + 1).trim().trimStart('"')
            val end = text.indexOf('"')
            if (end >= 0) text = text.substring(0, end)
            break
        }
        text = text.replace('\n', ' ').replace('\r', ' ').trim()
        return if (text.length > MAX_BODY) text.substring(0, MAX_BODY) + "…" else text
    }

    /** One line for the screen: what the app was doing, and why it stopped. */
    fun line(step: String, code: Int, raw: String, thrown: Throwable? = null): String {
        val where = if (step.isEmpty()) "" else "$step: "
        val why = thrown?.let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}".trim() }
            ?: summary(code, raw)
        val text = where + why
        return if (text.length > 300) text.substring(0, 300) else text
    }
}
