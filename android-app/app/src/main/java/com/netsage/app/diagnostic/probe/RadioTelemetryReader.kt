package com.netsage.app.diagnostic.probe

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

enum class RadioPermissionState {
    GRANTED,
    DENIED_DEGRADED,
    UNAVAILABLE,
}

enum class RadioSignalTier(val label: String) {
    EXCELLENT("极佳"),
    GOOD("良好"),
    FAIR("一般"),
    POOR("偏弱"),
    UNKNOWN("未知"),
}

data class WifiRadioMetrics(
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val rxLinkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val bandLabel: String? = null,
    val wifiStandard: String? = null,
    val signalLevel: Int? = null,
)

data class CellularRadioMetrics(
    val networkGeneration: String? = null,
    val rsrpDbm: Int? = null,
    val rsrqDb: Int? = null,
    val sinrDb: Int? = null,
    val rssiDbm: Int? = null,
    val signalLevel: Int? = null,
)

data class RadioTelemetry(
    val permissionState: RadioPermissionState = RadioPermissionState.UNAVAILABLE,
    val signalTier: RadioSignalTier = RadioSignalTier.UNKNOWN,
    val wifi: WifiRadioMetrics? = null,
    val cellular: CellularRadioMetrics? = null,
    val summaryNote: String? = null,
) {
    fun toAttributeMap(): Map<String, String> = linkedMapOf<String, String>().apply {
        put(KEY_RADIO_PERMISSION, permissionState.name)
        put(KEY_RADIO_TIER, signalTier.name)
        summaryNote?.takeIf(String::isNotBlank)?.let { put(KEY_RADIO_NOTE, it) }
        wifi?.let { w ->
            w.rssiDbm?.let { put(KEY_WIFI_RSSI_DBM, it.toString()) }
            w.linkSpeedMbps?.let { put(KEY_WIFI_LINK_SPEED_MBPS, it.toString()) }
            w.rxLinkSpeedMbps?.let { put(KEY_WIFI_RX_LINK_SPEED_MBPS, it.toString()) }
            w.frequencyMhz?.let { put(KEY_WIFI_FREQ_MHZ, it.toString()) }
            w.bandLabel?.let { put(KEY_WIFI_BAND, it) }
            w.wifiStandard?.let { put(KEY_WIFI_STANDARD, it) }
            w.signalLevel?.let { put(KEY_WIFI_LEVEL, it.toString()) }
        }
        cellular?.let { c ->
            c.networkGeneration?.let { put(KEY_CELL_GEN, it) }
            c.rsrpDbm?.let { put(KEY_CELL_RSRP_DBM, it.toString()) }
            c.rsrqDb?.let { put(KEY_CELL_RSRQ_DB, it.toString()) }
            c.sinrDb?.let { put(KEY_CELL_SINR_DB, it.toString()) }
            c.rssiDbm?.let { put(KEY_CELL_RSSI_DBM, it.toString()) }
            c.signalLevel?.let { put(KEY_CELL_LEVEL, it.toString()) }
        }
    }

    companion object {
        const val KEY_RADIO_PERMISSION = "radioPermission"
        const val KEY_RADIO_TIER = "radioSignalTier"
        const val KEY_RADIO_NOTE = "radioNote"
        const val KEY_WIFI_RSSI_DBM = "wifiRssiDbm"
        const val KEY_WIFI_LINK_SPEED_MBPS = "wifiLinkSpeedMbps"
        const val KEY_WIFI_RX_LINK_SPEED_MBPS = "wifiRxLinkSpeedMbps"
        const val KEY_WIFI_FREQ_MHZ = "wifiFrequencyMhz"
        const val KEY_WIFI_BAND = "wifiBand"
        const val KEY_WIFI_STANDARD = "wifiStandard"
        const val KEY_WIFI_LEVEL = "wifiSignalLevel"
        const val KEY_CELL_GEN = "cellularGeneration"
        const val KEY_CELL_RSRP_DBM = "cellularRsrpDbm"
        const val KEY_CELL_RSRQ_DB = "cellularRsrqDb"
        const val KEY_CELL_SINR_DB = "cellularSinrDb"
        const val KEY_CELL_RSSI_DBM = "cellularRssiDbm"
        const val KEY_CELL_LEVEL = "cellularSignalLevel"

        fun parse(attributes: Map<String, String>): RadioTelemetry? {
            val permRaw = attributes[KEY_RADIO_PERMISSION] ?: return null
            val permissionState = runCatching { RadioPermissionState.valueOf(permRaw) }
                .getOrDefault(RadioPermissionState.UNAVAILABLE)
            val tier = attributes[KEY_RADIO_TIER]
                ?.let { runCatching { RadioSignalTier.valueOf(it) }.getOrNull() }
                ?: RadioSignalTier.UNKNOWN

            val wifi = if (
                attributes.containsKey(KEY_WIFI_RSSI_DBM) ||
                attributes.containsKey(KEY_WIFI_LINK_SPEED_MBPS) ||
                attributes.containsKey(KEY_WIFI_BAND)
            ) {
                WifiRadioMetrics(
                    rssiDbm = attributes[KEY_WIFI_RSSI_DBM]?.toIntOrNull(),
                    linkSpeedMbps = attributes[KEY_WIFI_LINK_SPEED_MBPS]?.toIntOrNull(),
                    rxLinkSpeedMbps = attributes[KEY_WIFI_RX_LINK_SPEED_MBPS]?.toIntOrNull(),
                    frequencyMhz = attributes[KEY_WIFI_FREQ_MHZ]?.toIntOrNull(),
                    bandLabel = attributes[KEY_WIFI_BAND],
                    wifiStandard = attributes[KEY_WIFI_STANDARD],
                    signalLevel = attributes[KEY_WIFI_LEVEL]?.toIntOrNull(),
                )
            } else {
                null
            }

            val cellular = if (
                attributes.containsKey(KEY_CELL_GEN) ||
                attributes.containsKey(KEY_CELL_RSRP_DBM) ||
                attributes.containsKey(KEY_CELL_RSSI_DBM)
            ) {
                CellularRadioMetrics(
                    networkGeneration = attributes[KEY_CELL_GEN],
                    rsrpDbm = attributes[KEY_CELL_RSRP_DBM]?.toIntOrNull(),
                    rsrqDb = attributes[KEY_CELL_RSRQ_DB]?.toIntOrNull(),
                    sinrDb = attributes[KEY_CELL_SINR_DB]?.toIntOrNull(),
                    rssiDbm = attributes[KEY_CELL_RSSI_DBM]?.toIntOrNull(),
                    signalLevel = attributes[KEY_CELL_LEVEL]?.toIntOrNull(),
                )
            } else {
                null
            }

            return RadioTelemetry(
                permissionState = permissionState,
                signalTier = tier,
                wifi = wifi,
                cellular = cellular,
                summaryNote = attributes[KEY_RADIO_NOTE],
            )
        }
    }
}

