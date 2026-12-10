package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.health.LabResult
import site.shoyabsiddique.wristplanner.health.LabState
import site.shoyabsiddique.wristplanner.health.Labs
import java.time.LocalDate

class LabsTest {
    private val healthy = mapOf(
        "Albumin" to 4.5, "Creatinine" to 0.9, "Fasting glucose" to 90.0, "hs-CRP" to 1.0, "Lymphocytes" to 30.0,
        "MCV" to 90.0, "RDW-CV" to 13.0, "Alkaline phosphatase" to 70.0, "White blood cells" to 6.0,
    )

    @Test
    fun biologicalAgeMatchesThePublishedFormula() {
        assertEquals(24.0, Labs.biologicalAge(healthy, 30)!!, 0.05)
    }

    @Test
    fun biologicalAgeNeedsAllNineInTheRightUnits() {
        assertNull(Labs.biologicalAge(healthy - "MCV", 30))
        // Albumin in g/L instead of g/dL.
        assertNull(Labs.biologicalAge(healthy + ("Albumin" to 45.0), 30))
    }

    @Test
    fun rangesAndLatestValues() {
        assertEquals(LabState.Below, Labs.state("Vitamin D", 22.0))
        assertEquals(LabState.Within, Labs.state("LDL cholesterol", 96.0))
        assertEquals(LabState.Unknown, Labs.state("My own marker", 1.0))
        val day = LocalDate.of(2026, 12, 1)
        val results = listOf(LabResult(2, "TSH", "mIU/L", 2.0, day.plusDays(1)), LabResult(1, "TSH", "mIU/L", 5.0, day))
        assertEquals(2.0, Labs.latest(results).getValue("TSH").value, 0.0)
    }
}
