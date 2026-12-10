package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.health.Daily
import site.shoyabsiddique.wristplanner.health.Standing
import java.time.LocalDate

class DailyTest {
    private val start = LocalDate.of(2026, 12, 1)

    @Test
    fun usualRangeNeedsAWeekAndIgnoresTheExtremes() {
        assertNull(Daily.usualRange(listOf(50, 51, 52)))
        val range = Daily.usualRange(listOf(30, 50, 51, 52, 53, 54, 55, 56, 57, 58, 90))!!
        assertEquals(50..58, range)
        assertEquals(Standing.High, Daily.standing(70, range))
        assertEquals(Standing.Low, Daily.standing(40, range))
        assertEquals(Standing.Usual, Daily.standing(55, range))
        assertEquals(Standing.Learning, Daily.standing(55, null))
    }

    @Test
    fun habitEffectsCompareTheNextMorning() {
        val journal = (0L..5L).associate { start.plusDays(it) to if (it < 3) setOf("Late meal") else emptySet() }
        val sleep = (1L..6L).associate { start.plusDays(it) to if (it <= 3) 60 else 75 }
        val effect = Daily.effects(journal, sleep).single()
        assertEquals(-15, effect.difference)
        assertEquals(3, effect.with)
        assertTrue(Daily.effects(journal, sleep.filterKeys { it < start.plusDays(4) }).isEmpty())
    }

    @Test
    fun cycleUsesTheAverageGapBetweenPeriods() {
        val one = Daily.cycle(listOf(start), start.plusDays(9))!!
        assertEquals(10, one.day)
        assertEquals(28, one.length)
        assertEquals(false, one.learned)
        val two = Daily.cycle(listOf(start, start.plusDays(30)), start.plusDays(30))!!
        assertEquals(1, two.day)
        assertEquals(start.plusDays(60), two.next)
        assertNull(Daily.cycle(emptyList(), start))
    }
}
