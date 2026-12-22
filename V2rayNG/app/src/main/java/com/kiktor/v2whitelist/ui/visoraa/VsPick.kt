package com.kiktor.v2whitelist.ui.visoraa

/**
 * Which server comes next, for the "Next Profile" button.
 *
 * No Android imports, so the rule can be unit-tested: walk the served order and wrap around. A list that
 * does not contain the current selection starts at the top instead of picking something unserved.
 */
object VsPick {
    fun next(current: String?, items: List<Pair<VsLink.Node, String>>): String? {
        if (items.isEmpty()) return null
        val at = items.indexOfFirst { it.second == current }
        return if (at < 0) items.first().second else items[(at + 1) % items.size].second
    }
}
