package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.SleepSegment
import site.shoyabsiddique.wristplanner.health.SleepStats
import site.shoyabsiddique.wristplanner.health.Stage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class SleepStatsTest {
    private val zone = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 1, 10)
    private fun t(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 1, 10, hour, minute)
    private fun seg(stage: Stage, from: LocalDateTime, minutes: Long) = SleepSegment(stage, from, from.plusMinutes(minutes))

    // 22:30 awake 20m, light 100m, awake 3m, deep 60m, awake 12m, rem 90m, light 60m, awake 10m
    private val night = Night(
        day,
        listOf(
            seg(Stage.Awake, t(0, 0), 20), seg(Stage.Light, t(0, 20), 100), seg(Stage.Awake, t(2, 0), 3),
            seg(Stage.Deep, t(2, 3), 60), seg(Stage.Awake, t(3, 3), 12), seg(Stage.Rem, t(3, 15), 90),
            seg(Stage.Light, t(4, 45), 60), seg(Stage.Awake, t(5, 45), 10),
        ),
    )

    @Test
    fun wakeUpsCountOnlyBetweenFirstAndLastSleep() {
        val s = SleepStats.summary(night, null)
        assertEquals(1, s.fullAwakenings)
        assertEquals(12, s.longAwakeMinutes)
        assertEquals(1, s.restlessMoments)
        assertNull(s.minutesToSleep)
    }

    @Test
    fun efficiencyUsesTimeInBed() {
        // 310 minutes asleep out of 355 from midnight to 05:55 is 87 percent.
        assertEquals(87, SleepStats.summary(night, null).efficiency)
        // Getting into bed an hour earlier lowers it and gives the time it took to fall asleep.
        val early = SleepStats.summary(night, t(0).minusHours(1))
        assertEquals(74, early.efficiency)
        assertEquals(80, early.minutesToSleep)
    }

    @Test
    fun inBedMatchesTheNightThatFollows() {
        val press = t(23, 40).minusDays(1).toInstant(zone).toEpochMilli()
        assertEquals(t(23, 40).minusDays(1), SleepStats.inBedFor(night, listOf(press), zone))
        val tooEarly = t(0).minusHours(5).toInstant(zone).toEpochMilli()
        assertNull(SleepStats.inBedFor(night, listOf(tooEarly), zone))
        // Pressed after the first sleep had begun.
        assertNull(SleepStats.inBedFor(night, listOf(t(2).toInstant(zone).toEpochMilli()), zone))
    }

    @Test
    fun aTapWaitsUntilANightUsesIt() {
        val press = t(23, 40).minusDays(1).toInstant(zone).toEpochMilli()
        val now = t(1).toInstant(zone).toEpochMilli()
        assertEquals(press, SleepStats.pending(emptyList(), listOf(press), now, zone))
        assertNull(SleepStats.pending(listOf(night), listOf(press), now, zone))
        assertNull(SleepStats.pending(emptyList(), listOf(press), now + 15 * 3_600_000L, zone))
    }

    @Test
    fun scoreRewardsDurationAndSoundSleep() {
        val good = SleepStats.score(night, SleepStats.summary(night, null), 5)
        // No bedtime known, so four parts out of 90 points scale to 100.
        assertEquals(4, good.parts.size)
        assertEquals("Excellent", good.label)
        val short = SleepStats.score(night, SleepStats.summary(night, null), 10)
        assertEquals(true, short.total < good.total)
    }

    @Test
    fun fallingAsleepFastScoresFull() {
        val quick = SleepStats.summary(night, t(0, 20).minusMinutes(10))
        assertEquals(10, SleepStats.score(night, quick, 5).parts.last().points)
        val slow = SleepStats.summary(night, t(0).minusHours(2))
        assertEquals(0, SleepStats.score(night, slow, 5).parts.last().points)
    }

    @Test
    fun spreadAndUsualNeedThreeNights() {
        assertNull(SleepStats.spread(listOf(1, 2)))
        assertEquals(0, SleepStats.spread(listOf(60, 60, 60)))
        assertEquals(8, SleepStats.spread(listOf(50, 60, 70, 60, 50, 70)))
        assertEquals(1, SleepStats.eveningMinute(t(18, 1)))
        assertEquals(360, SleepStats.eveningMinute(t(0, 0)))
        assertNull(SleepStats.usual(listOf(night), night) { it.asleep })
        val before = (1L..3L).map { Night(day.minusDays(it), night.segments) }
        assertEquals(night.asleep, SleepStats.usual(before + night, night) { it.asleep })
    }
}
