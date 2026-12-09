package com.netsage.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsage.app.diagnostic.probe.RequestTimingWaterfall
import com.netsage.app.diagnostic.probe.WaterfallPhase
import com.netsage.app.ui.theme.NetSageColors
import kotlin.math.max

@Composable
fun TimingWaterfallCard(
    waterfall: RequestTimingWaterfall,
    modifier: Modifier = Modifier,
) {
    val semantic = NetSageColors.current
    val totalSafe = max(1L, waterfall.totalMs)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "请求耗时瀑布流",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            waterfall.viaProxy -> "经由系统代理，TCP/TLS/TTFB 合并统计"
                            waterfall.redirected -> "首跳单连接拆解（含 ${waterfall.redirectCount} 次同域重定向）"
                            else -> "单连接 DNS → TCP → TLS → TTFB 精准拆解"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = semantic.indigoContainer) {
                    Text(
                        "${waterfall.totalMs} ms",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = semantic.onIndigoContainer,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (waterfall.viaProxy) {
                WaterfallBarRow(
                    label = "DNS 解析",
                    offsetMs = 0L,
                    durationMs = waterfall.dnsMs,
                    totalMs = totalSafe,
                    barColor = semantic.indigo,
                    sharePercent = waterfall.phaseSharePercent(waterfall.dnsMs),
                )
                WaterfallBarRow(
                    label = "代理响应",
                    offsetMs = waterfall.dnsMs,
                    durationMs = waterfall.ttfbMs,
                    totalMs = totalSafe,
                    barColor = semantic.warning,
                    sharePercent = waterfall.phaseSharePercent(waterfall.ttfbMs),
                )
            } else {
                val dnsStart = 0L
                val tcpStart = waterfall.dnsMs
                val tlsStart = tcpStart + waterfall.tcpMs
                val ttfbStart = tlsStart + (waterfall.tlsMs ?: 0L)

                WaterfallBarRow(
                    label = WaterfallPhase.DNS.label,
                    offsetMs = dnsStart,
                    durationMs = waterfall.dnsMs,
                    totalMs = totalSafe,
                    barColor = semantic.indigo,
                    sharePercent = waterfall.phaseSharePercent(waterfall.dnsMs),
                )
                WaterfallBarRow(
                    label = WaterfallPhase.TCP.label,
                    offsetMs = tcpStart,
                    durationMs = waterfall.tcpMs,
                    totalMs = totalSafe,
                    barColor = semantic.teal,
                    sharePercent = waterfall.phaseSharePercent(waterfall.tcpMs),
                )
                if (waterfall.tlsMs != null) {
                    WaterfallBarRow(
                        label = WaterfallPhase.TLS.label,
                        offsetMs = tlsStart,
                        durationMs = waterfall.tlsMs,
                        totalMs = totalSafe,
                        barColor = semantic.violet,
                        sharePercent = waterfall.phaseSharePercent(waterfall.tlsMs),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            WaterfallPhase.TLS.label,
                            modifier = Modifier.width(68.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "明文 HTTP 已跳过 TLS 握手",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                WaterfallBarRow(
                    label = WaterfallPhase.TTFB.label,
                    offsetMs = ttfbStart,
                    durationMs = waterfall.ttfbMs,
                    totalMs = totalSafe,
                    barColor = semantic.warning,
                    sharePercent = waterfall.phaseSharePercent(waterfall.ttfbMs),
                )
            }

            waterfall.dominantPhase?.let { dominant ->
                val dominantMs = when (dominant) {
                    WaterfallPhase.DNS -> waterfall.dnsMs
                    WaterfallPhase.TCP -> waterfall.tcpMs
                    WaterfallPhase.TLS -> waterfall.tlsMs ?: 0L
                    WaterfallPhase.TTFB -> waterfall.ttfbMs
                }
                val dominantPct = waterfall.phaseSharePercent(dominantMs)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.highlightSurface,
                    border = BorderStroke(1.dp, semantic.highlightBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "主要耗时瓶颈：${dominant.label}（${dominantMs} ms，占比 ${dominantPct}%）",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun WaterfallBarRow(
    label: String,
    offsetMs: Long,
    durationMs: Long,
    totalMs: Long,
    barColor: Color,
    sharePercent: Int,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            modifier = Modifier.width(68.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp),
        ) {
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius,
            )
            val startFraction = (offsetMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            val widthFraction = (durationMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f - startFraction)
            val minBarPx = if (durationMs > 0L) 6.dp.toPx() else 2.dp.toPx()
            val barLeft = size.width * startFraction
            val barWidth = max(minBarPx, size.width * widthFraction).coerceAtMost((size.width - barLeft).coerceAtLeast(0f))
            if (barWidth > 0f) {
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(barLeft, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius,
                )
            }
        }
        Text(
            "${durationMs}ms (${sharePercent}%)",
            modifier = Modifier.width(86.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
