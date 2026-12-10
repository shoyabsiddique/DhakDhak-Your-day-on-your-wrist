package site.shoyabsiddique.wristplanner.health

import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln

/** A blood marker with the range typical for adults. Laboratories differ, so theirs wins. */
data class Marker(val name: String, val unit: String, val low: Double? = null, val high: Double? = null)

data class LabResult(val id: Long, val marker: String, val unit: String, val value: Double, val date: LocalDate)

/** A document or a note kept on the phone. [file] is the stored file's name, if one is attached. */
data class HealthRecord(val id: Long, val title: String, val note: String, val date: LocalDate, val file: String?)

enum class LabState(val label: String) { Below("Below range"), Within("In range"), Above("Above range"), Unknown("") }

object Labs {
    /** The nine results the biological age is worked out from, in the units Indian reports usually use. */
    val ageMarkers = listOf(
        Marker("Albumin", "g/dL", 3.5, 5.0),
        Marker("Creatinine", "mg/dL", 0.6, 1.3),
        Marker("Fasting glucose", "mg/dL", 70.0, 99.0),
        Marker("hs-CRP", "mg/L", null, 3.0),
        Marker("Lymphocytes", "%", 20.0, 40.0),
        Marker("MCV", "fL", 80.0, 100.0),
        Marker("RDW-CV", "%", 11.5, 14.5),
        Marker("Alkaline phosphatase", "U/L", 40.0, 130.0),
        Marker("White blood cells", "thousand/µL", 4.0, 11.0),
    )

    val markers = ageMarkers + listOf(
        Marker("HbA1c", "%", 4.0, 5.6),
        Marker("Total cholesterol", "mg/dL", null, 200.0),
        Marker("LDL cholesterol", "mg/dL", null, 100.0),
        Marker("HDL cholesterol", "mg/dL", 40.0, null),
        Marker("Triglycerides", "mg/dL", null, 150.0),
        Marker("Haemoglobin", "g/dL", 12.0, 17.5),
        Marker("Vitamin D", "ng/mL", 30.0, 100.0),
        Marker("Vitamin B12", "pg/mL", 200.0, 900.0),
        Marker("TSH", "mIU/L", 0.4, 4.0),
    )

    fun state(name: String, value: Double): LabState {
        val marker = markers.firstOrNull { it.name == name } ?: return LabState.Unknown
        return when {
            marker.low != null && value < marker.low -> LabState.Below
            marker.high != null && value > marker.high -> LabState.Above
            else -> LabState.Within
        }
    }

    /** A value so far from the range that it was probably typed in another unit. */
    fun looksLikeAnotherUnit(name: String, value: Double): Boolean {
        val marker = markers.firstOrNull { it.name == name } ?: return false
        return (marker.high != null && marker.high > 3.0 && value > marker.high * 5) || (marker.low != null && value < marker.low / 5)
    }

    /** The newest value of each marker. */
    fun latest(results: List<LabResult>): Map<String, LabResult> =
        results.sortedWith(compareBy({ it.date }, { it.id })).associateBy { it.marker }

    /**
     * Phenotypic age (Levine and others, 2018) from nine blood markers and the calendar age.
     * Null while a marker is missing or looks like it is in the wrong unit.
     */
    fun biologicalAge(values: Map<String, Double>, age: Int): Double? {
        val v = ageMarkers.map { marker -> values[marker.name]?.takeUnless { looksLikeAnotherUnit(marker.name, it) } ?: return null }
        val (albumin, creatinine, glucose, crp, lymphocytes) = v
        val (mcv, rdw, phosphatase, cells) = v.drop(5)
        val sum = -19.907 -
            0.0336 * albumin * 10 +
            0.0095 * creatinine * 88.4 +
            0.1953 * glucose / 18.016 +
            0.0954 * ln(crp.coerceAtLeast(0.01) / 10) -
            0.0120 * lymphocytes +
            0.0268 * mcv +
            0.3306 * rdw +
            0.00188 * phosphatase +
            0.0554 * cells +
            0.0804 * age
        // The chance of dying within ten years that these markers suggest, turned back into an age.
        val risk = 1 - exp(-1.51714 * exp(sum) / 0.0076927)
        if (risk <= 0 || risk >= 1) return null
        return 141.50225 + ln(-0.00553 * ln(1 - risk)) / 0.090165
    }
}
