package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Test
import site.shoyabsiddique.wristplanner.assistant.Pause

class PauseTest {
    private fun Pause.hear(level: Double, times: Int) = (1..times).map { hear(level) }.last()

    @Test
    fun speechThenASecondOfQuietIsTheEnd() {
        val pause = Pause()
        assertEquals(Pause.State.WAITING, pause.hear(80.0, 5))
        assertEquals(Pause.State.TALKING, pause.hear(2_000.0, 10))
        assertEquals(Pause.State.TALKING, pause.hear(90.0, 10))
        assertEquals(Pause.State.DONE, pause.hear(90.0))
    }

    @Test
    fun aShortBreathDoesNotEndIt() {
        val pause = Pause()
        pause.hear(80.0, 3)
        pause.hear(2_000.0, 5)
        pause.hear(80.0, 6)
        assertEquals(Pause.State.TALKING, pause.hear(2_000.0, 5))
    }

    @Test
    fun aKnockOrSilenceIsNothing() {
        val pause = Pause()
        pause.hear(80.0, 5)
        pause.hear(5_000.0)
        assertEquals(Pause.State.NOTHING, pause.hear(80.0, 74))
    }

    @Test
    fun talkingFromTheStartIsHeard() {
        assertEquals(Pause.State.TALKING, Pause().hear(2_000.0, 3))
    }
}
