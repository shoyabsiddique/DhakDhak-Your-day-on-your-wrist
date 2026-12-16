package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.health.SleepHeart

class SleepHeartTest {
    private val samples = listOf(Sample(0, 60), Sample(10, 63), Sample(50, 55))

    @Test
    fun averageTakesOnlyTheReadingsInside() {
        assertEquals(62, SleepHeart.average(samples, 0, 50))
        assertEquals(55, SleepHeart.average(samples, 50, 60))
        assertNull(SleepHeart.average(samples, 20, 40))
    }

    @Test
    fun runsBreakAtLongSilences() {
        assertEquals(listOf(samples.take(2), samples.drop(2)), SleepHeart.runs(samples, 20))
        assertEquals(emptyList<List<Sample>>(), SleepHeart.runs(emptyList(), 20))
    }
}
