package com.netsage.app.diagnostic.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTelemetryTest {
    @Test
    fun `classifies wifi RSSI into four engineering tiers and filters invalid values`() {
        assertEquals(RadioSignalTier.EXCELLENT, RadioSignalClassifier.classifyWifi(WifiRadioMetrics(rssiDbm = -50)))
        assertEquals(RadioSignalTier.GOOD, RadioSignalClassifier.classifyWifi(WifiRadioMetrics(rssiDbm = -64)))
        assertEquals(RadioSignalTier.FAIR, RadioSignalClassifier.classifyWifi(WifiRadioMetrics(rssiDbm = -72)))
        assertEquals(RadioSignalTier.POOR, RadioSignalClassifier.classifyWifi(WifiRadioMetrics(rssiDbm = -84)))
        assertEquals(RadioSignalTier.UNKNOWN, RadioSignalClassifier.classifyWifi(WifiRadioMetrics(rssiDbm = -127)))
        assertNull(RadioSignalClassifier.sanitizeDbm(Int.MAX_VALUE))
        assertEquals("5 GHz", RadioSignalClassifier.wifiBandLabel(5180))
        assertEquals("2.4 GHz", RadioSignalClassifier.wifiBandLabel(2437))
        assertEquals("6 GHz", RadioSignalClassifier.wifiBandLabel(6115))
    }

    @Test
    fun `classifies cellular RSRP and forces poor tier when SINR or RSRQ degrades`() {
        assertEquals(
            RadioSignalTier.EXCELLENT,
            RadioSignalClassifier.classifyCellular(CellularRadioMetrics(rsrpDbm = -82, rsrqDb = -7, sinrDb = 18)),
        )
        assertEquals(
            RadioSignalTier.POOR,
            RadioSignalClassifier.classifyCellular(CellularRadioMetrics(rsrpDbm = -115, rsrqDb = -10, sinrDb = 10)),
        )
        // Good RSRP but terrible SINR (strong co-channel interference) -> POOR
        assertEquals(
            RadioSignalTier.POOR,
            RadioSignalClassifier.classifyCellular(CellularRadioMetrics(rsrpDbm = -90, rsrqDb = -10, sinrDb = -2)),
        )
        // Good RSRP but terrible RSRQ -> POOR
        assertEquals(
            RadioSignalTier.POOR,
            RadioSignalClassifier.classifyCellular(CellularRadioMetrics(rsrpDbm = -92, rsrqDb = -17, sinrDb = 8)),
        )
    }

    @Test
    fun `emits weak and strong RF evidence lines and round trips degraded state`() {
        val weak = RadioTelemetry(
            permissionState = RadioPermissionState.GRANTED,
            signalTier = RadioSignalTier.POOR,
            wifi = WifiRadioMetrics(rssiDbm = -83, bandLabel = "5 GHz", linkSpeedMbps = 54),
        )
        val strong = RadioTelemetry(
            permissionState = RadioPermissionState.GRANTED,
            signalTier = RadioSignalTier.EXCELLENT,
            cellular = CellularRadioMetrics(networkGeneration = "5G NR", rsrpDbm = -80, sinrDb = 20),
        )
        val degraded = RadioTelemetry(
            permissionState = RadioPermissionState.DENIED_DEGRADED,
            signalTier = RadioSignalTier.UNKNOWN,
            summaryNote = "未授予权限，已降级运行",
        )

        assertTrue(RadioSignalClassifier.buildEvidenceLines(weak).single().contains("RF_SIGNAL_WEAK"))
        assertTrue(RadioSignalClassifier.buildEvidenceLines(strong).single().contains("RF_SIGNAL_STRONG"))
        assertTrue(RadioSignalClassifier.buildEvidenceLines(degraded).isEmpty())

        val restored = RadioTelemetry.parse(weak.toAttributeMap())
        requireNotNull(restored)
        assertEquals(RadioPermissionState.GRANTED, restored.permissionState)
        assertEquals(RadioSignalTier.POOR, restored.signalTier)
        assertEquals(-83, restored.wifi?.rssiDbm)
        assertEquals("5 GHz", restored.wifi?.bandLabel)
    }
}