/** Pure classification helpers kept Android-framework-free for deterministic JVM tests. */
object RadioSignalClassifier {
    const val INVALID_WIFI_RSSI = -127
    const val WIFI_POOR_RSSI_THRESHOLD = -78
    const val WIFI_FAIR_RSSI_THRESHOLD = -68
    const val WIFI_GOOD_RSSI_THRESHOLD = -56

    const val CELL_POOR_RSRP_THRESHOLD = -110
    const val CELL_FAIR_RSRP_THRESHOLD = -100
    const val CELL_GOOD_RSRP_THRESHOLD = -86
    const val CELL_POOR_SINR_THRESHOLD = 0
    const val CELL_POOR_RSRQ_THRESHOLD = -15

    fun sanitizeDbm(value: Int?, minValid: Int = -140, maxValid: Int = -1): Int? {
        if (value == null) return null
        if (value == INVALID_WIFI_RSSI || value == Int.MAX_VALUE || value == Int.MIN_VALUE) return null
        return value.takeIf { it in minValid..maxValid }
    }

    fun sanitizeSinrDb(value: Int?): Int? {
        if (value == null || value == Int.MAX_VALUE || value == Int.MIN_VALUE) return null
        return value.takeIf { it in -30..50 }
    }

    fun sanitizeRsrqDb(value: Int?): Int? {
        if (value == null || value == Int.MAX_VALUE || value == Int.MIN_VALUE) return null
        return value.takeIf { it in -40..0 }
    }

    fun wifiBandLabel(frequencyMhz: Int?): String? = when (frequencyMhz) {
        null -> null
        in 2400..2500 -> "2.4 GHz"
        in 4900..5900 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> "${frequencyMhz} MHz"
    }

