package site.shoyabsiddique.wristplanner.ui

/** The part of a chart on screen, as fractions of the whole: 0 is the first point, 1 the last. */
data class ChartWindow(val low: Float = 0f, val high: Float = 1f) {
    val width get() = high - low
    val zoomed get() = width < 0.999f

    /** The fraction of the whole chart found at [screen], 0 at the left edge and 1 at the right. */
    fun at(screen: Float): Float = low + screen * width

    /**
     * Magnified by [factor] with whatever is at [focus] (a screen fraction) staying put. It never
     * shows less than [narrowest] of the chart, nor more than all of it.
     */
    fun zoom(factor: Float, focus: Float, narrowest: Float): ChartWindow {
        val wide = (width / factor).coerceIn(narrowest.coerceIn(0.001f, 1f), 1f)
        return from(at(focus) - focus * wide, wide)
    }

    /** Moved right by [screens] screen widths, stopping at either end. */
    fun pan(screens: Float): ChartWindow = from(low + screens * width, width)

    private fun from(start: Float, wide: Float): ChartWindow {
        val low = start.coerceIn(0f, 1f - wide)
        return ChartWindow(low, low + wide)
    }
}

/** The block under [fraction] of a chart made of blocks [lengths] wide, laid end to end. */
fun blockAt(lengths: List<Int>, fraction: Float): Int {
    val point = fraction * lengths.sum()
    var end = 0
    lengths.forEachIndexed { i, length ->
        end += length
        if (point < end) return i
    }
    return lengths.lastIndex
}
