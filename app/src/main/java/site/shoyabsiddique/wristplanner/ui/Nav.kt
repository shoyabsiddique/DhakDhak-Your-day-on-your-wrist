package site.shoyabsiddique.wristplanner.ui

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Where to go next, set by a widget tap and read once by the app.
 * Values: "activity", "goals", "schedule", "workouts", "metric:<Metric name>", "workout:<start millis>".
 */
object Nav {
    val target = MutableStateFlow<String?>(null)
    const val EXTRA = "open"
}
