package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.health.Body
import site.shoyabsiddique.wristplanner.health.BodyAge
import site.shoyabsiddique.wristplanner.health.Habits

class BodyAgeTest {
    @Test
    fun vo2maxFromHeartRates() {
        assertEquals(48.45, BodyAge.vo2max(60, 190), 0.01)
    }

    @Test
    fun peakHeartUsesTheHigherOfFormulaAndWhatWasSeen() {
        assertEquals(187, BodyAge.peakHeart(30, null))
        assertEquals(187, BodyAge.peakHeart(30, 150))
        assertEquals(195, BodyAge.peakHeart(30, 195))
        // A reading that cannot be real is ignored.
        assertEquals(187, BodyAge.peakHeart(30, 250))
    }

    @Test
    fun fitnessAgeMatchesTheMedianAtThatAge() {
        val median = BodyAge.medianVo2(true, 45.0)
        assertEquals(45.0, BodyAge.ageForVo2(true, median), 0.01)
        // Fitter than the median is younger, less fit is older.
        assertTrue(BodyAge.ageForVo2(true, median + 5) < 45.0)
        assertTrue(BodyAge.ageForVo2(true, median - 5) > 45.0)
        assertEquals(18.0, BodyAge.ageForVo2(false, 80.0), 0.01)
    }

    @Test
    fun fitnessAgeNeedsAPlausibleRestingRate() {
        assertNull(BodyAge.fitnessAge(true, 30, null, null))
        assertNull(BodyAge.fitnessAge(true, 30, 20, null))
        val result = BodyAge.fitnessAge(true, 30, 60, null)!!
        assertEquals(187, result.peak)
        assertTrue(result.age < 30)
    }

    @Test
    fun lifestyleAddsAndTakesOffYears() {
        val active = Habits(resting = 55, observedPeak = null, steps = 11_000, sleepHours = 7.5, sessionsPerWeek = 4.0)
        val body = Body(male = true, heightCm = 175, weightKg = 70.0, waistCm = null)
        val good = BodyAge.lifestyle(30, body, active)!!
        assertTrue(good.age < 30)
        val poor = BodyAge.lifestyle(30, body, Habits(85, null, 2_500, 5.0, 0.0))!!
        assertTrue(poor.age > 30)
    }

    @Test
    fun lifestyleIsCappedAndNeedsThreeFactors() {
        val worst = Habits(95, null, 1_000, 4.0, 0.0)
        val result = BodyAge.lifestyle(40, Body(true, 170, 130.0, 130), worst)!!
        assertEquals(40 + BodyAge.LIFESTYLE_LIMIT, result.age, 0.001)
        // Only exercise and nothing else has data.
        assertNull(BodyAge.lifestyle(40, null, Habits(null, null, null, null, 2.0)))
        assertNotNull(BodyAge.lifestyle(40, null, Habits(60, null, 8_000, null, 2.0)))
    }

    @Test
    fun curveHoldsBeyondTheEnds() {
        val points = listOf(0.0 to 1.0, 10.0 to 3.0)
        assertEquals(2.0, BodyAge.curve(points, 5.0), 0.001)
        assertEquals(1.0, BodyAge.curve(points, -4.0), 0.001)
        assertEquals(3.0, BodyAge.curve(points, 40.0), 0.001)
    }
}
