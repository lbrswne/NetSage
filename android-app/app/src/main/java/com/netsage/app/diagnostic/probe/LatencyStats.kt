package com.netsage.app.diagnostic.probe

import java.util.Locale
import kotlin.math.abs

data class LatencySample(
    val sequence: Int,
    val success: Boolean,
    val rttMillis: Long? = null,
    val errorCode: String? = null,
)

data class LatencySummary(
    val targetAddress: String,
    val addressFamily: String,
    val sent: Int,
    val received: Int,
    val lossPercent: Double,
    val minMillis: Long?,
    val avgMillis: Double?,
    val maxMillis: Long?,
    val jitterMillis: Double?,
    val rfc3550JitterMillis: Double?,
    val samples: List<LatencySample>,
) {
    fun toEvidenceMap(): Map<String, String> = linkedMapOf<String, String>().apply {
        put(KEY_LATENCY_FAMILY, addressFamily)
        put(KEY_LATENCY_ADDRESS, targetAddress)
        put(KEY_LATENCY_SENT, sent.toString())
        put(KEY_LATENCY_RECEIVED, received.toString())
        put(KEY_LATENCY_LOSS_PERCENT, formatDecimal(lossPercent))
        minMillis?.let { put(KEY_LATENCY_MIN_MS, it.toString()) }
        avgMillis?.let { put(KEY_LATENCY_AVG_MS, formatDecimal(it)) }
        maxMillis?.let { put(KEY_LATENCY_MAX_MS, it.toString()) }
        jitterMillis?.let { put(KEY_LATENCY_JITTER_MS, formatDecimal(it)) }
        rfc3550JitterMillis?.let { put(KEY_LATENCY_RFC3550_JITTER_MS, formatDecimal(it)) }
        put(
            KEY_LATENCY_SAMPLES_MS,
            samples.joinToString(",") { sample ->
                if (sample.success && sample.rttMillis != null) {
                    sample.rttMillis.toString()
                } else {
                    sample.errorCode?.takeIf(String::isNotBlank) ?: "LOSS"
                }
            },
        )
    }

    companion object {
        const val KEY_LATENCY_FAMILY = "latencyFamily"
        const val KEY_LATENCY_ADDRESS = "latencyAddress"
        const val KEY_LATENCY_SENT = "latencySent"
        const val KEY_LATENCY_RECEIVED = "latencyReceived"
        const val KEY_LATENCY_LOSS_PERCENT = "latencyLossPercent"
        const val KEY_LATENCY_MIN_MS = "latencyMinMs"
        const val KEY_LATENCY_AVG_MS = "latencyAvgMs"
        const val KEY_LATENCY_MAX_MS = "latencyMaxMs"
        const val KEY_LATENCY_JITTER_MS = "latencyJitterMs"
        const val KEY_LATENCY_RFC3550_JITTER_MS = "latencyRfc3550JitterMs"
        const val KEY_LATENCY_SAMPLES_MS = "latencySamplesMs"
    }
}

fun computeLatencySummary(
    targetAddress: String,
    addressFamily: String,
    samples: List<LatencySample>,
): LatencySummary {
    val sent = samples.size
    val successfulRtts = samples.mapNotNull { sample ->
        if (sample.success) sample.rttMillis?.coerceAtLeast(0L) else null
    }
    val received = successfulRtts.size
    val lossPercent = if (sent <= 0) 0.0 else ((sent - received).toDouble() / sent.toDouble()) * 100.0

    val minMillis = successfulRtts.minOrNull()
    val maxMillis = successfulRtts.maxOrNull()
    val avgMillis = if (successfulRtts.isNotEmpty()) {
        successfulRtts.sum().toDouble() / successfulRtts.size.toDouble()
    } else {
        null
    }

    val jitterMillis = if (successfulRtts.size >= 2) {
        var diffSum = 0L
        for (i in 1 until successfulRtts.size) {
            diffSum += abs(successfulRtts[i] - successfulRtts[i - 1])
        }
        diffSum.toDouble() / (successfulRtts.size - 1).toDouble()
    } else {
        null
    }

    val rfc3550JitterMillis = if (successfulRtts.size >= 2) {
        var j = 0.0
        for (i in 1 until successfulRtts.size) {
            val d = abs(successfulRtts[i] - successfulRtts[i - 1]).toDouble()
            j += (d - j) / 16.0
        }
        j
    } else {
        null
    }

    return LatencySummary(
        targetAddress = targetAddress,
        addressFamily = addressFamily,
        sent = sent,
        received = received,
        lossPercent = roundToOneDecimal(lossPercent),
        minMillis = minMillis,
        avgMillis = avgMillis?.let(::roundToOneDecimal),
        maxMillis = maxMillis,
        jitterMillis = jitterMillis?.let(::roundToOneDecimal),
        rfc3550JitterMillis = rfc3550JitterMillis?.let(::roundToOneDecimal),
        samples = samples,
    )
}

fun parseLatencySummary(attributes: Map<String, String>): LatencySummary? {
    val rawSamples = attributes[LatencySummary.KEY_LATENCY_SAMPLES_MS]?.trim().orEmpty()
    if (rawSamples.isEmpty()) return null

    val tokens = rawSamples.split(',').map(String::trim).filter(String::isNotEmpty)
    if (tokens.isEmpty()) return null

    val samples = tokens.mapIndexed { index, token ->
        val rtt = token.toLongOrNull()
        if (rtt != null && rtt >= 0L) {
            LatencySample(sequence = index + 1, success = true, rttMillis = rtt)
        } else {
            LatencySample(sequence = index + 1, success = false, rttMillis = null, errorCode = token)
        }
    }

    val computed = computeLatencySummary(
        targetAddress = attributes[LatencySummary.KEY_LATENCY_ADDRESS].orEmpty(),
        addressFamily = attributes[LatencySummary.KEY_LATENCY_FAMILY].orEmpty(),
        samples = samples,
    )
    return computed.copy(
        sent = attributes[LatencySummary.KEY_LATENCY_SENT]?.toIntOrNull() ?: computed.sent,
        received = attributes[LatencySummary.KEY_LATENCY_RECEIVED]?.toIntOrNull() ?: computed.received,
        lossPercent = attributes[LatencySummary.KEY_LATENCY_LOSS_PERCENT]?.toDoubleOrNull() ?: computed.lossPercent,
        minMillis = attributes[LatencySummary.KEY_LATENCY_MIN_MS]?.toLongOrNull() ?: computed.minMillis,
        avgMillis = attributes[LatencySummary.KEY_LATENCY_AVG_MS]?.toDoubleOrNull() ?: computed.avgMillis,
        maxMillis = attributes[LatencySummary.KEY_LATENCY_MAX_MS]?.toLongOrNull() ?: computed.maxMillis,
        jitterMillis = attributes[LatencySummary.KEY_LATENCY_JITTER_MS]?.toDoubleOrNull() ?: computed.jitterMillis,
        rfc3550JitterMillis = attributes[LatencySummary.KEY_LATENCY_RFC3550_JITTER_MS]?.toDoubleOrNull()
            ?: computed.rfc3550JitterMillis,
    )
}

private fun roundToOneDecimal(value: Double): Double =
    kotlin.math.round(value * 10.0) / 10.0

private fun formatDecimal(value: Double): String =
    String.format(Locale.US, "%.1f", value)
