package com.netsage.app.ui.screen

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.netsage.app.ui.theme.NetSageColors
import com.netsage.app.ui.theme.NetSageHeroGradient
import com.netsage.app.util.LocalDocumentIo

enum class LocalCheckupMode(val label: String) {
    QUICK("快速体检"),
    COMBINED("组合诊断")
}

enum class CheckProtocol(val label: String, val defaultPort: Int) {
    HTTPS("HTTPS", 443),
    HTTP("HTTP", 80)
}

data class LocalCheckupRequest(
    val mode: LocalCheckupMode,
    val host: String,
    val port: Int,
    val protocol: CheckProtocol,
    val logText: String,
    val referenceHost: String = "",
    val tcpAttempts: Int = 1,
)

private fun normalizeHostInput(raw: String): String {
    val withoutScheme = raw.trim().removePrefix("https://").removePrefix("http://")
    val authority = withoutScheme.substringBefore('/')
    if (authority.startsWith("[")) return authority.substringAfter('[').substringBefore(']')
    val colonCount = authority.count { it == ':' }
    return if (colonCount == 1 && authority.substringAfterLast(':').all(Char::isDigit)) {
        authority.substringBeforeLast(':')
    } else {
        authority
    }
}

private val RF_OPTIONAL_PERMISSIONS = arrayOf(
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

private val SAMPLE_COUNT_OPTIONS = listOf(5, 8, 10)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalCheckupScreen(
    initialMode: LocalCheckupMode,
    isRunning: Boolean,
    progressMessage: String,
    completedSteps: Int,
    totalSteps: Int,
    onBack: () -> Unit,
    onStart: (LocalCheckupRequest) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val semantic = NetSageColors.current

    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var host by remember { mutableStateOf("example.com") }
    var protocol by remember { mutableStateOf(CheckProtocol.HTTPS) }
    var portText by remember { mutableStateOf(protocol.defaultPort.toString()) }
    var logText by remember { mutableStateOf("") }
    var compareTarget by remember { mutableStateOf(false) }
    var referenceHost by remember { mutableStateOf("") }
    var enableJitterSampling by remember { mutableStateOf(true) }
    var sampleCount by remember { mutableIntStateOf(8) }

    fun hasFineRfPermissions(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    var rfPermissionGranted by remember { mutableStateOf(hasFineRfPermissions()) }
    var rfPermissionDeniedOnce by remember { mutableStateOf(false) }

    val rfPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true &&
            results[Manifest.permission.READ_PHONE_STATE] == true
        rfPermissionGranted = granted || hasFineRfPermissions()
        if (!rfPermissionGranted) {
            rfPermissionDeniedOnce = true
        }
    }

    val normalizedHost = normalizeHostInput(host)
    val normalizedReferenceHost = normalizeHostInput(referenceHost)
    val port = portText.toIntOrNull()
    val logLengthValid = logText.length <= LocalDocumentIo.MAX_LOG_CHARS
    val referenceValid = !compareTarget || (
        normalizedReferenceHost.isNotBlank() &&
            !normalizedReferenceHost.equals(normalizedHost, ignoreCase = true) &&
            normalizedReferenceHost.none { it.isWhitespace() || it == '/' }
        )
    val inputValid = normalizedHost.isNotBlank() && port != null && port in 1..65535 && logLengthValid && referenceValid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OutlinedButton(onClick = onBack, enabled = !isRunning) { Text("返回") }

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
                Text(
                    "NETSAGE v0.3 · ACTIVE PROBE",
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(mode.label, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "本机执行空口射频采集、DNS、TCP 抖动采样、TLS 证书链解析与 4 段耗时瀑布流，不经过 NetSage 服务器。",
                    color = Color.White.copy(alpha = 0.86f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("目标与协议配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalCheckupMode.entries.forEach { item ->
                        FilterChip(
                            selected = mode == item,
                            onClick = { if (!isRunning) mode = item },
                            label = { Text(item.label) },
                        )
                    }
                }

                if (protocol == CheckProtocol.HTTP) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.dangerContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "HTTP 不加密。仅在你确认目标确实使用明文 HTTP 时选择；NetSage 不会把 HTTPS 自动降级为 HTTP。",
                            modifier = Modifier.padding(10.dp),
                            color = semantic.onDangerContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("目标域名或 IP") },
                    supportingText = { Text("示例地址可替换为任意需要排查的业务域名或 IP") },
                    singleLine = true,
                    enabled = !isRunning
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        CheckProtocol.entries.forEach { item ->
                            FilterChip(
                                selected = protocol == item,
                                onClick = {
                                    if (!isRunning) {
                                        protocol = item
                                        portText = item.defaultPort.toString()
                                    }
                                },
                                label = { Text(item.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        modifier = Modifier.weight(0.85f),
                        label = { Text("端口") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = portText.isNotBlank() && port == null,
                        singleLine = true,
                        enabled = !isRunning
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Module A: Latency jitter & loss sampling
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("延迟抖动与丢包采样", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "连续执行多样本 TCP 建连测速，生成 Min/Avg/Max、IPDV 抖动与波形图。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = enableJitterSampling,
                        onCheckedChange = { enableJitterSampling = it },
                        enabled = !isRunning,
                    )
                }

                if (enableJitterSampling) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SAMPLE_COUNT_OPTIONS.forEach { option ->
                            val label = if (option == 8) "$option 次（推荐）" else "$option 次"
                            FilterChip(
                                selected = sampleCount == option,
                                onClick = { if (!isRunning) sampleCount = option },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Reference target comparison
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("对照目标检测", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "同协议同端口检测第二地址，辅助区分单点服务故障与本地网络异常。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = compareTarget, onCheckedChange = { compareTarget = it }, enabled = !isRunning)
                }
                if (compareTarget) {
                    OutlinedTextField(
                        value = referenceHost,
                        onValueChange = { referenceHost = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("对照域名或 IP") },
                        supportingText = { Text("需与主目标不同；两次检测顺序执行，结论仅适用于本次采样。") },
                        isError = referenceHost.isNotBlank() && !referenceValid,
                        singleLine = true,
                        enabled = !isRunning,
                    )
                }

                if (mode == LocalCheckupMode.COMBINED) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    OutlinedTextField(
                        value = logText,
                        onValueChange = { logText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("补充日志或故障描述（可选）") },
                        supportingText = {
                            Text("${logText.length} / ${LocalDocumentIo.MAX_LOG_CHARS} 字符")
                        },
                        isError = !logLengthValid,
                        minLines = 5,
                        enabled = !isRunning
                    )
                }
            }
        }

        // Module B: Optional RF telemetry permission card with graceful degradation
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = semantic.highlightSurface),
            border = BorderStroke(1.dp, semantic.highlightBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "空口射频信号采集（可选）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val (badgeText, badgeBg, badgeFg) = if (rfPermissionGranted) {
                        Triple("精细采集已就绪", semantic.healthyContainer, semantic.onHealthyContainer)
                    } else {
                        Triple("基础降级模式", semantic.neutralContainer, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                        Text(
                            badgeText,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Text(
                    "Wi-Fi RSSI / 频段默认免定位采集；授权「电话状态 + 位置」可补充 4G/5G RSRP/SINR 服务小区指标用于「空口弱网 vs 链路/服务端」归因。绝不读取位置坐标或 SSID。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rfPermissionDeniedOnce && !rfPermissionGranted) {
                    Text(
                        "已切换至优雅降级模式：未授权不影响 DNS/TCP/TLS/HTTP 全部基础诊断。",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.warning,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (!rfPermissionGranted) {
                    OutlinedButton(
                        onClick = { rfPermissionLauncher.launch(RF_OPTIONAL_PERMISSIONS) },
                        enabled = !isRunning,
                    ) {
                        Text("授权增强射频采集")
                    }
                }
            }
        }

        if (isRunning) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.indigo.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("正在执行本地主动探测", fontWeight = FontWeight.Bold)
                            Text(
                                "已完成 $completedSteps / $totalSteps 步",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = semantic.indigo,
                            )
                            Text(progressMessage.ifBlank { "正在读取网络快照与射频状态…" }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (completedSteps.toFloat() / totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("取消本次检测") }
        } else {
            Button(
                onClick = {
                    onStart(
                        LocalCheckupRequest(
                            mode = mode,
                            host = normalizedHost,
                            port = port ?: protocol.defaultPort,
                            protocol = protocol,
                            logText = logText.trim(),
                            referenceHost = if (compareTarget) normalizedReferenceHost else "",
                            tcpAttempts = if (enableJitterSampling) sampleCount else 1,
                        )
                    )
                },
                enabled = inputValid,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("开始本地检测", fontWeight = FontWeight.Bold)
            }
        }
    }
}
