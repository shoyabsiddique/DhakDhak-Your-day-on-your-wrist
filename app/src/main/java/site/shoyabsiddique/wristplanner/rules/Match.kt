package site.shoyabsiddique.wristplanner.rules

import site.shoyabsiddique.wristplanner.data.Sample

private val CODE_WORDS = Regex(
    "\\botp\\b|one[- ]?time (password|passcode|pin|code)|passcode|" +
        "(verification|security|login|sign[- ]?in|authentication) code|code is|is your [\\w ]{0,20}code",
    RegexOption.IGNORE_CASE,
)

// Four to eight digits standing alone: not part of a longer number, an amount, a date or a phone number.
private val DIGITS = Regex("(?<![\\w.,/+*-])\\d{4,8}(?![\\w/*-]|[.,]\\d)")
private val MONEY_BEFORE = Regex("(rs\\.?|inr|usd|₹|\\$)\\s*$", RegexOption.IGNORE_CASE)

/** The one-time code in a message, or null when it does not look like it carries one. */
fun oneTimeCode(text: String): String? {
    val word = CODE_WORDS.find(text) ?: return null
    return DIGITS.findAll(text)
        .filterNot { MONEY_BEFORE.containsMatchIn(text.substring(0, it.range.first)) }
        // The number nearest the words about a code is the code.
        .minByOrNull { minOf(kotlin.math.abs(it.range.first - word.range.last), kotlin.math.abs(word.range.first - it.range.last)) }
        ?.value
}

/** Whether a notification titled [sender] is from one of [names], matched as whole words. */
fun isFrom(sender: String, names: List<String>): Boolean = names.any {
    Regex("(?<!\\p{L})${Regex.escape(it)}(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(sender)
}

private const val STEPS_THAT_COUNT = 100

/**
 * [steps] holds today's running total, saved only when it changes, oldest first.
 * True when it has barely moved since [from].
 */
fun satSince(steps: List<Sample>, from: Long): Boolean {
    val before = steps.lastOrNull { it.at <= from } ?: return false
    return steps.last().value - before.value < STEPS_THAT_COUNT
}
