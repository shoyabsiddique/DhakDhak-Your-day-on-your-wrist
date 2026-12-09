package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.health.Metrics
import site.shoyabsiddique.wristplanner.health.Zone
import java.time.LocalDate
import java.time.ZoneId

class MetricsTest {
    private val zone = ZoneId.of("UTC")
    private fun at(day: Int, hour: Int) = LocalDate.of(2026, 12, day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun zonesFollowTheShareOfMaximum() {
        assertEquals(Zone.Rest, Zone.of(80, 190))
        assertEquals(Zone.Light, Zone.of(100, 190))
        assertEquals(Zone.Cardio, Zone.of(140, 190))
        assertEquals(Zone.Hard, Zone.of(160, 190))
        assertEquals(Zone.Peak, Zone.of(180, 190))
    }

    @Test
    fun restingRateAveragesTheLowestThreePerDay() {
        val samples = listOf(60, 62, 64, 90, 120).mapIndexed { i, v -> Sample(at(9, i), v) } +
            listOf(66, 68, 70, 100).mapIndexed { i, v -> Sample(at(10, i), v) }
        // Day one lows average 62, day two 68.
        assertEquals(65, Metrics.restingHeart(samples, zone))
    }

    @Test
    fun restingRateFallsBackToTheLowestAndIgnoresBadReadings() {
        assertEquals(72, Metrics.restingHeart(listOf(Sample(at(9, 1), 72), Sample(at(9, 2), 90), Sample(at(9, 3), 20)), zone))
        assertNull(Metrics.restingHeart(listOf(Sample(at(9, 1), 20), Sample(at(9, 2), 150)), zone))
    }

    @Test
    fun zoneSharesAddUpToOne() {
        val shares = Metrics.zoneShares(listOf(60, 100, 100, 140).map { Sample(0, it) }, 190)
        assertEquals(listOf(0.25f, 0.5f, 0.25f, 0f, 0f), shares)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), Metrics.zoneShares(emptyList(), 190))
    }

    @Test
    fun streakCountsDaysThatReachedTheGoal() {
        val steps = mapOf(
            LocalDate.of(2026, 12, 7) to 9000, LocalDate.of(2026, 12, 8) to 8500,
            LocalDate.of(2026, 12, 9) to 8000, LocalDate.of(2026, 12, 10) to 3000,
        )
        val today = LocalDate.of(2026, 12, 10)
        assertEquals(3, Metrics.streak(steps, 8000, today))
        assertEquals(4, Metrics.streak(steps + (today to 8001), 8000, today))
        assertEquals(0, Metrics.streak(steps, 9500, today))
    }

    @Test
    fun dailyStepsTakeTheHighestTotal() {
        val steps = Metrics.dailySteps(listOf(Sample(at(9, 1), 100), Sample(at(9, 20), 5000), Sample(at(10, 1), 40)), zone)
        assertEquals(5000, steps[LocalDate.of(2026, 12, 9)])
        assertEquals(40, steps[LocalDate.of(2026, 12, 10)])
    }
}
