package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Test
import site.shoyabsiddique.wristplanner.strength.Freshness
import site.shoyabsiddique.wristplanner.strength.Muscle
import site.shoyabsiddique.wristplanner.strength.SetLog
import site.shoyabsiddique.wristplanner.strength.Strength

class StrengthTest {
    private val hour = 3_600_000L
    private fun sets(count: Int, at: Long) = List(count) { SetLog(at, "Squat", Muscle.Legs, 60.0, 8) }

    @Test
    fun oneRepMaxFollowsEpley() {
        assertEquals(100.0, Strength.oneRepMax(100.0, 1), 0.001)
        assertEquals(80.0, Strength.oneRepMax(60.0, 10), 0.001)
        assertEquals(0.0, Strength.oneRepMax(0.0, 10), 0.001)
    }

    @Test
    fun platesFillEachSide() {
        assertEquals(listOf(15.0, 2.5), Strength.platesPerSide(55.0))
        assertEquals(listOf(25.0, 25.0, 1.25), Strength.platesPerSide(122.5))
        assertEquals(emptyList<Double>(), Strength.platesPerSide(20.0))
        assertEquals(emptyList<Double>(), Strength.platesPerSide(10.0))
    }

    @Test
    fun musclesRecoverOverThreeDays() {
        val now = 100 * hour
        assertEquals(100, Strength.freshness(emptyList(), Muscle.Legs, now))
        assertEquals(20, Strength.freshness(sets(8, now), Muscle.Legs, now))
        assertEquals(60, Strength.freshness(sets(8, now - 36 * hour), Muscle.Legs, now))
        assertEquals(100, Strength.freshness(sets(8, now - 72 * hour), Muscle.Legs, now))
        assertEquals(100, Strength.freshness(sets(8, now), Muscle.Chest, now))
        assertEquals(Freshness.Tired, Strength.state(20))
        assertEquals(Freshness.Fresh, Strength.state(100))
    }
}
