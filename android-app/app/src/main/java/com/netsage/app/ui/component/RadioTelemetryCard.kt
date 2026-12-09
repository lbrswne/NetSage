package com.netsage.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsage.app.diagnostic.probe.RadioPermissionState
import com.netsage.app.diagnostic.probe.RadioSignalTier
import com.netsage.app.diagnostic.probe.RadioTelemetry
import com.netsage.app.ui.theme.NetSageColors

@Composable
fun RadioTelemetryCard(
    telemetry: RadioTelemetry,
    modifier: Modifier = Modifier,
) {
    val semantic = NetSageColors.current
    val (badgeBg, badgeFg, activeBars, barColor) = when (telemetry.signalTier) {
        RadioSignalTier.EXCELLENT -> Quadruple(semantic.healthyContainer, semantic.onHealthyContainer, 4, semantic.healthy)
        RadioSignalTier.GOOD -> Quadruple(semantic.healthyContainer, semantic.onHealthyContainer, 3, semantic.healthy)
        RadioSignalTier.FAIR -> Quadruple(semantic.warningContainer, semantic.onWarningContainer, 2, semantic.warning)
        RadioSignalTier.POOR -> Quadruple(semantic.dangerContainer, semantic.onDangerContainer, 1, semantic.danger)
        RadioSignalTier.UNKNOWN -> Quadruple(semantic.neutralContainer, semantic.neutral, 0, semantic.neutral)
    }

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
                        "空口射频信号健康度",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            telemetry.wifi != null -> "Wi-Fi 无线空口"
                            telemetry.cellular != null -> "蜂窝移动空口"
                            else -> "非无线或降级模式"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SignalBarsIndicator(activeBars = activeBars, activeColor = barColor)
                    Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                        Text(
                            telemetry.signalTier.label,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = badgeFg,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            telemetry.wifi?.let { w ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioMetricTile("RSSI", w.rssiDbm?.let { "${it} dBm" } ?: "--", barColor, Modifier.weight(1f))
                    RadioMetricTile("频段", w.bandLabel ?: "--", semantic.indigo, Modifier.weight(1f))
                    RadioMetricTile(
                        "协商速率",
                        w.linkSpeedMbps?.let { "${it} Mbps" } ?: "--",
                        semantic.teal,
                        Modifier.weight(1f),
                    )
                }
                if (w.wifiStandard != null || w.rxLinkSpeedMbps != null) {
                    val extras = buildList {
                        w.wifiStandard?.let { add("协议标准：$it") }
                        w.rxLinkSpeedMbps?.let { add("下行协商：${it} Mbps") }
                        w.frequencyMhz?.let { add("信道频率：${it} MHz") }
                    }
                    Text(
                        extras.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            telemetry.cellular?.let { c ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioMetricTile("制式", c.networkGeneration ?: "蜂窝", semantic.indigo, Modifier.weight(1f))
                    RadioMetricTile("RSRP", c.rsrpDbm?.let { "${it} dBm" } ?: "--", barColor, Modifier.weight(1f))
                    RadioMetricTile("SINR", c.sinrDb?.let { "${it} dB" } ?: "--", semantic.teal, Modifier.weight(1f))
                    RadioMetricTile("RSRQ", c.rsrqDb?.let { "${it} dB" } ?: "--", semantic.violet, Modifier.weight(1f))
                }
            }

            telemetry.summaryNote?.takeIf(String::isNotBlank)?.let { note ->
                val noteBg = if (telemetry.permissionState == RadioPermissionState.DENIED_DEGRADED) {
                    semantic.warningContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
                val noteFg = if (telemetry.permissionState == RadioPermissionState.DENIED_DEGRADED) {
                    semantic.onWarningContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(shape = RoundedCornerShape(12.dp), color = noteBg, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        note,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = noteFg,
                    )
                }
            }
        }
    }
}

@Composable
private fun SignalBarsIndicator(activeBars: Int, activeColor: Color) {
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(7.dp, 11.dp, 15.dp, 19.dp).forEachIndexed { idx, height ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (idx < activeBars) activeColor else inactiveColor),
            )
        }
    }
}

@Composable
private fun RadioMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
