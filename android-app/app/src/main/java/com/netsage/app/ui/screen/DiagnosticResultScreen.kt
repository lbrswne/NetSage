package com.netsage.app.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsage.app.diagnostic.probe.LatencySummary
import com.netsage.app.diagnostic.probe.RadioTelemetry
import com.netsage.app.diagnostic.probe.RequestTimingWaterfall
import com.netsage.app.diagnostic.probe.TlsChainInspection
import com.netsage.app.ui.component.LatencyWaveformCard
import com.netsage.app.ui.component.RadioTelemetryCard
import com.netsage.app.ui.component.TimingWaterfallCard
import com.netsage.app.ui.component.TlsCertificateChainCard
import com.netsage.app.ui.theme.NetSageColors
import com.netsage.app.ui.theme.NetSageHeroGradient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProbeResultUi(
    val title: String,
    val role: String = "主目标",
    val target: String,
    val status: String,
    val durationMs: Long,
    val evidence: List<String>,
    val error: String? = null,
)

data class HypothesisUi(
    val title: String,
    val priority: String,
    val score: Int,
    val matchedEvidence: List<String>,
    val conflictingEvidence: List<String>,
    val actions: List<String>,
)

data class DiagnosticSessionUi(
    val id: String,
    val createdAt: Long,
    val mode: String,
    val target: String,
    val networkLines: List<String>,
    val probes: List<ProbeResultUi>,
    val hypotheses: List<HypothesisUi>,
    val comparisonLines: List<String> = emptyList(),
    val referenceTarget: String? = null,
    val referenceSummary: String? = null,
    val tcpLines: List<String> = emptyList(),
    val radio: RadioTelemetry? = null,
    val latencySummary: LatencySummary? = null,
    val waterfall: RequestTimingWaterfall? = null,
    val tlsChain: TlsChainInspection? = null,
    val statusBadge: String = "",
)

