package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Test
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.RestingReadings
import site.shoyabsiddique.wristplanner.health.SleepSegment
import site.shoyabsiddique.wristplanner.health.Stage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class RestingReadingsTest {
    private val zone = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 1, 10)
    private fun at(hour: Int, minute: Int = 0, date: LocalDate = day) =
        date.atTime(hour, minute).toInstant(zone).toEpochMilli()
    private val night = Night(day, listOf(SleepSegment(Stage.Light, LocalDateTime.of(2026, 1, 10, 1, 0), LocalDateTime.of(2026, 1, 10, 8, 0))))

    @Test
    fun sleepingReadingsAreTheOnesInsideTheNight() {
        val heart = listOf(Sample(at(3), 52), Sample(at(12), 70))
        assertEquals(listOf(heart[0]), RestingReadings.asleep(heart, listOf(night), zone)[day])
    }

    @Test
    fun awakeLeavesOutSleepAndWalking() {
        val heart = listOf(Sample(at(3), 52), Sample(at(12), 90), Sample(at(15), 68))
        val steps = listOf(Sample(at(11, 55), 100), Sample(at(12), 900))
        assertEquals(listOf(heart[2]), RestingReadings.awakeStill(heart, listOf(night), steps, zone))
    }

    @Test
    fun awakeSkipsLikelySleepHoursWithoutANight() {
        val heart = listOf(Sample(at(3), 52), Sample(at(23), 55), Sample(at(14), 66))
        assertEquals(listOf(heart[2]), RestingReadings.awakeStill(heart, emptyList(), emptyList(), zone))
    }
}
