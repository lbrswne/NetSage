package com.netsage.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.netsage.app.diagnostic.probe.CertificateChainNode
import com.netsage.app.diagnostic.probe.TlsChainInspection
import com.netsage.app.ui.theme.NetSageColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TlsCertificateChainCard(
    inspection: TlsChainInspection,
    modifier: Modifier = Modifier,
) {
    val semantic = NetSageColors.current
    var expandedChain by remember(inspection) { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "TLS 协议与证书链解析",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "证书链深度 ${inspection.chain.size} 级",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val (badgeText, badgeBg, badgeFg) = if (inspection.hostnameVerified) {
                    Triple("主机名校验通过", semantic.healthyContainer, semantic.onHealthyContainer)
                } else {
                    Triple("主机名不匹配", semantic.dangerContainer, semantic.onDangerContainer)
                }
                Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                    Text(
                        badgeText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = badgeFg,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (inspection.protocol.isNotBlank()) {
                    TlsPill(inspection.protocol, semantic.indigoContainer, semantic.onIndigoContainer)
                }
                TlsPill(
                    "ALPN: ${inspection.alpnProtocol ?: "未协商"}",
                    semantic.neutralContainer,
                    MaterialTheme.colorScheme.onSurface,
                )
                if (inspection.expiringSoon) {
                    TlsPill("证书临期预警", semantic.warningContainer, semantic.onWarningContainer)
                }
            }

            if (inspection.cipherSuite.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "CipherSuite: ${inspection.cipherSuite}",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (inspection.chain.isNotEmpty()) {
                val visibleNodes = if (expandedChain) inspection.chain else inspection.chain.take(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visibleNodes.forEachIndexed { idx, node ->
                        CertificateNodeView(
                            node = node,
                            indentLevel = idx,
                            isLast = idx == visibleNodes.lastIndex,
                        )
                    }
                }
                if (inspection.chain.size > 2) {
                    TextButton(
                        onClick = { expandedChain = !expandedChain },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(if (expandedChain) "收起完整证书链" else "展开全部 ${inspection.chain.size} 级证书链")
                    }
                }
            }
        }
    }
}

@Composable
private fun TlsPill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}

@Composable
private fun CertificateNodeView(
    node: CertificateChainNode,
    indentLevel: Int,
    isLast: Boolean,
) {
    val semantic = NetSageColors.current
    val (daysBg, daysFg, daysText) = when {
        node.daysRemaining < 0L -> Triple(semantic.dangerContainer, semantic.onDangerContainer, "已过期")
        node.daysRemaining <= TlsChainInspection.EXPIRING_SOON_THRESHOLD_DAYS ->
            Triple(semantic.warningContainer, semantic.onWarningContainer, "剩余 ${node.daysRemaining} 天")
        else -> Triple(semantic.healthyContainer, semantic.onHealthyContainer, "剩余 ${node.daysRemaining} 天")
    }
    val nodeDotColor = when (node.index) {
        0 -> semantic.indigo
        else -> if (node.selfSigned) semantic.healthy else semantic.violet
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (indentLevel * 10).dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(nodeDotColor),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .size(width = 2.dp, height = 28.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }

        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        node.role,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = nodeDotColor,
                    )
                    if (node.daysRemaining >= -36500L && node.notAfterIso.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(999.dp), color = daysBg) {
                            Text(
                                daysText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = daysFg,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Text(
                    "CN: ${node.subjectCn.ifBlank { node.subjectDn }}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "签发者：${node.issuerCn.ifBlank { node.issuerDn }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (node.publicKeySummary.isNotBlank() || node.signatureAlgorithm.isNotBlank()) {
                    Text(
                        listOf(node.publicKeySummary, node.signatureAlgorithm)
                            .filter(String::isNotBlank)
                            .joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (node.sanEntries.isNotEmpty()) {
                    val sanSuffix = if (node.totalSanCount > node.sanEntries.size) {
                        " (+${node.totalSanCount - node.sanEntries.size})"
                    } else {
                        ""
                    }
                    Text(
                        "SAN: ${node.sanEntries.take(4).joinToString(", ")}$sanSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (node.sha256Fingerprint.isNotBlank()) {
                    Text(
                        "SHA-256: ${node.sha256Fingerprint.take(35)}…",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
