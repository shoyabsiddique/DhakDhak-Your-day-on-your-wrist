package site.shoyabsiddique.wristplanner.rules

/** What can start a custom rule. [options] are the choices for its number, if it has one. */
enum class When(val label: String, val group: String, val options: List<String> = emptyList(), val unit: String = "") {
    FindPhone("Find phone is pressed on the watch", "Watch buttons"),
    RemoteNext("Next is pressed in remote mode", "Watch buttons"),
    RemotePrevious("Previous is pressed in remote mode", "Watch buttons"),
    RemotePlay("Play is pressed in remote mode", "Watch buttons"),
    HeartAbove("Heart rate goes above, while still", "Health", listOf("90", "100", "110", "120"), " bpm"),
    SpO2Below("Blood oxygen is below", "Health", listOf("90", "92", "94"), "%"),
    StepGoal("I reach my step goal", "Health"),
    NightSynced("Last night's sleep arrives", "Sleep"),
    InBed("I tap I'm in bed", "Sleep"),
    WorkoutDone("A workout finishes", "Activity"),
    ReminderDone("I mark a reminder done", "Reminders"),
    ReminderMissed("A reminder is missed", "Reminders"),
    AtTime("It is a set time", "Time", listOf("07:00", "09:00", "13:00", "18:00", "22:00")),
    Every("Every so often", "Time", listOf("15", "30", "60", "120"), " min"),
    Charger("The phone is plugged in", "Phone"),
}

enum class Condition(val label: String) {
    Daytime("Between 09:00 and 21:00"),
    Weekdays("Monday to Friday"),
    Connected("Watch is connected"),
    Battery("Watch battery above 20%"),
    NotInMeeting("Not in a meeting"),
    Cooldown("Not run in the last 30 min"),
}

enum class Kind(val label: String, val hint: String) {
    CallApi("Call an API", "Send a request and use the reply"),
    ShowText("Show on watch", "A line of text, with live values"),
    Ring("Ring the watch", "Buzz and beep"),
    NotifyPhone("Notify my phone", "A notification on this phone"),
    Measure("Take a heart rate reading", "About 50 seconds"),
    Torch("Toggle the torch", "Phone flashlight"),
    Wait("Wait", "Pause before the next step"),
}

/** One thing a custom rule does. Only the fields its [kind] needs are used. */
data class Step(
    val kind: Kind,
    val text: String = "",
    val method: String = "GET",
    val url: String = "",
    val headers: String = "",
    val body: String = "",
    val replyPath: String = "",
    val minutes: Int = 1,
) {
    fun summary(): String = when (kind) {
        Kind.CallApi -> if (url.isEmpty()) "Not set up yet" else "$method $url"
        Kind.ShowText, Kind.NotifyPhone -> text.ifEmpty { "No text yet" }
        Kind.Wait -> "$minutes min"
        else -> kind.hint
    }
}

data class CustomRule(
    val id: Int,
    val name: String = "",
    val on: When = When.FindPhone,
    val value: String = on.options.firstOrNull().orEmpty(),
    val conditions: List<Condition> = emptyList(),
    val steps: List<Step> = emptyList(),
    val enabled: Boolean = true,
) {
    fun sentence(): String {
        val start = "When " + on.label.replaceFirstChar { it.lowercase() }.replace("i ", "I ") +
            if (value.isEmpty()) "" else " $value${on.unit}"
        val then = steps.joinToString(", then ") { it.kind.label.replaceFirstChar { c -> c.lowercase() } }
        return if (then.isEmpty()) start else "$start, $then."
    }
}

/** Values that can be put into text, addresses and bodies. */
val PLACEHOLDERS = listOf("{heart_rate}", "{steps}", "{sleep_score}", "{sleep_hours}", "{battery}", "{time}", "{reply}")

/** Starting points for common services. Addresses and keys are for the user to fill in. */
val READY_MADE = listOf(
    "Home Assistant" to Step(
        Kind.CallApi, method = "POST", url = "http://homeassistant.local:8123/api/services/light/toggle",
        headers = "Authorization: Bearer YOUR_TOKEN", body = "{\"entity_id\": \"light.room\"}",
    ),
    "ntfy" to Step(Kind.CallApi, method = "POST", url = "https://ntfy.sh/YOUR_TOPIC", body = "Steps so far: {steps}"),
    "Telegram" to Step(
        Kind.CallApi, method = "POST", url = "https://api.telegram.org/botYOUR_TOKEN/sendMessage",
        headers = "Content-Type: application/json", body = "{\"chat_id\": \"YOUR_CHAT\", \"text\": \"Heart rate {heart_rate}\"}",
    ),
    "Slack" to Step(
        Kind.CallApi, method = "POST", url = "https://hooks.slack.com/services/YOUR_HOOK",
        headers = "Content-Type: application/json", body = "{\"text\": \"Slept {sleep_hours}, score {sleep_score}\"}",
    ),
    "Weather" to Step(
        Kind.CallApi, url = "https://api.open-meteo.com/v1/forecast?latitude=YOUR_LAT&longitude=YOUR_LON&current=temperature_2m",
        replyPath = "current.temperature_2m",
    ),
)