    fun classifyWifi(metrics: WifiRadioMetrics): RadioSignalTier {
        val rssi = sanitizeDbm(metrics.rssiDbm, minValid = -120, maxValid = -1) ?: return RadioSignalTier.UNKNOWN
        return when {
            rssi >= WIFI_GOOD_RSSI_THRESHOLD -> RadioSignalTier.EXCELLENT
            rssi >= WIFI_FAIR_RSSI_THRESHOLD -> RadioSignalTier.GOOD
            rssi >= WIFI_POOR_RSSI_THRESHOLD -> RadioSignalTier.FAIR
            else -> RadioSignalTier.POOR
        }
    }

    fun classifyCellular(metrics: CellularRadioMetrics): RadioSignalTier {
        val sinr = sanitizeSinrDb(metrics.sinrDb)
        val rsrq = sanitizeRsrqDb(metrics.rsrqDb)
        if ((sinr != null && sinr <= CELL_POOR_SINR_THRESHOLD) ||
            (rsrq != null && rsrq <= CELL_POOR_RSRQ_THRESHOLD)
        ) {
            return RadioSignalTier.POOR
        }

        val rsrp = sanitizeDbm(metrics.rsrpDbm, minValid = -140, maxValid = -40)
        if (rsrp != null) {
            return when {
                rsrp >= CELL_GOOD_RSRP_THRESHOLD -> RadioSignalTier.EXCELLENT
                rsrp >= CELL_FAIR_RSRP_THRESHOLD -> RadioSignalTier.GOOD
                rsrp >= CELL_POOR_RSRP_THRESHOLD -> RadioSignalTier.FAIR
                else -> RadioSignalTier.POOR
            }
        }

        val rssi = sanitizeDbm(metrics.rssiDbm, minValid = -120, maxValid = -30)
        if (rssi != null) {
            return when {
                rssi >= -70 -> RadioSignalTier.EXCELLENT
                rssi >= -85 -> RadioSignalTier.GOOD
                rssi >= -99 -> RadioSignalTier.FAIR
                else -> RadioSignalTier.POOR
            }
        }

        return when (metrics.signalLevel) {
            4 -> RadioSignalTier.EXCELLENT
            3 -> RadioSignalTier.GOOD
            2 -> RadioSignalTier.FAIR
            0, 1 -> RadioSignalTier.POOR
            else -> RadioSignalTier.UNKNOWN
        }
    }

    fun buildEvidenceLines(telemetry: RadioTelemetry?): List<String> {
        if (telemetry == null) return emptyList()
        return buildList {
            when (telemetry.signalTier) {
                RadioSignalTier.POOR -> {
                    val detail = formatRadioMetricsSummary(telemetry)
                    add("RF_SIGNAL_WEAK: 空口射频信号偏弱 ($detail)")
                }
                RadioSignalTier.EXCELLENT,
                RadioSignalTier.GOOD,
                -> {
                    val detail = formatRadioMetricsSummary(telemetry)
                    add("RF_SIGNAL_STRONG: 空口射频信号良好 ($detail)")
                }
                else -> Unit
            }
        }
    }

    fun formatRadioMetricsSummary(telemetry: RadioTelemetry): String {
        telemetry.wifi?.let { w ->
            val parts = buildList {
                w.rssiDbm?.let { add("Wi-Fi RSSI=${it}dBm") }
                w.bandLabel?.let { add(it) }
                w.wifiStandard?.let { add(it) }
                w.linkSpeedMbps?.let { add("Tx ${it}Mbps") }
            }
            if (parts.isNotEmpty()) return parts.joinToString(", ")
        }
        telemetry.cellular?.let { c ->
            val parts = buildList {
                c.networkGeneration?.let { add(it) }
                c.rsrpDbm?.let { add("RSRP=${it}dBm") }
                c.rsrqDb?.let { add("RSRQ=${it}dB") }
                c.sinrDb?.let { add("SINR=${it}dB") }
                if (c.rsrpDbm == null) c.rssiDbm?.let { add("RSSI=${it}dBm") }
            }
            if (parts.isNotEmpty()) return parts.joinToString(", ")
        }
        return telemetry.signalTier.label
    }
}

fun interface RadioTelemetryReader {
    fun read(transports: Set<NetworkTransport>, capabilities: NetworkCapabilities?): RadioTelemetry
}

