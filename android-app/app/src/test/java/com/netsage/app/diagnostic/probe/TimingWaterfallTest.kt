package com.netsage.app.diagnostic.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimingWaterfallTest {
    @Test
    fun `parses four stage HTTPS waterfall and identifies dominant bottleneck`() {
        val waterfall = RequestTimingWaterfall(
            dnsMs = 15L,
            tcpMs = 35L,
            tlsMs = 90L,
            ttfbMs = 60L,
            totalMs = 200L,
            redirected = true,
            redirectCount = 1,
            viaProxy = false,
        )

        val attrs = waterfall.toEvidenceMap() + mapOf("redirected" to "true", "redirectCount" to "1")
        val restored = parseTimingWaterfall(attrs)

        requireNotNull(restored)
        assertEquals(15L, restored.dnsMs)
        assertEquals(35L, restored.tcpMs)
        assertEquals(90L, restored.tlsMs)
        assertEquals(60L, restored.ttfbMs)
        assertEquals(200L, restored.totalMs)
        assertEquals(WaterfallPhase.TLS, restored.dominantPhase)
        assertEquals(45, restored.phaseSharePercent(90L))
        assertTrue(restored.redirected)
        assertEquals(1, restored.redirectCount)
        assertFalse(restored.viaProxy)
    }

    @Test
    fun `handles cleartext HTTP waterfall without TLS phase and proxy fallback`() {
        val httpOnly = RequestTimingWaterfall(
            dnsMs = 10L,
            tcpMs = 20L,
            tlsMs = null,
            ttfbMs = 70L,
            totalMs = 100L,
        )
        val restoredHttp = parseTimingWaterfall(httpOnly.toEvidenceMap())
        requireNotNull(restoredHttp)
        assertNull(restoredHttp.tlsMs)
        assertEquals(WaterfallPhase.TTFB, restoredHttp.dominantPhase)

        val proxied = RequestTimingWaterfall(
            dnsMs = 12L,
            tcpMs = 0L,
            tlsMs = 0L,
            ttfbMs = 188L,
            totalMs = 200L,
            viaProxy = true,
        )
        val restoredProxy = parseTimingWaterfall(proxied.toEvidenceMap())
        requireNotNull(restoredProxy)
        assertTrue(restoredProxy.viaProxy)
        assertNull(restoredProxy.dominantPhase)
    }
}
