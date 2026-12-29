package dev.payton.betterblue

import dev.payton.betterblue.bridge.DistanceDto
import dev.payton.betterblue.bridge.EvStatusDto
import dev.payton.betterblue.bridge.FuelRangeDto
import dev.payton.betterblue.data.ChargingEstimatorModel
import dev.payton.betterblue.data.RateCalibrationSource
import dev.payton.betterblue.data.formatArrivalClock
import dev.payton.betterblue.data.formatChargingDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ChargingEstimatorTest {

    private fun sampleAcChargingEv(
        currentPct: Double = 50.0,
        rangeMiles: Double = 150.0,
        targetAc: Double = 80.0,
        chargeTimeSeconds: Long = 10_800L, // 3h to go +30% -> 6 min per 1%
        chargeSpeedKw: Double = 7.4,
    ) = EvStatusDto(
        charging = true,
        chargeSpeed = chargeSpeedKw,
        pluggedIn = true,
        plugType = 2,
        evRange = FuelRangeDto(DistanceDto(rangeMiles, "miles"), currentPct),
        chargeTimeSeconds = chargeTimeSeconds,
        targetSocAC = targetAc,
        targetSocDC = 90.0,
    )

    @Test
    fun bmsCalibratedAc_estimateToPercent_and_inverseEstimateAtTime_matchAccurately() {
        val ev = sampleAcChargingEv()
        val model = ChargingEstimatorModel.from(ev)
        assertEquals(RateCalibrationSource.BMS_TIME_REMAINING, model.calibrationSource)

        val now = 1_798_500_000_000L
        // +30% to 80% should match OEM 10,800s (3h)
        val to80 = model.estimateToPercent(80.0, now)
        assertEquals(10_800L, to80.durationSeconds)
        assertEquals(240.0, to80.estimatedRangeLength, 0.1)
        assertFalse(to80.exceedsChargeLimit)

        // +40% to 90% exceeds limit and takes 14,400s (4h)
        val to90 = model.estimateToPercent(90.0, now)
        assertEquals(14_400L, to90.durationSeconds)
        assertEquals(270.0, to90.estimatedRangeLength, 0.1)
        assertTrue(to90.exceedsChargeLimit)

        // Inverse: at now + 4h, uncapped is 90%, capped at limit is 80%
        val at4h = model.estimateAtTime(now + 14_400_000L, now)
        assertEquals(90.0, at4h.projectedPercentUncapped, 0.05)
        assertEquals(80.0, at4h.projectedPercentCapped, 0.05)
        assertEquals(270.0, at4h.projectedRangeUncapped, 0.2)
        assertTrue(at4h.hitsChargeLimit)
    }

    @Test
    fun dcFastCharge_tapersPast80Percent_andInverseRoundTrips() {
        val dcEv = EvStatusDto(
            charging = true,
            chargeSpeed = 150.0,
            pluggedIn = true,
            plugType = 1,
            evRange = FuelRangeDto(DistanceDto(120.0, "miles"), 40.0),
            chargeTimeSeconds = 1200L, // 20 min for 40% -> 80%
            targetSocAC = 80.0,
            targetSocDC = 80.0,
        )
        val model = ChargingEstimatorModel.from(dcEv)
        val now = 1_798_500_000_000L

        val to80 = model.estimateToPercent(80.0, now)
        val to90 = model.estimateToPercent(90.0, now)
        assertEquals(1200L, to80.durationSeconds)
        // 80->90 on DC (2.2x taper) should take much more than 10/40 * 1200s (300s) -> ~660s extra
        assertTrue("Expected DC taper past 80%: ${to90.durationSeconds}s", to90.durationSeconds > 1800L)

        val inverse = model.estimateAtTime(to90.arrivalTimeMs, now)
        assertEquals(90.0, inverse.projectedPercentUncapped, 0.2)
    }

    @Test
    fun fallbackAssumedSpeed_worksWhenLiveTelemetryIsZero() {
        val zeroEv = sampleAcChargingEv(chargeTimeSeconds = 0L, chargeSpeedKw = 0.0)
        val model = ChargingEstimatorModel.from(zeroEv, fallbackKw = 11.0)
        assertEquals(RateCalibrationSource.ASSUMED_SPEED, model.calibrationSource)
        assertEquals(11.0, model.effectiveKw, 0.01)

        val to80 = model.estimateToPercent(80.0, 1_798_500_000_000L)
        assertTrue(to80.durationSeconds in 6000L..9000L)
    }

    @Test
    fun durationAndClockFormatters_handleSubMinuteHoursDaysAndMultiDayDates() {
        assertEquals("<1m", formatChargingDuration(30L))
        assertEquals("45m", formatChargingDuration(45 * 60L))
        assertEquals("1h", formatChargingDuration(3600L))
        assertEquals("2h 15m", formatChargingDuration((2 * 60 + 15) * 60L))
        assertEquals("1d 4h", formatChargingDuration(28 * 3600L))
        assertEquals("2d", formatChargingDuration(48 * 3600L))

        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 29, 22, 30, 0) // Tuesday Dec 29
            set(Calendar.MILLISECOND, 0)
        }
        val sameDayMs = baseCal.timeInMillis + 30 * 60_000L // Tue 11:00 PM
        val tomorrowMs = baseCal.timeInMillis + 3 * 3600_000L // Wed 1:30 AM (dayDiff = 1)
        val twoDaysMs = baseCal.timeInMillis + 40 * 3600_000L // Thu 2:30 PM (dayDiff = 2)
        val tenDaysMs = baseCal.timeInMillis + 10L * 86_400_000L // Fri Jan 8 (dayDiff = 10)

        assertFalse(formatArrivalClock(sameDayMs, baseCal.timeInMillis).startsWith("Tomorrow"))
        assertTrue(formatArrivalClock(tomorrowMs, baseCal.timeInMillis).startsWith("Tomorrow,"))
        val twoDaysFormatted = formatArrivalClock(twoDaysMs, baseCal.timeInMillis)
        assertFalse("2 days out should not say Tomorrow: $twoDaysFormatted", twoDaysFormatted.startsWith("Tomorrow"))
        assertTrue("Expected weekday for +2d: $twoDaysFormatted", twoDaysFormatted.startsWith("Thu,"))
        val tenDaysFormatted = formatArrivalClock(tenDaysMs, baseCal.timeInMillis)
        assertTrue("Expected Month/Day for +10d: $tenDaysFormatted", tenDaysFormatted.startsWith("Jan 8,"))
    }
}