@Composable
private fun probeStatusStyle(status: String): Triple<Color, Color, Color> {
    val semantic = NetSageColors.current
    return when (status.uppercase()) {
        "SUCCESS", "PASSED", "正常" -> Triple(semantic.healthy, semantic.healthyContainer, semantic.onHealthyContainer)
        "SKIPPED", "CANCELLED", "跳过" -> Triple(semantic.neutral, semantic.neutralContainer, semantic.neutral)
        "WARNING" -> Triple(semantic.warning, semantic.warningContainer, semantic.onWarningContainer)
        else -> Triple(semantic.danger, semantic.dangerContainer, semantic.onDangerContainer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticResultScreen(
    session: DiagnosticSessionUi,
    isRetesting: Boolean,
    retestProgress: String,
    onBack: () -> Unit,
    onRetest: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = NetSageColors.current
    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(session.createdAt))
    var showTechnicalDetails by remember(session.id) { mutableStateOf(false) }
    var showDeleteConfirm by remember(session.id) { mutableStateOf(false) }
    var showShareConfirm by remember(session.id) { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("确认删除本地会话？") },
            text = { Text("将删除会话「${session.target}」，删除后无法恢复。") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) { Text("确认删除") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }
    if (showShareConfirm) {
        SharePrivacyDialog(
            onDismiss = { showShareConfirm = false },
            onConfirm = {
                showShareConfirm = false
                onShare()
            },
        )
    }

    val topHypothesis = session.hypotheses.firstOrNull()
    val conclusionAccent = when {
        session.statusBadge.contains("健康") -> semantic.healthy
        (topHypothesis?.score ?: 0) >= 100 -> semantic.danger
        (topHypothesis?.score ?: 0) >= 75 -> semantic.warning
        else -> semantic.indigo
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            OutlinedButton(onClick = onBack, enabled = !isRetesting) { Text("返回") }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.background(NetSageHeroGradient).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "NETSAGE · DIAGNOSTIC SESSION",
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (session.statusBadge.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = conclusionAccent.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    session.statusBadge,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Text("本地诊断结果", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${session.mode} · ${session.target}",
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(time, color = Color.White.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // 1. Core Conclusion Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, conclusionAccent.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(conclusionAccent)
                        )
                        Text("本次结论", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        topHypothesis?.title ?: "本次尚无诊断假设",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    topHypothesis?.matchedEvidence?.firstOrNull()?.let {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "关键证据：$it",
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text("建议下一步", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = semantic.indigo)
                    Text(
                        topHypothesis?.actions?.firstOrNull() ?: "查看下方技术详情并补充故障信息。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        // 2. Module B: Radio RF Health Card
        session.radio?.let { radio ->
            item(key = "radio-${session.id}") {
                RadioTelemetryCard(telemetry = radio)
            }
        }

        // 3. Module A: Latency Jitter & Loss Canvas Waveform Card
        session.latencySummary?.takeIf { it.sent >= 2 }?.let { summary ->
            item(key = "waveform-${session.id}") {
                LatencyWaveformCard(summary = summary)
            }
        }

        // 4. Module C: Request Timing Waterfall Card (DNS -> TCP -> TLS -> TTFB)
        session.waterfall?.let { waterfall ->
            item(key = "waterfall-${session.id}") {
                TimingWaterfallCard(waterfall = waterfall)
            }
        }

        // 5. Module C: TLS Protocol & Certificate Chain Tree Card
        session.tlsChain?.let { tlsChain ->
            item(key = "tls-chain-${session.id}") {
                TlsCertificateChainCard(inspection = tlsChain)
            }
        }

        session.referenceSummary?.let { summary ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.highlightSurface),
                    border = BorderStroke(1.dp, semantic.highlightBorder),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("主目标与对照目标", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("对照：${session.referenceTarget.orEmpty()}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        val dnsProbes = session.probes.filter { it.title == "DNS" }
        if (dnsProbes.isNotEmpty()) {
            item {
                EvidenceSection(
                    "DNS 解析详情",
                    dnsProbes.flatMap { probe -> listOf("${probe.role} · ${probe.target}") + probe.evidence } +
                        "解析结果只反映本次查询，不能单独证明目标服务可达。",
                )
            }
        }
        if (session.tcpLines.isNotEmpty()) {
            item {
                EvidenceSection("IPv4 / IPv6 TCP 建连", session.tcpLines + "多样本采样结果见上方延迟波形图；单次采样仅反映瞬时可达性。")
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Text(
                    "结果由本机规则和本次探测证据生成。规则分数用于排序，不代表统计概率；日志与结果未上传给 NetSage。",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 6. Collapsible Technical Details
        item {
            OutlinedButton(
                onClick = { showTechnicalDetails = !showTechnicalDetails },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (showTechnicalDetails) "收起技术详情" else "查看检测证据与其他假设")
            }
        }
        if (showTechnicalDetails && session.networkLines.isNotEmpty()) {
            item {
                EvidenceSection("当前网络快照", session.networkLines)
            }
        }
        if (showTechnicalDetails) item {
            Text("检测时间线", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (showTechnicalDetails && session.probes.isEmpty()) {
            item { Text("本次为纯日志诊断，没有执行主动探测。", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else if (showTechnicalDetails) {
            session.probes.forEachIndexed { index, probe ->
                item(key = "probe-${session.id}-$index") {
                    val (accent, badgeBg, badgeFg) = probeStatusStyle(probe.status)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${index + 1}. ${probe.role} · ${probe.title}", fontWeight = FontWeight.Bold)
                                Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                                    Text(
                                        probe.status,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        color = badgeFg,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Text(probe.target, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("耗时 ${probe.durationMs} ms", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = accent)
                            probe.evidence.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                            probe.error?.takeIf { it.isNotBlank() }?.let {
                                Text("异常：$it", style = MaterialTheme.typography.bodySmall, color = semantic.danger)
                            }
                        }
                    }
                }
            }
        }
        if (showTechnicalDetails) item {
            Text("Top 3 诊断假设", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (showTechnicalDetails) session.hypotheses.forEachIndexed { index, item ->
            item(key = "hypothesis-${session.id}-$index") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("${index + 1}. ${item.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(onClick = {}, label = { Text(item.priority) })
                            AssistChip(onClick = {}, label = { Text("规则分数 ${item.score}") })
                        }
                        if (item.matchedEvidence.isNotEmpty()) {
                            Text("匹配证据", style = MaterialTheme.typography.labelLarge, color = semantic.indigo)
                            item.matchedEvidence.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                        if (item.conflictingEvidence.isNotEmpty()) {
                            Text("冲突或反向证据", style = MaterialTheme.typography.labelLarge, color = semantic.warning)
                            item.conflictingEvidence.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                        Text("修复步骤", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        item.actions.forEachIndexed { actionIndex, action ->
                            Text(
                                "${actionIndex + 1}. $action",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        if (session.comparisonLines.isNotEmpty()) {
            val changedNetworkWarning = session.comparisonLines.firstOrNull()?.takeIf { it.startsWith("⚠ 网络环境已变化") }
            if (changedNetworkWarning != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = semantic.dangerContainer),
                    ) {
                        Text(
                            changedNetworkWarning,
                            modifier = Modifier.padding(16.dp),
                            color = semantic.onDangerContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            item { EvidenceSection("修复后复测对比", if (changedNetworkWarning == null) session.comparisonLines else session.comparisonLines.drop(1)) }
        }

        item {
            if (isRetesting) {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                        Column {
                            Text("正在复测", fontWeight = FontWeight.SemiBold)
                            Text(retestProgress, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                Button(
                    onClick = onRetest,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = session.probes.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("修复后复测", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedButton(onClick = onExportMarkdown, modifier = Modifier.weight(1f)) { Text("导出 Markdown") }
                    OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f)) { Text("导出 JSON") }
                }
                OutlinedButton(onClick = { showShareConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("通过系统分享") }
                OutlinedButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("删除本地会话") }
            }
        }
    }
}

@Composable
private fun EvidenceSection(title: String, lines: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
