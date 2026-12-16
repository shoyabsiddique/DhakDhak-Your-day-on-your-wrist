package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.health.Load
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.ScoreInput
import site.shoyabsiddique.wristplanner.health.ScoreMath
import site.shoyabsiddique.wristplanner.health.SleepSegment
import site.shoyabsiddique.wristplanner.health.Stage
import site.shoyabsiddique.wristplanner.health.Stress
import java.time.LocalDate
import java.time.ZoneId

class ScoresTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 20)
    private fun at(date: LocalDate, hour: Int, minute: Int = 0) = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** Eight hours: 4h light, 2h deep, 2h REM. */
    private val goodNight = Night(
        today,
        listOf(
            SleepSegment(Stage.Light, today.atTime(0, 0), today.atTime(4, 0)),
            SleepSegment(Stage.Deep, today.atTime(4, 0), today.atTime(6, 0)),
            SleepSegment(Stage.Rem, today.atTime(6, 0), today.atTime(8, 0)),
        ),
    )

    private fun input(heart: List<Sample> = emptyList(), hrv: List<Sample> = emptyList(), night: Night? = goodNight) =
        ScoreInput(at(today, 12), heart, hrv, emptyList(), emptyList(), night, 8, 190, zone, nights)

    /** The same night on each of the last six days. */
    private val nights = (0L..5L).map { back ->
        Night(today.minusDays(back), goodNight.segments.map { it.copy(start = it.start.minusDays(back), end = it.end.minusDays(back)) })
    }

    private fun morning(date: LocalDate, bpm: Int) = (0..2).map { Sample(at(date, 2, it * 5), bpm) }

    @Test
    fun aFullCalmNightScoresOneHundred() {
        assertEquals(100, ScoreMath.sleep(goodNight, 8))
    }

    @Test
    fun nothingIsShownWithoutData() {
        val scores = ScoreMath.compute(input(night = null))
        assertNull(scores.sleep)
        assertNull(scores.recovery)
        assertNull(scores.strain)
        assertNull(scores.stress)
        assertNull(scores.energy)
        assertNull(scores.load)
    }

    @Test
    fun recoveryNeedsAUsualToCompareWith() {
        assertNull(ScoreMath.compute(input(heart = morning(today, 55))).recovery)
    }

    @Test
    fun recoveryFallsWhenTheRestingRateRises() {
        val before = (1L..5L).flatMap { morning(today.minusDays(it), 55) }
        val usual = ScoreMath.compute(input(before + morning(today, 55))).recovery!!
        val raised = ScoreMath.compute(input(before + morning(today, 62))).recovery!!
        assertEquals(55, usual.restingUsual)
        assertTrue(raised.score < usual.score)
        assertNull(usual.hrvToday)
    }

    @Test
    fun harderReadingsMeanMoreStrain() {
        val easy = ScoreMath.load((0..11).map { Sample(it * 300_000L, 80) }, emptyList(), 0, 55, 190)
        val hard = ScoreMath.load((0..11).map { Sample(it * 300_000L, 150) }, emptyList(), 0, 55, 190)
        assertEquals(0.0, easy, 0.001)
        assertTrue(hard > 40)
        assertTrue(ScoreMath.strain(hard) in 1f..21f)
    }

    @Test
    fun stressFollowsTheHeartRateOfTheLastTwoHours() {
        val before = (1L..5L).flatMap { morning(today.minusDays(it), 55) }
        val now = (0..3).map { Sample(at(today, 11, it * 5), 95) }
        assertEquals(Stress.High, ScoreMath.compute(input(before + now)).stress)
    }

    @Test
    fun trainingLoadWaitsForTwoWeeks() {
        fun days(count: Long) = (0L until count).flatMap { d ->
            (0..5).map { Sample(at(today.minusDays(d), 9, it * 5), 150) }
        }.sortedBy { it.at }
        assertNull(ScoreMath.compute(input(days(10))).load)
        assertEquals(Load.Balanced, ScoreMath.compute(input(days(20))).load)
        assertNotNull(ScoreMath.compute(input(days(20))).energy)
    }
}
