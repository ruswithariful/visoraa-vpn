package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screen shows [VsFailure] output when a call fails; a wrong message was part of the reported
 * "stuck on Registering" bug report, so the shapes are pinned here.
 */
class VsFailureTest {

    @Test
    fun offlineAnswerIsReportedAsNetworkError() {
        val text = VsFailure.summary(0, "")
        assertTrue("offline must not look like a server error: $text", text.startsWith("network error"))
    }

    @Test
    fun paywallAnswerIsReportedAsSubscriptionRequired() {
        assertEquals("HTTP 402 subscription required", VsFailure.summary(402, "{\"error\":\"subscription required\"}"))
    }

    @Test
    fun serverMessageIsExtractedFromJson() {
        assertEquals("device_id required", VsFailure.body("{\"error\":\"device_id required\"}"))
    }

    @Test
    fun serverMessageIsPrefixedWithTheStatusCode() {
        assertEquals("HTTP 400 — device_id required", VsFailure.summary(400, "{\"error\":\"device_id required\"}"))
    }

    @Test
    fun plainTextBodyIsKeptAndTrimmed() {
        assertEquals("bad gateway", VsFailure.body("  bad gateway  "))
    }

    @Test
    fun longBodyIsTruncated() {
        val text = VsFailure.body("{\"error\":\"" + "x".repeat(400) + "\"}")
        assertTrue("body must be capped, was ${text.length}", text.length <= VsFailure.MAX_BODY + 1)
    }

    @Test
    fun bodyWithNewlinesStaysOneLine() {
        val text = VsFailure.body("{\"error\":\"first\nsecond\"}")
        assertTrue("a detail line must stay a single line: $text", !text.contains("\n"))
    }

    @Test
    fun thrownExceptionBeatsTheStatusCode() {
        val text = VsFailure.line("link", 0, "", IllegalStateException("no link code: HTTP 500"))
        assertTrue("the exception must be visible: $text", text.contains("IllegalStateException"))
        assertTrue("the step must be visible: $text", text.startsWith("link: "))
    }

    @Test
    fun successCodeIsNotDressedUpAsAnError() {
        assertEquals("HTTP 200", VsFailure.summary(200, "{\"token\":\"x\"}"))
    }
}
