package site.shoyabsiddique.wristplanner.health

import site.shoyabsiddique.wristplanner.data.Sample

/** Heart readings taken during a night, for drawing over its stages. */
object SleepHeart {
    /** The average of the readings from [from] up to [to], or null when there are none. */
    fun average(samples: List<Sample>, from: Long, to: Long): Int? =
        samples.filter { it.at >= from && it.at < to }.map { it.value }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }

    /** Readings split wherever more than [gap] passes without one, so a line never bridges a silence. */
    fun runs(samples: List<Sample>, gap: Long): List<List<Sample>> {
        val runs = mutableListOf<MutableList<Sample>>()
        samples.forEach {
            val run = runs.lastOrNull()
            if (run != null && it.at - run.last().at <= gap) run.add(it) else runs.add(mutableListOf(it))
        }
        return runs
    }
}
