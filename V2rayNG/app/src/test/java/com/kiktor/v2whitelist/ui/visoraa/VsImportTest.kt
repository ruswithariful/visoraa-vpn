package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Test

/** Report VV-8: the QR/paste path has to tell "a server", "a subscription" and "not a VPN link" apart. */
class VsImportTest {

    @Test
    fun aServerConfigurationIsRecognised() {
        assertEquals(VsImport.CONFIG, VsImport.classify("vless://abc@1.2.3.4:443?security=reality#Germany"))
        assertEquals(VsImport.CONFIG, VsImport.classify("  vmess://eyJhZGQiOiIxLjIifQ==  "))
        assertEquals(VsImport.CONFIG, VsImport.classify("trojan://pass@host:443"))
    }

    @Test
    fun aSubscriptionIsRecognised() {
        assertEquals(VsImport.SUBSCRIPTION, VsImport.classify("https://example.com/sub/abc"))
        assertEquals(
            VsImport.SUBSCRIPTION,
            VsImport.classify("vless://a@1.1.1.1:443\nvless://b@2.2.2.2:443")
        )
    }

    @Test
    fun everythingElseIsRejectedInsteadOfImporting() {
        assertEquals(VsImport.INVALID, VsImport.classify(null))
        assertEquals(VsImport.INVALID, VsImport.classify(""))
        assertEquals(VsImport.INVALID, VsImport.classify("   "))
        assertEquals(VsImport.INVALID, VsImport.classify("hello world"))
        assertEquals(VsImport.INVALID, VsImport.classify("ftp://host/file"))
    }
}
