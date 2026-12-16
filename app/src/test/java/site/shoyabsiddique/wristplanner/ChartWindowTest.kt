package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.ui.ChartWindow
import site.shoyabsiddique.wristplanner.ui.blockAt

class ChartWindowTest {
    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        val window = ChartWindow().zoom(4f, 0.75f, 0.01f)
        assertTrue(window.zoomed)
        assertEquals(0.25f, window.width, 0.0001f)
        assertEquals(0.75f, window.at(0.75f), 0.0001f)
    }

    @Test
    fun zoomStaysWithinItsLimits() {
        assertEquals(0.1f, ChartWindow().zoom(1000f, 0.5f, 0.1f).width, 0.0001f)
        assertFalse(ChartWindow(0.4f, 0.6f).zoom(0.001f, 0.5f, 0.1f).zoomed)
        // Fewer points than the narrowest view: nothing to zoom into.
        assertFalse(ChartWindow().zoom(3f, 0.5f, 2f).zoomed)
    }

    @Test
    fun panStopsAtTheEnds() {
        val window = ChartWindow(0.5f, 0.75f)
        assertEquals(0.625f, window.pan(0.5f).low, 0.0001f)
        assertEquals(1f, window.pan(10f).high, 0.0001f)
        assertEquals(0f, window.pan(-10f).low, 0.0001f)
    }

    @Test
    fun blockAtFindsTheStageUnderTheFinger() {
        val lengths = listOf(10, 30, 60)
        assertEquals(0, blockAt(lengths, 0f))
        assertEquals(1, blockAt(lengths, 0.1f))
        assertEquals(2, blockAt(lengths, 0.5f))
        assertEquals(2, blockAt(lengths, 1f))
    }
}
