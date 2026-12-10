package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.workout.Cardio
import site.shoyabsiddique.wristplanner.workout.Plan
import site.shoyabsiddique.wristplanner.workout.Training
import java.time.LocalDate

class TrainingTest {
    private val cardio = Cardio(9, "Test", 60, 30, 10, 3, 0)

    @Test
    fun phasesLeaveOutTheLastRestAndEmptyParts() {
        assertEquals(listOf("Warm up", "Go", "Rest", "Go", "Rest", "Go"), Training.phases(cardio).map { it.name })
        assertEquals(170, Training.length(cardio))
    }

    @Test
    fun positionFindsThePhaseAndTimeLeft() {
        val phases = Training.phases(cardio)
        assertEquals(0 to 60, Training.position(phases, 0))
        assertEquals(1 to 30, Training.position(phases, 60))
        assertEquals(2 to 1, Training.position(phases, 99))
        assertNull(Training.position(phases, 170))
    }

    @Test
    fun weeksRunMondayToSunday() {
        // 10 December 2026 is a Thursday.
        val plan = Plan("P", LocalDate.of(2026, 12, 10), 8, emptyMap())
        assertEquals(1, Training.week(plan, LocalDate.of(2026, 12, 13)))
        assertEquals(2, Training.week(plan, LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDate.of(2026, 12, 7), Training.weekDates(LocalDate.of(2026, 12, 10)).first())
    }
}
