package site.shoyabsiddique.wristplanner.widget

/** The home-screen widgets. [w] and [h] are the default size in dp, used until the launcher reports one. */
enum class Kind(val label: String, val w: Float, val h: Float, val hits: Hits = Hits.None) {
    Rings("Activity rings", 110f, 110f),
    StepsHeart("Steps and heart rate", 250f, 110f),
    RestingZones("Resting rate and zones", 250f, 110f),
    LastWorkout("Last workout", 250f, 110f),
    NextGoals("Next up and goals", 250f, 60f),
    StepGoal("Step goal", 110f, 110f),
    Streak("Streak", 110f, 110f),
    WeeklySteps("Weekly steps", 250f, 110f),
    HeartLine("Heart rate line", 250f, 110f),
    Checklist("Reminder checklist", 250f, 180f, Hits.Rows),
    Oxygen("Blood oxygen", 110f, 60f),
    Variability("Variability", 110f, 60f),
    Quick("Quick actions", 250f, 60f, Hits.Columns),
}

/** Whether the widget has separate tap areas besides the whole widget. */
enum class Hits { None, Columns, Rows }
