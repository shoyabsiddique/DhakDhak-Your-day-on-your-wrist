package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.health.Sleep
import site.shoyabsiddique.wristplanner.health.Stage
import java.time.LocalDate
import java.time.LocalDateTime

class SleepTest {
    private val date = LocalDate.of(2026, 12, 10)

    @Test
    fun readsStagesAndAddsThemUp() {
        // Light 02:41, deep 03:06, REM 03:30, awake 04:00.
        val marks = Sleep.marks(listOf(1, 2, 41, 2, 3, 6, 3, 3, 30, 0, 4, 0))!!
        val night = Sleep.night(date, marks)!!
        assertEquals(25, night.minutes(Stage.Light))
        assertEquals(24, night.minutes(Stage.Deep))
        assertEquals(30, night.minutes(Stage.Rem))
        assertEquals(79, night.asleep)
        assertEquals(LocalDateTime.of(2026, 12, 10, 2, 41), night.bedtime)
    }

    @Test
    fun aNightCanStartBeforeMidnight() {
        val night = Sleep.night(date, Sleep.marks(listOf(1, 23, 30, 0, 6, 0))!!)!!
        assertEquals(LocalDateTime.of(2026, 12, 9, 23, 30), night.bedtime)
        assertEquals(390, night.asleep)
    }

    @Test
    fun rejectsOtherPackets() {
        assertNull(Sleep.marks(listOf(1, 2)))
        assertNull(Sleep.marks(listOf(9, 2, 41)))
        assertNull(Sleep.night(date, Sleep.marks(listOf(0, 0, 0))!!))
    }

    @Test
    fun datesANightFromWhenItIsAskedFor() {
        val marks = Sleep.marks(listOf(1, 1, 0, 0, 8, 0))!!
        assertEquals(date, Sleep.wakeDate(marks, 0, date.atTime(9, 0)))
        assertEquals(date.minusDays(1), Sleep.wakeDate(marks, 1, date.atTime(9, 0)))
        // After 20:00 the watch's day has moved on, but last night still ended this morning.
        assertEquals(date, Sleep.wakeDate(marks, 0, date.atTime(21, 0)))
    }
}
