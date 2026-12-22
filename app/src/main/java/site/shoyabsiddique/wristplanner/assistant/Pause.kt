package site.shoyabsiddique.wristplanner.assistant

/**
 * Tells when someone has finished speaking, from the loudness of each tenth of a second.
 * "Loud" is judged against the quietest slice so far, as every room and microphone differs.
 */
class Pause {
    enum class State { WAITING, TALKING, DONE, NOTHING }

    private var quietest = Double.MAX_VALUE
    private var loudRun = 0
    private var quietRun = 0
    private var slices = 0
    private var talking = false

    fun hear(level: Double): State {
        slices++
        quietest = minOf(quietest, level)
        // Capped, so that someone who talks without a breath from the start is still heard.
        val loud = level > (quietest * 3).coerceIn(LOWEST, HIGHEST)
        loudRun = if (loud) loudRun + 1 else 0
        quietRun = if (loud) 0 else quietRun + 1
        // A single loud slice is a knock, not speech.
        if (loudRun >= 2) talking = true
        return when {
            talking && (quietRun >= END_SLICES || slices >= MOST_SLICES) -> State.DONE
            talking -> State.TALKING
            slices >= WAIT_SLICES -> State.NOTHING
            else -> State.WAITING
        }
    }

    private companion object {
        const val LOWEST = 300.0
        const val HIGHEST = 1_500.0
        const val END_SLICES = 11
        const val WAIT_SLICES = 80
        const val MOST_SLICES = 200
    }
}
