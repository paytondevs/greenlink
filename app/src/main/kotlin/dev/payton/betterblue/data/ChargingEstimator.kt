package dev.payton.betterblue.data

import dev.payton.betterblue.bridge.EvStatusDto
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

enum class RateCalibrationSource {
    BMS_TIME_REMAINING,
    LIVE_CHARGE_SPEED,
    ASSUMED_SPEED,
}

data class TargetPercentEstimate(
    val targetPercent: Double,
    val durationSeconds: Long,
    val arrivalTimeMs: Long,
    val estimatedRangeLength: Double,
    val rangeSourceUnit: String,
    val exceedsChargeLimit: Boolean,
)

data class TargetTimeEstimate(
    val targetTimeMs: Long,
    val durationSeconds: Long,
    val projectedPercentUncapped: Double,
    val projectedPercentCapped: Double,
    val projectedRangeUncapped: Double,
    val projectedRangeCapped: Double,
    val rangeSourceUnit: String,
    val hitsChargeLimit: Boolean,
)

/**
 * Bidirectional EV charging estimator calibrated from the vehicle's live BMS telemetry.
 * Applies a realistic piecewise DC fast-charging taper above 80% SOC while keeping
 * `estimateToPercent` and its inverse `estimateAtTime` mathematically consistent.
 */
data class ChargingEstimatorModel(
    val currentPercent: Double,
    val currentRangeLength: Double,
    val rangeSourceUnit: String,
    val chargeLimitPercent: Double,
    val isDcFast: Boolean,
    val effectiveKw: Double,
    val baseSecondsPerPercent: Double,
    val calibrationSource: RateCalibrationSource,
) {
    private val rangePerPercent: Double
        get() = if (currentPercent >= 1.0 && currentRangeLength > 0.0) {
            currentRangeLength / currentPercent
        } else {
            0.0
        }

    fun rangeForPercent(percent: Double): Double =
        (percent.coerceIn(0.0, 100.0) * rangePerPercent).coerceAtLeast(0.0)

    /**
     * Taper multiplier for charging 1% at [socPercent].
     * DC fast chargers taper significantly past 80%; AC stays linear until ~95% balancing.
     */
    private fun taperMultiplier(socPercent: Double): Double = if (isDcFast) {
        when {
            socPercent < 80.0 -> 1.0
            socPercent < 90.0 -> 2.2
            else -> 3.5
        }
    } else {
        if (socPercent < 95.0) 1.0 else 1.15
    }

    /**
     * Effective "weighted percent units" between [fromPct] and [toPct], incorporating taper.
     */
    private fun weightedPercentSpan(fromPct: Double, toPct: Double): Double {
        if (toPct <= fromPct) return 0.0
        val boundaries = if (isDcFast) doubleArrayOf(80.0, 90.0, 100.0) else doubleArrayOf(95.0, 100.0)
        var cursor = fromPct
        var sum = 0.0
        for (edge in boundaries) {
            if (cursor >= toPct) break
            if (cursor < edge) {
                val segEnd = minOf(toPct, edge)
                val midpoint = (cursor + segEnd) / 2.0
                sum += (segEnd - cursor) * taperMultiplier(midpoint)
                cursor = segEnd
            }
        }
        return sum
    }

    fun estimateToPercent(targetPercent: Double, nowMs: Long = System.currentTimeMillis()): TargetPercentEstimate {
        val clampedTarget = targetPercent.coerceIn(currentPercent, 100.0)
        val seconds = if (clampedTarget <= currentPercent || baseSecondsPerPercent <= 0.0) {
            0L
        } else {
            (weightedPercentSpan(currentPercent, clampedTarget) * baseSecondsPerPercent).roundToLong()
        }
        return TargetPercentEstimate(
            targetPercent = clampedTarget,
            durationSeconds = seconds,
            arrivalTimeMs = nowMs + seconds * 1000L,
            estimatedRangeLength = rangeForPercent(clampedTarget),
            rangeSourceUnit = rangeSourceUnit,
            exceedsChargeLimit = clampedTarget > chargeLimitPercent + 0.5,
        )
    }

    fun estimateAtTime(targetTimeMs: Long, nowMs: Long = System.currentTimeMillis()): TargetTimeEstimate {
        val durationSec = max(0L, (targetTimeMs - nowMs) / 1000L)
        if (durationSec <= 0L || baseSecondsPerPercent <= 0.0) {
            return TargetTimeEstimate(
                targetTimeMs = targetTimeMs,
                durationSeconds = 0L,
                projectedPercentUncapped = currentPercent,
                projectedPercentCapped = currentPercent,
                projectedRangeUncapped = rangeForPercent(currentPercent),
                projectedRangeCapped = rangeForPercent(currentPercent),
                rangeSourceUnit = rangeSourceUnit,
                hitsChargeLimit = false,
            )
        }

        // Exact piecewise inverse of weightedPercentSpan * baseSecondsPerPercent
        var remainingWeighted = durationSec.toDouble() / baseSecondsPerPercent
        var cursor = currentPercent
        val boundaries = if (isDcFast) doubleArrayOf(80.0, 90.0, 100.0) else doubleArrayOf(95.0, 100.0)
        for (edge in boundaries) {
            if (remainingWeighted <= 0.0 || cursor >= 100.0) break
            if (cursor < edge) {
                val mult = taperMultiplier((cursor + edge) / 2.0)
                val segSpan = edge - cursor
                val maxWeighted = segSpan * mult
                if (remainingWeighted >= maxWeighted) {
                    cursor = edge
                    remainingWeighted -= maxWeighted
                } else {
                    cursor += remainingWeighted / mult
                    remainingWeighted = 0.0
                }
            }
        }
        val uncapped = cursor.coerceIn(currentPercent, 100.0)
        val capped = uncapped.coerceAtMost(max(currentPercent, chargeLimitPercent))
        return TargetTimeEstimate(
            targetTimeMs = targetTimeMs,
            durationSeconds = durationSec,
            projectedPercentUncapped = uncapped,
            projectedPercentCapped = capped,
            projectedRangeUncapped = rangeForPercent(uncapped),
            projectedRangeCapped = rangeForPercent(capped),
            rangeSourceUnit = rangeSourceUnit,
            hitsChargeLimit = uncapped > chargeLimitPercent + 0.5 && chargeLimitPercent < 99.5,
        )
    }

    companion object {
        private const val NOMINAL_PACK_KWH = 77.4

        fun from(ev: EvStatusDto, fallbackKw: Double = 7.2): ChargingEstimatorModel {
            val current = ev.evRange.percentage.coerceIn(0.0, 100.0)
            val isDc = ev.plugType == 1 || ev.chargeSpeed > 25.0 || (ev.chargeSpeed <= 0.1 && fallbackKw > 25.0)
            val limit = (if (ev.plugType == 1) ev.targetSocDC else ev.targetSocAC)
                ?.takeIf { it in 10.0..100.0 }
                ?: 100.0

            val dummyForSpan = ChargingEstimatorModel(
                currentPercent = current,
                currentRangeLength = ev.evRange.range.length,
                rangeSourceUnit = ev.evRange.range.units,
                chargeLimitPercent = limit,
                isDcFast = isDc,
                effectiveKw = ev.chargeSpeed,
                baseSecondsPerPercent = 1.0,
                calibrationSource = RateCalibrationSource.BMS_TIME_REMAINING,
            )

            val (baseSecPerPct, effectiveKw, source) = when {
                ev.chargeTimeSeconds > 0L && limit > current + 0.5 -> {
                    val span = dummyForSpan.weightedPercentSpan(current, limit).coerceAtLeast(0.5)
                    val secPerPct = ev.chargeTimeSeconds.toDouble() / span
                    val kw = if (ev.chargeSpeed > 0.1) ev.chargeSpeed else (NOMINAL_PACK_KWH * 36.0 / secPerPct)
                    Triple(secPerPct, kw, RateCalibrationSource.BMS_TIME_REMAINING)
                }
                ev.chargeSpeed > 0.1 -> {
                    val secPerPct = (NOMINAL_PACK_KWH / 100.0 / ev.chargeSpeed) * 3600.0
                    Triple(secPerPct, ev.chargeSpeed, RateCalibrationSource.LIVE_CHARGE_SPEED)
                }
                else -> {
                    val kw = fallbackKw.coerceAtLeast(1.0)
                    val secPerPct = (NOMINAL_PACK_KWH / 100.0 / kw) * 3600.0
                    Triple(secPerPct, kw, RateCalibrationSource.ASSUMED_SPEED)
                }
            }

            return ChargingEstimatorModel(
                currentPercent = current,
                currentRangeLength = ev.evRange.range.length,
                rangeSourceUnit = ev.evRange.range.units,
                chargeLimitPercent = limit,
                isDcFast = isDc,
                effectiveKw = effectiveKw,
                baseSecondsPerPercent = baseSecPerPct,
                calibrationSource = source,
            )
        }
    }
}

