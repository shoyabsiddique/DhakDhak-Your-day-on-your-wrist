package site.shoyabsiddique.wristplanner.assistant

/** What the assistant understood. Nothing here needs a phone, so it can be tested on its own. */
sealed interface Command {
    data object NextMeeting : Command
    data object Agenda : Command
    data object Sleep : Command
    data object HeartRate : Command
    data object Steps : Command
    data object Battery : Command
    data object Time : Command
    data class Remind(val sentence: String) : Command
    data class Rule(val id: Int) : Command
    data object Continue : Command
    data object Unknown : Command
}

private fun words(text: String) =
    " " + text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "

/** Asks for the rest of an answer the watch hung up on. Only these alone, not inside a question. */
private val MORE = setOf("continue", "go on", "say more", "carry on", "the rest", "tell me more")

/** [rules] are the custom rules that can be asked for, as id and name. */
fun command(said: String, rules: List<Pair<Int, String>> = emptyList()): Command {
    val text = words(said)
    fun has(pattern: String) = Regex(" (?:$pattern) ").containsMatchIn(text)
    // A reminder may mention anything, sleep or steps included, so it is looked at first.
    if (has("remind me|set a reminder")) {
        return Command.Remind(said.replace(Regex("(?i)\\bset a reminder( to| for)?\\b"), "remind me to"))
    }
    // The longest name wins, so "lights" does not take over "room lights".
    rules.filter { words(it.second).isNotBlank() && words(it.second) in text }
        .maxByOrNull { it.second.length }
        ?.let { return Command.Rule(it.first) }
    if (text.trim() in MORE) return Command.Continue
    return when {
        has("meetings|events|agenda|calendar|schedule|scheduled|planned|reminders") -> Command.Agenda
        has("meeting|event") -> Command.NextMeeting
        has("sleep|slept") -> Command.Sleep
        has("heart|heart rate|pulse|bpm") -> Command.HeartRate
        has("steps|step|walked") -> Command.Steps
        has("battery") -> Command.Battery
        has("time") -> Command.Time
        else -> Command.Unknown
    }
}
