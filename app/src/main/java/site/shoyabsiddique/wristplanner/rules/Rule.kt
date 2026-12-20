package site.shoyabsiddique.wristplanner.rules

enum class Action(val label: String) {
    RingWatch("Ring the watch"),
    ShowOnWatch("Show it on the watch"),
    NotifyPhone("Notify my phone"),
    ShowNext("Show my next reminder"),
    MeasureHeart("Take a heart rate reading"),
}

/** [options] are the choices for the rule's number; [initial] is empty when there is nothing to set. */
enum class Trigger(
    val label: String,
    val actions: List<Action>,
    val initial: String = "",
    val options: List<String> = emptyList(),
    val unit: String = "",
) {
    BatteryLow("Watch battery is low", listOf(Action.RingWatch, Action.NotifyPhone), "15", listOf("10", "15", "20", "30"), "%"),
    Disconnected("Watch disconnects", listOf(Action.NotifyPhone), "5", listOf("2", "5", "10", "20"), " min"),
    Reconnected("Watch reconnects", listOf(Action.ShowNext)),
    PhoneAlarm("Morning alarm rings", listOf(Action.ShowNext)),
    VipMessage("Someone important messages me", listOf(Action.RingWatch, Action.ShowOnWatch)),
    OneTimeCode("A one-time code arrives", listOf(Action.ShowOnWatch)),
    Sitting("I have been sitting", listOf(Action.ShowOnWatch, Action.RingWatch), "60", listOf("30", "60", "90", "120"), " min"),
    MeetingEnded("A long meeting ends", listOf(Action.MeasureHeart), "60", listOf("30", "45", "60", "90"), " min"),
    MeetingSoon("A meeting is about to start", listOf(Action.ShowOnWatch, Action.RingWatch), "5", listOf("1", "5", "10", "15"), " min"),
    MorningAgenda("It is time for my morning agenda", listOf(Action.ShowOnWatch, Action.RingWatch), "08:00", listOf("07:00", "08:00", "09:00", "10:00")),
    NextMeeting("A meeting is ending and another follows", listOf(Action.ShowOnWatch, Action.RingWatch), "5", listOf("2", "5", "10"), " min"),
    IncomingCall("Someone calls me", listOf(Action.ShowOnWatch, Action.RingWatch)),
    ;

    val needsNotificationAccess get() = this == PhoneAlarm || this == VipMessage || this == OneTimeCode || this == IncomingCall
    val needsCalendar get() = this == MeetingEnded || this == MeetingSoon || this == MorningAgenda || this == NextMeeting
}

/** There is at most one rule for each trigger. [value] is a number, or names for [Trigger.VipMessage]. */
data class Rule(
    val trigger: Trigger,
    val action: Action = trigger.actions.first(),
    val value: String = trigger.initial,
    val enabled: Boolean = true,
) {
    val number get() = value.toIntOrNull() ?: trigger.initial.toIntOrNull() ?: 0

    fun sentence(): String {
        val whenever = when (trigger) {
            Trigger.BatteryLow -> "When watch battery is at or below $number%"
            Trigger.Disconnected -> "When the watch is away for $number min"
            Trigger.Reconnected -> "When the watch reconnects"
            Trigger.PhoneAlarm -> "When my morning alarm rings"
            Trigger.VipMessage -> "When ${names(value).joinToString(" or ").ifEmpty { "someone important" }} messages me"
            Trigger.OneTimeCode -> "When a one-time code arrives"
            Trigger.Sitting -> "When I have sat for $number min"
            Trigger.MeetingEnded -> "When a meeting of $number min or more ends"
            Trigger.MeetingSoon -> "When a meeting starts in $number min"
            Trigger.MorningAgenda -> "At $value each day, with today's meetings"
            Trigger.NextMeeting -> "When a meeting has $number min left and another follows"
            Trigger.IncomingCall -> "When someone calls me"
        }
        val then = when (action) {
            Action.RingWatch -> "ring the watch"
            Action.ShowOnWatch -> "show it on the watch"
            Action.NotifyPhone -> "notify my phone"
            Action.ShowNext -> "show my next reminder"
            Action.MeasureHeart -> "take a heart rate reading"
        }
        return "$whenever, $then."
    }

    companion object {
        fun names(value: String) = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

        fun encode(rules: List<Rule>) = rules.joinToString("\n") {
            "${it.trigger.name}\t${it.action.name}\t${if (it.enabled) 1 else 0}\t${it.value.replace('\t', ' ').replace('\n', ' ')}"
        }

        fun decode(text: String): List<Rule> = text.lines().mapNotNull { line ->
            val parts = line.split('\t')
            val trigger = Trigger.entries.find { it.name == parts.getOrNull(0) } ?: return@mapNotNull null
            val action = trigger.actions.find { it.name == parts.getOrNull(1) } ?: return@mapNotNull null
            Rule(trigger, action, parts.getOrElse(3) { trigger.initial }, parts.getOrNull(2) == "1")
        }

        /** What a new install starts with, all switched off. */
        val SUGGESTED = listOf(
            Rule(Trigger.BatteryLow, value = "10", enabled = false),
            Rule(Trigger.Disconnected, enabled = false),
            Rule(Trigger.PhoneAlarm, enabled = false),
        )
    }
}