fun formatChargingDuration(seconds: Long): String {
    if (seconds <= 0L) return "0m"
    if (seconds < 60L) return "<1m"
    val totalMins = ((seconds + 30L) / 60L).toInt()
    val days = totalMins / (24 * 60)
    val hours = (totalMins % (24 * 60)) / 60
    val mins = totalMins % 60
    return when {
        days > 0 && hours > 0 -> "${days}d ${hours}h"
        days > 0 && mins > 0 -> "${days}d ${mins}m"
        days > 0 -> "${days}d"
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        else -> "${mins}m"
    }
}

fun formatArrivalClock(targetMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val nowStart = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val targetStart = Calendar.getInstance().apply {
        timeInMillis = targetMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val dayDiff = kotlin.math.round((targetStart.timeInMillis - nowStart.timeInMillis) / 86_400_000.0).toInt()
    val clock = SimpleDateFormat("h:mm a", Locale.US).format(Date(targetMs))
    return when {
        dayDiff <= 0 -> clock
        dayDiff == 1 -> "Tomorrow, $clock"
        dayDiff in 2..6 -> "${SimpleDateFormat("EEE", Locale.US).format(Date(targetMs))}, $clock"
        else -> "${SimpleDateFormat("MMM d", Locale.US).format(Date(targetMs))}, $clock"
    }
}
