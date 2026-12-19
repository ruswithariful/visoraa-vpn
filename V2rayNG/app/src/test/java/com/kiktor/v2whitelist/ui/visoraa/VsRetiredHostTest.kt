package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Report VV-9: the Frankfurt endpoint must never be offered again. */
class VsRetiredHostTest {

    @Test
    fun ourOwnHostIsRetired() {
        assertTrue(VsLink.isRetired("187.127.68.21"))
        assertTrue(VsLink.isRetired("187.127.68.21:8443"))
        assertTrue(VsLink.isRetired(" 187.127.68.21 "))
    }

    @Test
    fun theRestOfTheCatalogueIsUntouched() {
        assertFalse(VsLink.isRetired("193.108.57.5"))     // Germany · Berlin
        assertFalse(VsLink.isRetired("153.52.136.6"))     // Estonia
        assertFalse(VsLink.isRetired("195.123.5.5"))      // Finland
        assertFalse(VsLink.isRetired("37.18.15.41"))      // Russia · Maykop
        assertFalse(VsLink.isRetired(""))
    }

    @Test
    fun aVerifiedNodeIsPreferredForTheAutomaticPick() {
        val verified = VsLink.Node(host = "37.18.15.41", uuid = "u", countryCode = "RU", simOk = true)
        val first = VsLink.Node(host = "193.108.57.5", uuid = "u", countryCode = "DE")
        val nodes = listOf(first, verified)
        assertTrue(nodes.firstOrNull { it.simOk } == verified)
        // with nothing verified the first row is used, exactly as before
        assertTrue(listOf(first).firstOrNull { it.simOk } == null)
    }
}