class AndroidRadioTelemetryReader(context: Context) : RadioTelemetryReader {
    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)
    private val telephonyManager = appContext.getSystemService(TelephonyManager::class.java)

    override fun read(
        transports: Set<NetworkTransport>,
        capabilities: NetworkCapabilities?,
    ): RadioTelemetry {
        return when {
            NetworkTransport.WIFI in transports -> readWifiTelemetry(capabilities)
            NetworkTransport.CELLULAR in transports -> readCellularTelemetry()
            else -> RadioTelemetry(
                permissionState = RadioPermissionState.UNAVAILABLE,
                signalTier = RadioSignalTier.UNKNOWN,
                summaryNote = "当前网络非 Wi-Fi 或蜂窝空口，无需射频信号采样",
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun readWifiTelemetry(capabilities: NetworkCapabilities?): RadioTelemetry {
        val wifiInfo: WifiInfo? = runCatching {
            val fromCapabilities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                capabilities?.transportInfo as? WifiInfo
            } else {
                null
            }
            fromCapabilities ?: wifiManager?.connectionInfo
        }.getOrNull()

        if (wifiInfo == null) {
            return RadioTelemetry(
                permissionState = if (hasWifiStatePermission()) {
                    RadioPermissionState.UNAVAILABLE
                } else {
                    RadioPermissionState.DENIED_DEGRADED
                },
                signalTier = RadioSignalTier.UNKNOWN,
                summaryNote = "未能读取 Wi-Fi 射频参数，已自动降级完成基础诊断",
            )
        }

        val rssi = RadioSignalClassifier.sanitizeDbm(wifiInfo.rssi, minValid = -120, maxValid = -1)
        val frequency = wifiInfo.frequency.takeIf { it > 0 }
        val linkSpeed = wifiInfo.linkSpeed.takeIf { it > 0 }
        val rxLinkSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wifiInfo.rxLinkSpeedMbps.takeIf { it > 0 }
        } else {
            null
        }
        val standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            formatWifiStandard(wifiInfo.wifiStandard)
        } else {
            null
        }
        val level = rssi?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiManager != null) {
                runCatching { wifiManager.calculateSignalLevel(it) }.getOrNull()
            } else {
                WifiManager.calculateSignalLevel(it, 5)
            }
        }

        if (rssi == null && linkSpeed == null && frequency == null) {
            return RadioTelemetry(
                permissionState = RadioPermissionState.DENIED_DEGRADED,
                signalTier = RadioSignalTier.UNKNOWN,
                summaryNote = "系统返回受限 Wi-Fi 射频值，已降级运行（不影响基础网络诊断）",
            )
        }

        val metrics = WifiRadioMetrics(
            rssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            rxLinkSpeedMbps = rxLinkSpeed,
            frequencyMhz = frequency,
            bandLabel = RadioSignalClassifier.wifiBandLabel(frequency),
            wifiStandard = standard,
            signalLevel = level,
        )
        return RadioTelemetry(
            permissionState = RadioPermissionState.GRANTED,
            signalTier = RadioSignalClassifier.classifyWifi(metrics),
            wifi = metrics,
            summaryNote = "已采集 Wi-Fi 空口射频指标（不采集 SSID/位置）",
        )
    }

    @SuppressLint("MissingPermission")
    private fun readCellularTelemetry(): RadioTelemetry {
        val tm = telephonyManager ?: return RadioTelemetry(
            permissionState = RadioPermissionState.UNAVAILABLE,
            signalTier = RadioSignalTier.UNKNOWN,
            summaryNote = "设备不支持蜂窝调制解调器读取",
        )

        val hasPhoneState = hasPermission(Manifest.permission.READ_PHONE_STATE)
        val hasFineLocation = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)

        val generation = if (hasPhoneState) {
            runCatching { formatCellularGeneration(tm.dataNetworkType) }.getOrNull()
        } else {
            null
        }

        var rsrp: Int? = null
        var rsrq: Int? = null
        var sinr: Int? = null
        var rssi: Int? = null
        var level: Int? = null

        // Layer 1: API 29+ TelephonyManager.signalStrength often works without location permission.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val strength = tm.signalStrength
                if (strength != null) {
                    level = strength.level
                    val nr = strength.getCellSignalStrengths(CellSignalStrengthNr::class.java).firstOrNull()
                    val lte = strength.getCellSignalStrengths(CellSignalStrengthLte::class.java).firstOrNull()
                    if (nr != null) {
                        rsrp = RadioSignalClassifier.sanitizeDbm(nr.ssRsrp, -140, -40)
                        rsrq = RadioSignalClassifier.sanitizeRsrqDb(nr.ssRsrq)
                        sinr = RadioSignalClassifier.sanitizeSinrDb(nr.ssSinr)
                        level = nr.level
                    } else if (lte != null) {
                        rsrp = RadioSignalClassifier.sanitizeDbm(lte.rsrp, -140, -40)
                        rsrq = RadioSignalClassifier.sanitizeRsrqDb(lte.rsrq)
                        sinr = RadioSignalClassifier.sanitizeSinrDb(lte.rssnr)
                        rssi = RadioSignalClassifier.sanitizeDbm(lte.rssi, -120, -30)
                        level = lte.level
                    }
                }
            }
        }

        // Layer 2: Registered primary cell info (requires ACCESS_FINE_LOCATION).
        if (hasFineLocation && rsrp == null) {
            runCatching {
                val registered: List<CellInfo> = tm.allCellInfo.orEmpty().filter { it.isRegistered }
                for (cell in registered) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr) {
                        val s = cell.cellSignalStrength as? CellSignalStrengthNr
                        if (s != null) {
                            rsrp = RadioSignalClassifier.sanitizeDbm(s.ssRsrp, -140, -40)
                            rsrq = RadioSignalClassifier.sanitizeRsrqDb(s.ssRsrq)
                            sinr = RadioSignalClassifier.sanitizeSinrDb(s.ssSinr)
                            level = s.level
                            break
                        }
                    } else if (cell is CellInfoLte) {
                        val s = cell.cellSignalStrength
                        rsrp = RadioSignalClassifier.sanitizeDbm(s.rsrp, -140, -40)
                        rsrq = RadioSignalClassifier.sanitizeRsrqDb(s.rsrq)
                        sinr = RadioSignalClassifier.sanitizeSinrDb(s.rssnr)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            rssi = RadioSignalClassifier.sanitizeDbm(s.rssi, -120, -30)
                        }
                        level = s.level
                        break
                    }
                }
            }
        }

        val hasAnyMetric = generation != null || rsrp != null || rsrq != null || sinr != null || rssi != null || level != null
        val metrics = if (hasAnyMetric) {
            CellularRadioMetrics(
                networkGeneration = generation,
                rsrpDbm = rsrp,
                rsrqDb = rsrq,
                sinrDb = sinr,
                rssiDbm = rssi,
                signalLevel = level,
            )
        } else {
            null
        }

        val permissionState = when {
            hasPhoneState && hasFineLocation -> RadioPermissionState.GRANTED
            metrics != null -> RadioPermissionState.GRANTED
            else -> RadioPermissionState.DENIED_DEGRADED
        }

        val note = when {
            !hasPhoneState || !hasFineLocation -> {
                if (metrics != null) {
                    "已通过系统基础信号接口采集部分蜂窝指标；授权位置与电话状态可获取制式与服务小区详情"
                } else {
                    "未授予蜂窝/位置权限，已跳过精细射频采样（基础诊断正常完成）"
                }
            }
            metrics == null -> "当前蜂窝基带未返回有效 RSRP/SINR 采样值"
            else -> "已采集蜂窝空口射频指标（不采集地理位置）"
        }

        return RadioTelemetry(
            permissionState = permissionState,
            signalTier = metrics?.let(RadioSignalClassifier::classifyCellular) ?: RadioSignalTier.UNKNOWN,
            cellular = metrics,
            summaryNote = note,
        )
    }

    private fun hasWifiStatePermission(): Boolean = hasPermission(Manifest.permission.ACCESS_WIFI_STATE)

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun formatWifiStandard(standard: Int): String? = when (standard) {
        4 -> "Wi-Fi 4 (802.11n)"
        5 -> "Wi-Fi 5 (802.11ac)"
        6 -> "Wi-Fi 6 (802.11ax)"
        7 -> "Wi-Fi 60GHz (802.11ad)"
        8 -> "Wi-Fi 7 (802.11be)"
        else -> null
    }

    @Suppress("DEPRECATION")
    private fun formatCellularGeneration(networkType: Int): String? = when (networkType) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_UMTS,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_EHRPD,
        TelephonyManager.NETWORK_TYPE_TD_SCDMA,
        -> "3G"
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT,
        TelephonyManager.NETWORK_TYPE_IDEN,
        TelephonyManager.NETWORK_TYPE_GSM,
        -> "2G"
        else -> null
    }
}
