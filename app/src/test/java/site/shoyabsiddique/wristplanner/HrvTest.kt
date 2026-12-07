package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.hrv.Hrv
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class HrvTest {
    private val times = DoubleArray(60 * 30) { it / 30.0 }

    /** A drifting, slightly noisy brightness that dips once at each beat. */
    private fun finger(vararg gaps: Double): DoubleArray {
        val beats = generateSequence(0 to 0.4) { (i, at) -> i + 1 to at + gaps[i % gaps.size] }
            .map { it.second }.takeWhile { it < 61 }.toList()
        val noise = Random(1)
        return DoubleArray(times.size) { n ->
            val t = times[n]
            val pulse = beats.sumOf { exp(-(t - it) * (t - it) / (2 * 0.08 * 0.08)) }
            140 + 5 * sin(t / 3) - 3 * pulse + (noise.nextDouble() - 0.5) * 0.2
        }
    }

    @Test fun findsPulseAndVariability() {
        val result = Hrv.analyse(times, finger(0.87, 0.93))!!
        assertEquals(67.0, result.pulse.toDouble(), 1.0)
        assertEquals(60.0, result.rmssd.toDouble(), 8.0)
    }

    @Test fun steadyHeartHasLittleVariability() {
        val result = Hrv.analyse(times, finger(0.8))!!
        assertEquals(75.0, result.pulse.toDouble(), 1.0)
        assertEquals(0.0, result.rmssd.toDouble(), 10.0)
    }

    @Test fun fastPulseIsNotHalved() {
        assertEquals(130.0, Hrv.analyse(times, finger(60.0 / 130))!!.pulse.toDouble(), 2.0)
    }

    @Test fun noiseGivesNoReading() {
        repeat(20) { seed ->
            val noise = Random(seed)
            assertNull(Hrv.analyse(times, DoubleArray(times.size) { 140 + noise.nextDouble() * 4 }))
        }
    }

    @Test fun comparesWithOwnReadingsOnlyAfterEnoughOfThem() {
        assertEquals(true, Hrv.compare(40, listOf(50, 52)).startsWith("Building"))
        val usual = listOf(48, 50, 52, 49, 51)
        assertEquals(true, Hrv.compare(30, usual).startsWith("Lower"))
        assertEquals(true, Hrv.compare(51, usual).startsWith("Close"))
        assertEquals(true, Hrv.compare(70, usual).startsWith("Higher"))
    }
}
