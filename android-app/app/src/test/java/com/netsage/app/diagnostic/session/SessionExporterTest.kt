package com.netsage.app.diagnostic.session

import com.netsage.app.diagnostic.probe.LatencySample
import com.netsage.app.diagnostic.probe.RadioPermissionState
import com.netsage.app.diagnostic.probe.RadioSignalTier
import com.netsage.app.diagnostic.probe.RadioTelemetry
import com.netsage.app.diagnostic.probe.RequestTimingWaterfall
import com.netsage.app.diagnostic.probe.WifiRadioMetrics
import com.netsage.app.diagnostic.probe.computeLatencySummary
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExporterTest {
    @Test
    fun `markdown report includes radio latency waterfall and tls sections`() {
        val radio = RadioTelemetry(
            permissionState = RadioPermissionState.GRANTED,
            signalTier = RadioSignalTier.GOOD,
            wifi = WifiRadioMetrics(rssiDbm = -62, bandLabel = "5 GHz", linkSpeedMbps = 433),
        )
        val latency = computeLatencySummary(
            "93.184.216.34",
            "IPV4",
            listOf(LatencySample(1, true, 24L), LatencySample(2, true, 36L)),
        )
        val waterfall = RequestTimingWaterfall(dnsMs = 12L, tcpMs = 28L, tlsMs = 45L, ttfbMs = 35L, totalMs = 120L)

        val session = DiagnosticSession(
            id = "s-v03",
            mode = DiagnosticSessionMode.QUICK_CHECKUP,
            status = DiagnosticSessionStatus.COMPLETED,
            targetHost = "example.com",
            targetPort = 443,
            targetScheme = "https",
            networkSnapshot = NetworkSnapshot(
                connected = true,
                transport = NetworkTransport.WIFI,
                attributes = radio.toAttributeMap(),
            ),
            observations = listOf(
                ProbeObservation(type = ProbeType.TCP, status = ProbeStatus.SUCCESS, attributes = latency.toEvidenceMap()),
                ProbeObservation(type = ProbeType.HTTP, status = ProbeStatus.SUCCESS, attributes = waterfall.toEvidenceMap()),
                ProbeObservation(
                    type = ProbeType.TLS,
                    status = ProbeStatus.SUCCESS,
                    attributes = mapOf(
                        "protocol" to "TLSv1.3",
                        "cipherSuite" to "TLS_AES_256_GCM_SHA384",
                        "alpn" to "h2",
                        "subject" to "CN=example.com",
                        "issuer" to "CN=DigiCert CA",
                    ),
                ),
            ),
        )

        val markdown = SessionExporter().toMarkdown(session)

        assertTrue(markdown.contains("## 网络快照与空口射频"))
        assertTrue(markdown.contains("Wi-Fi RSSI=-62dBm"))
        assertTrue(markdown.contains("## 延迟抖动与丢包统计"))
        assertTrue(markdown.contains("24 / 30.0 / 36 ms"))
        assertTrue(markdown.contains("## 请求耗时瀑布流"))
        assertTrue(markdown.contains("TLS `45 ms`"))
        assertTrue(markdown.contains("## TLS 协议与证书链"))
        assertTrue(markdown.contains("ALPN：`h2`"))
    }
}
