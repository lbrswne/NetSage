package com.netsage.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsage.app.diagnostic.probe.LatencySummary
import com.netsage.app.ui.theme.NetSageColors
import java.util.Locale
import kotlin.math.max

@Composable
fun LatencyWaveformCard(
    summary: LatencySummary,
    modifier: Modifier = Modifier,
) {
    val semantic = NetSageColors.current
    val (statusLabel, statusBg, statusFg) = when {
        summary.lossPercent >= 20.0 || summary.received == 0 ->
            Triple("丢包严重", semantic.dangerContainer, semantic.onDangerContainer)
        summary.lossPercent > 0.0 || (summary.jitterMillis ?: 0.0) >= 30.0 || (summary.avgMillis ?: 0.0) >= 250.0 ->
            Triple("链路波动", semantic.warningContainer, semantic.onWarningContainer)
        else ->
            Triple("稳定", semantic.healthyContainer, semantic.onHealthyContainer)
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        "链路延迟抖动与丢包",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (summary.targetAddress.isNotBlank()) {
                        Text(
                            "${summary.addressFamily} · ${summary.targetAddress}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(999.dp), color = statusBg) {
                    Text(
                        statusLabel,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = statusFg,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KpiMiniTile(
                    label = "Min / Avg / Max",
                    value = if (summary.received > 0) {
                        "${summary.minMillis}/${formatOneDecimal(summary.avgMillis)}/${summary.maxMillis} ms"
                    } else {
                        "无响应"
                    },
                    accent = semantic.indigo,
                    modifier = Modifier.weight(1.45f),
                )
                KpiMiniTile(
                    label = "抖动 IPDV",
                    value = summary.jitterMillis?.let { "${formatOneDecimal(it)} ms" } ?: "--",
                    accent = if ((summary.jitterMillis ?: 0.0) >= 30.0) semantic.warning else semantic.teal,
                    modifier = Modifier.weight(1f),
                )
                KpiMiniTile(
                    label = "丢包率",
                    value = "${formatOneDecimal(summary.lossPercent)}%",
                    accent = when {
                        summary.lossPercent >= 20.0 -> semantic.danger
                        summary.lossPercent > 0.0 -> semantic.warning
                        else -> semantic.healthy
                    },
                    modifier = Modifier.weight(0.95f),
                )
            }

            LatencyWaveformCanvas(
                summary = summary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp),
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    "采样成功 ${summary.received}/${summary.sent}" +
                        (summary.rfc3550JitterMillis?.let { " · RFC3550 J=${formatOneDecimal(it)} ms" }.orEmpty()),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "阈值色标：绿 < 100ms · 橙 100~250ms · 红 > 250ms / 丢包",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun KpiMiniTile(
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
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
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

@Composable
private fun LatencyWaveformCanvas(
    summary: LatencySummary,
    modifier: Modifier = Modifier,
) {
    val semantic = NetSageColors.current
    val samples = summary.samples
    val rawMax = summary.maxMillis ?: 100L
    val yMax = max(20.0, (rawMax * 1.25)).toFloat()
    val avgMs = summary.avgMillis?.toFloat()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text("${yMax.toInt()}ms", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = labelColor)
                Text("${(yMax / 2f).toInt()}ms", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = labelColor)
                Text("0ms", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = labelColor)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    if (width <= 0f || height <= 0f || samples.isEmpty()) return@Canvas

                    // Horizontal reference grid lines
                    listOf(0f, 0.5f, 1f).forEach { fraction ->
                        val y = height * fraction
                        drawLine(
                            color = semantic.chartGrid,
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    // Dashed Avg reference line
                    if (avgMs != null) {
                        val avgY = (height * (1f - (avgMs / yMax).coerceIn(0f, 1f)))
                        drawLine(
                            color = semantic.indigo.copy(alpha = 0.55f),
                            start = Offset(0f, avgY),
                            end = Offset(width, avgY),
                            strokeWidth = 1.25.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                        )
                    }

                    val stepX = if (samples.size <= 1) 0f else width / (samples.size - 1).toFloat()
                    val points = samples.mapIndexed { idx, sample ->
                        val x = if (samples.size == 1) width / 2f else idx * stepX
                        val y = if (sample.success && sample.rttMillis != null) {
                            height * (1f - (sample.rttMillis.toFloat() / yMax).coerceIn(0f, 1f))
                        } else {
                            null
                        }
                        Triple(x, y, sample)
                    }

                    // Draw contiguous segments (breaks cleanly across lost samples)
                    var segment = mutableListOf<Offset>()
                    fun flushSegment() {
                        if (segment.size >= 2) {
                            val linePath = Path().apply {
                                moveTo(segment.first().x, segment.first().y)
                                for (i in 1 until segment.size) {
                                    lineTo(segment[i].x, segment[i].y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(linePath)
                                lineTo(segment.last().x, height)
                                lineTo(segment.first().x, height)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        semantic.indigo.copy(alpha = 0.24f),
                                        semantic.indigo.copy(alpha = 0.02f),
                                    ),
                                    startY = 0f,
                                    endY = height,
                                ),
                            )
                            drawPath(
                                path = linePath,
                                color = semantic.indigo,
                                style = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                        segment = mutableListOf()
                    }

                    points.forEach { (x, y, _) ->
                        if (y != null) {
                            segment.add(Offset(x, y))
                        } else {
                            flushSegment()
                        }
                    }
                    flushSegment()

                    // Draw sample points and loss markers
                    val dotRadius = 4.5.dp.toPx()
                    val crossSize = 5.dp.toPx()
                    points.forEach { (x, y, sample) ->
                        if (y != null && sample.rttMillis != null) {
                            val dotColor = when {
                                sample.rttMillis < 100L -> semantic.healthy
                                sample.rttMillis < 250L -> semantic.warning
                                else -> semantic.danger
                            }
                            drawCircle(color = Color.White, radius = dotRadius + 1.5.dp.toPx(), center = Offset(x, y))
                            drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                        } else {
                            // Vertical dashed loss guide + red X marker at top
                            drawLine(
                                color = semantic.danger.copy(alpha = 0.5f),
                                start = Offset(x, crossSize * 2f),
                                end = Offset(x, height),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                            )
                            val cy = crossSize + 2.dp.toPx()
                            drawLine(
                                color = semantic.danger,
                                start = Offset(x - crossSize, cy - crossSize),
                                end = Offset(x + crossSize, cy + crossSize),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = semantic.danger,
                                start = Offset(x + crossSize, cy - crossSize),
                                end = Offset(x - crossSize, cy + crossSize),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
        }

        // X-axis sample indices
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 54.dp, end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            samples.forEach { sample ->
                Text(
                    "#${sample.sequence}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (sample.success) labelColor else semantic.danger,
                )
            }
        }
    }
}

private fun formatOneDecimal(value: Double?): String =
    value?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
