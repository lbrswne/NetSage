package com.netsage.app.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.netsage.app.diagnostic.probe.CertificateChainNode
import com.netsage.app.diagnostic.probe.LatencySample
import com.netsage.app.diagnostic.probe.RadioPermissionState
import com.netsage.app.diagnostic.probe.RadioSignalTier
import com.netsage.app.diagnostic.probe.RadioTelemetry
import com.netsage.app.diagnostic.probe.RequestTimingWaterfall
import com.netsage.app.diagnostic.probe.TlsChainInspection
import com.netsage.app.diagnostic.probe.WifiRadioMetrics
import com.netsage.app.diagnostic.probe.computeLatencySummary
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiagnosticResultScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun deletingResultRequiresConfirmationAndCancelKeepsSession() {
        var deleteCalls = 0
        composeRule.setContent {
            DiagnosticResultScreen(
                session = DiagnosticSessionUi(
                    id = "session-1",
                    createdAt = 0L,
                    mode = "快速体检",
                    target = "result.example",
                    networkLines = emptyList(),
                    probes = emptyList(),
                    hypotheses = emptyList(),
                ),
                isRetesting = false,
                retestProgress = "",
                onBack = {}, onRetest = {}, onExportMarkdown = {}, onExportJson = {}, onShare = {},
                onDelete = { deleteCalls++ },
            )
        }

        composeRule.onNodeWithText("删除本地会话").performScrollTo().performClick()
        composeRule.onNodeWithText("将删除会话「result.example」，删除后无法恢复。").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, deleteCalls) }

        composeRule.onNodeWithText("取消").performClick()
        composeRule.runOnIdle { assertEquals(0, deleteCalls) }

        composeRule.onNodeWithText("删除本地会话").performScrollTo().performClick()
        composeRule.onNodeWithText("确认删除").performClick()
        composeRule.runOnIdle { assertEquals(1, deleteCalls) }
    }

    @Test
    fun resultSharingRequiresPrivacyConfirmation() {
        var shareCalls = 0
        composeRule.setContent {
            DiagnosticResultScreen(
                session = DiagnosticSessionUi(
                    id = "session-2",
                    createdAt = 0L,
                    mode = "日志诊断",
                    target = "本地日志",
                    networkLines = emptyList(),
                    probes = emptyList(),
                    hypotheses = emptyList(),
                ),
                isRetesting = false,
                retestProgress = "",
                onBack = {}, onRetest = {}, onExportMarkdown = {}, onExportJson = {},
                onShare = { shareCalls++ }, onDelete = {},
            )
        }

        composeRule.onNodeWithText("通过系统分享").performScrollTo().performClick()
        composeRule.onNodeWithText("分享完整诊断报告？").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, shareCalls) }

        composeRule.onNodeWithText("取消").performClick()
        composeRule.runOnIdle { assertEquals(0, shareCalls) }

        composeRule.onNodeWithText("通过系统分享").performScrollTo().performClick()
        composeRule.onNodeWithText("继续分享").performClick()
        composeRule.runOnIdle { assertEquals(1, shareCalls) }
    }

    @Test
    fun resultScreenRendersRadioWaveformWaterfallAndTlsChainCards() {
        val session = DiagnosticSessionUi(
            id = "session-v03",
            createdAt = 1_700_000_000_000L,
            mode = "快速体检",
            target = "https://example.com:443",
            networkLines = emptyList(),
            probes = emptyList(),
            hypotheses = listOf(
                HypothesisUi(
                    title = "本次检测未发现已知高优先级异常",
                    priority = "P4 低优先级 · 证据有限",
                    score = 20,
                    matchedEvidence = listOf("全部步骤正常"),
                    conflictingEvidence = emptyList(),
                    actions = listOf("保持监控"),
                ),
            ),
            radio = RadioTelemetry(
                permissionState = RadioPermissionState.GRANTED,
                signalTier = RadioSignalTier.GOOD,
                wifi = WifiRadioMetrics(rssiDbm = -61, bandLabel = "5 GHz", linkSpeedMbps = 433),
            ),
            latencySummary = computeLatencySummary(
                "93.184.216.34",
                "IPV4",
                listOf(LatencySample(1, true, 22L), LatencySample(2, true, 29L), LatencySample(3, true, 25L)),
            ),
            waterfall = RequestTimingWaterfall(dnsMs = 14L, tcpMs = 26L, tlsMs = 48L, ttfbMs = 38L, totalMs = 126L),
            tlsChain = TlsChainInspection(
                protocol = "TLSv1.3",
                cipherSuite = "TLS_AES_256_GCM_SHA384",
                alpnProtocol = "h2",
                hostnameVerified = true,
                expiringSoon = false,
                chain = listOf(
                    CertificateChainNode(
                        index = 0,
                        role = "Leaf 终端证书",
                        subjectCn = "example.com",
                        subjectDn = "CN=example.com",
                        issuerCn = "DigiCert Global G2 TLS RSA SHA256 2020 CA1",
                        issuerDn = "CN=DigiCert Global G2 TLS RSA SHA256 2020 CA1",
                        sanEntries = listOf("example.com"),
                        totalSanCount = 1,
                        publicKeySummary = "RSA 2048-bit",
                        signatureAlgorithm = "SHA256withRSA",
                        notBeforeIso = "2026-01-01T00:00:00Z",
                        notAfterIso = "2027-01-01T00:00:00Z",
                        daysRemaining = 120L,
                        sha256Fingerprint = "AA:BB:CC:DD:EE:FF",
                        selfSigned = false,
                    ),
                ),
            ),
            statusBadge = "链路健康",
        )

        composeRule.setContent {
            DiagnosticResultScreen(
                session = session,
                isRetesting = false,
                retestProgress = "",
                onBack = {}, onRetest = {}, onExportMarkdown = {}, onExportJson = {}, onShare = {}, onDelete = {},
            )
        }

        val list = composeRule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("空口射频信号健康度"))
        composeRule.onNodeWithText("空口射频信号健康度").assertIsDisplayed()
        list.performScrollToNode(hasText("链路延迟抖动与丢包"))
        composeRule.onNodeWithText("链路延迟抖动与丢包").assertIsDisplayed()
        list.performScrollToNode(hasText("请求耗时瀑布流"))
        composeRule.onNodeWithText("请求耗时瀑布流").assertIsDisplayed()
        list.performScrollToNode(hasText("TLS 协议与证书链解析"))
        composeRule.onNodeWithText("TLS 协议与证书链解析").assertIsDisplayed()
    }
}
