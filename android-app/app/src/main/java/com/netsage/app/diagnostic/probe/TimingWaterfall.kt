package com.netsage.app.diagnostic.probe

enum class WaterfallPhase(val label: String) {
    DNS("DNS 解析"),
    TCP("TCP 建连"),
    TLS("TLS 握手"),
    TTFB("首包 TTFB"),
}

data class RequestTimingWaterfall(
    val dnsMs: Long,
    val tcpMs: Long,
    val tlsMs: Long?,
    val ttfbMs: Long,
    val totalMs: Long,
    val redirected: Boolean = false,
    val redirectCount: Int = 0,
    val viaProxy: Boolean = false,
) {
    val dominantPhase: WaterfallPhase?
        get() {
            if (viaProxy) return null
            val candidates = buildList {
                add(WaterfallPhase.DNS to dnsMs)
                add(WaterfallPhase.TCP to tcpMs)
                tlsMs?.let { add(WaterfallPhase.TLS to it) }
                add(WaterfallPhase.TTFB to ttfbMs)
            }
            val top = candidates.maxByOrNull { it.second } ?: return null
            return top.first.takeIf { top.second > 0L }
        }

    fun phaseSharePercent(phaseMs: Long): Int {
        val denom = totalMs.coerceAtLeast(1L)
        return ((phaseMs.coerceAtLeast(0L) * 100.0) / denom.toDouble()).toInt().coerceIn(0, 100)
    }

    fun toEvidenceMap(): Map<String, String> = linkedMapOf<String, String>().apply {
        put(KEY_WATERFALL_DNS_MS, dnsMs.coerceAtLeast(0L).toString())
        put(KEY_WATERFALL_TCP_MS, tcpMs.coerceAtLeast(0L).toString())
        tlsMs?.let { put(KEY_WATERFALL_TLS_MS, it.coerceAtLeast(0L).toString()) }
        put(KEY_WATERFALL_TTFB_MS, ttfbMs.coerceAtLeast(0L).toString())
        put(KEY_WATERFALL_TOTAL_MS, totalMs.coerceAtLeast(0L).toString())
        put(KEY_WATERFALL_VIA_PROXY, viaProxy.toString())
    }

    companion object {
        const val KEY_WATERFALL_DNS_MS = "waterfallDnsMs"
        const val KEY_WATERFALL_TCP_MS = "waterfallTcpMs"
        const val KEY_WATERFALL_TLS_MS = "waterfallTlsMs"
        const val KEY_WATERFALL_TTFB_MS = "waterfallTtfbMs"
        const val KEY_WATERFALL_TOTAL_MS = "waterfallTotalMs"
        const val KEY_WATERFALL_VIA_PROXY = "waterfallViaProxy"
    }
}

fun parseTimingWaterfall(attributes: Map<String, String>): RequestTimingWaterfall? {
    val totalMs = attributes[RequestTimingWaterfall.KEY_WATERFALL_TOTAL_MS]?.toLongOrNull() ?: return null
    val dnsMs = attributes[RequestTimingWaterfall.KEY_WATERFALL_DNS_MS]?.toLongOrNull() ?: 0L
    val tcpMs = attributes[RequestTimingWaterfall.KEY_WATERFALL_TCP_MS]?.toLongOrNull() ?: 0L
    val tlsMs = attributes[RequestTimingWaterfall.KEY_WATERFALL_TLS_MS]?.toLongOrNull()
    val ttfbMs = attributes[RequestTimingWaterfall.KEY_WATERFALL_TTFB_MS]?.toLongOrNull() ?: 0L
    val viaProxy = attributes[RequestTimingWaterfall.KEY_WATERFALL_VIA_PROXY]?.toBooleanStrictOrNull() ?: false
    val redirected = attributes["redirected"]?.toBooleanStrictOrNull() ?: false
    val redirectCount = attributes["redirectCount"]?.toIntOrNull() ?: 0

    return RequestTimingWaterfall(
        dnsMs = dnsMs.coerceAtLeast(0L),
        tcpMs = tcpMs.coerceAtLeast(0L),
        tlsMs = tlsMs?.coerceAtLeast(0L),
        ttfbMs = ttfbMs.coerceAtLeast(0L),
        totalMs = totalMs.coerceAtLeast(0L),
        redirected = redirected,
        redirectCount = redirectCount.coerceAtLeast(0),
        viaProxy = viaProxy,
    )
}
