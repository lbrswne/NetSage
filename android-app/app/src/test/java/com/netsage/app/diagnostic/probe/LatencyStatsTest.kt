package com.netsage.app.diagnostic.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LatencyStatsTest {
    @Test
    fun `computes min avg max IPDV jitter and RFC3550 jitter for clean samples`() {
        val samples = listOf(
            LatencySample(1, true, 20L),
            LatencySample(2, true, 40L),
            LatencySample(3, true, 30L),
            LatencySample(4, true, 50L),
        )

        val summary = computeLatencySummary("93.184.216.34", "IPV4", samples)

        assertEquals(4, summary.sent)
        assertEquals(4, summary.received)
        assertEquals(0.0, summary.lossPercent, 0.01)
        assertEquals(20L, summary.minMillis)
        assertEquals(35.0, summary.avgMillis!!, 0.01)
        assertEquals(50L, summary.maxMillis)
        // diffs: |40-20|=20, |30-40|=10, |50-30|=20 -> mean = 50/3 = 16.7
        assertEquals(16.7, summary.jitterMillis!!, 0.05)
        assertNotNull(summary.rfc3550JitterMillis)
        assertEquals(3.0, summary.rfc3550JitterMillis!!, 0.2)
    }

    @Test
    fun `handles partial packet loss and excludes failed probes from RTT stats`() {
        val samples = listOf(
            LatencySample(1, true, 100L),
            LatencySample(2, false, null, "SOCKET_TIMEOUT"),
            LatencySample(3, true, 160L),
            LatencySample(4, false, null, "CONNECTION_REFUSED"),
        )

        val summary = computeLatencySummary("192.0.2.1", "IPV4", samples)

        assertEquals(4, summary.sent)
        assertEquals(2, summary.received)
        assertEquals(50.0, summary.lossPercent, 0.01)
        assertEquals(100L, summary.minMillis)
        assertEquals(130.0, summary.avgMillis!!, 0.01)
        assertEquals(160L, summary.maxMillis)
        assertEquals(60.0, summary.jitterMillis!!, 0.01)
    }

    @Test
    fun `handles total loss and single sample boundaries`() {
        val allLost = computeLatencySummary(
            "192.0.2.2",
            "IPV4",
            listOf(
                LatencySample(1, false, null, "SOCKET_TIMEOUT"),
                LatencySample(2, false, null, "SOCKET_TIMEOUT"),
            ),
        )
        assertEquals(100.0, allLost.lossPercent, 0.01)
        assertNull(allLost.minMillis)
        assertNull(allLost.avgMillis)
        assertNull(allLost.jitterMillis)

        val single = computeLatencySummary("192.0.2.3", "IPV4", listOf(LatencySample(1, true, 42L)))
        assertEquals(0.0, single.lossPercent, 0.01)
        assertEquals(42L, single.minMillis)
        assertEquals(42.0, single.avgMillis!!, 0.01)
        assertNull(single.jitterMillis)
    }

    @Test
    fun `round trips latency summary through evidence attribute map`() {
        val original = computeLatencySummary(
            targetAddress = "2001:db8::1",
            addressFamily = "IPV6",
            samples = listOf(
                LatencySample(1, true, 18L),
                LatencySample(2, false, null, "TIMEOUT"),
                LatencySample(3, true, 32L),
            ),
        )

        val restored = parseLatencySummary(original.toEvidenceMap())

        requireNotNull(restored)
        assertEquals("2001:db8::1", restored.targetAddress)
        assertEquals("IPV6", restored.addressFamily)
        assertEquals(3, restored.sent)
        assertEquals(2, restored.received)
        assertEquals(33.3, restored.lossPercent, 0.05)
        assertEquals(18L, restored.minMillis)
        assertEquals(32L, restored.maxMillis)
        assertEquals(14.0, restored.jitterMillis!!, 0.05)
        assertEquals(false, restored.samples[1].success)
        assertEquals("TIMEOUT", restored.samples[1].errorCode)
    }
}
