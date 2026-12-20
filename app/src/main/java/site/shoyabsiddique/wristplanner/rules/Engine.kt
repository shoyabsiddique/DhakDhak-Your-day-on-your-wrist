package site.shoyabsiddique.wristplanner.rules

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.net.URLEncoder
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

/** The parts of custom rules that need no phone, so they can be tested on their own. */
object Engine {
    const val COOLDOWN_MS = 30 * 60_000L

    private val PLACEHOLDER = Regex("\\{(\\w+)\\}")

    /** Puts [values] in place of {names}. Unknown names are left as written, so JSON braces survive. */
    fun fill(template: String, values: Map<String, String>, escape: (String) -> String = { it }): String =
        PLACEHOLDER.replace(template) { match -> values[match.groupValues[1]]?.let(escape) ?: match.value }

    fun forUrl(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Makes [value] safe to sit between quotes in a JSON body. */
    fun forJson(value: String): String = JSONObject.quote(value).drop(1).dropLast(1)

    /** A header value on one line, so a reply cannot add headers of its own. */
    fun forHeader(value: String): String = value.replace('\r', ' ').replace('\n', ' ')

    fun headers(text: String): List<Pair<String, String>> = text.lines().mapNotNull { line ->
        val colon = line.indexOf(':')
        if (colon <= 0) null else line.take(colon).trim() to line.drop(colon + 1).trim()
    }

    /** The field at a dotted [path] such as "current.temperature_2m" or "items.0.name", or null. */
    fun pick(json: String, path: String): String? {
        var node: Any = try {
            JSONTokener(json).nextValue() ?: return null
        } catch (e: org.json.JSONException) {
            return null
        }
        for (key in path.split('.').filter { it.isNotBlank() }) {
            node = when (val current = node) {
                is JSONObject -> current.opt(key.trim())
                is JSONArray -> key.trim().toIntOrNull()?.let { current.opt(it) }
                else -> null
            } ?: return null
        }
        return node.takeIf { it != JSONObject.NULL }?.toString()
    }

    /** Why the request may not be sent, or null. Unencrypted addresses are only for the home network. */
    fun refused(url: String): String? {
        val address = try {
            URI(url.trim())
        } catch (e: java.net.URISyntaxException) {
            return "The address is not valid"
        }
        val host = address.host?.lowercase() ?: return "The address is not valid"
        return when (address.scheme?.lowercase()) {
            "https" -> null
            "http" -> if (isLocal(host)) null else "Use https. Plain http is only for your own network"
            else -> "The address must start with https:// or http://"
        }
    }

    private fun isLocal(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local")) return true
        val parts = host.split('.').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
        if (parts.size != 4 || host.split('.').size != 4) return false
        val (a, b) = parts
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }

    /** The first condition that stops the rule, or null when all of them hold. */
    fun blocking(
        conditions: List<Condition>,
        now: LocalDateTime,
        connected: Boolean,
        battery: Int,
        inMeeting: Boolean,
        lastRun: Long,
        nowMillis: Long,
    ): Condition? = conditions.firstOrNull { condition ->
        !when (condition) {
            Condition.Daytime -> now.hour in 9..20
            Condition.Weekdays -> now.dayOfWeek != DayOfWeek.SATURDAY && now.dayOfWeek != DayOfWeek.SUNDAY
            Condition.Connected -> connected
            Condition.Battery -> battery > 20
            Condition.NotInMeeting -> !inMeeting
            Condition.Cooldown -> nowMillis - lastRun >= COOLDOWN_MS
        }
    }

    /** When a timed rule should next run after [now], or null for rules that wait for something else. */
    fun nextTime(on: When, value: String, now: LocalDateTime): LocalDateTime? = when (on) {
        When.AtTime -> {
            val time = runCatching { LocalTime.parse(value) }.getOrNull()
            time?.let { now.toLocalDate().atTime(it).let { today -> if (today > now) today else today.plusDays(1) } }
        }
        When.Every -> now.plusMinutes((value.toLongOrNull() ?: 60).coerceAtLeast(15))
        else -> null
    }

    fun encode(rules: List<CustomRule>): String = JSONArray(
        rules.map { rule ->
            JSONObject()
                .put("id", rule.id)
                .put("name", rule.name)
                .put("on", rule.on.name)
                .put("value", rule.value)
                .put("enabled", rule.enabled)
                .put("if", JSONArray(rule.conditions.map { it.name }))
                .put(
                    "do",
                    JSONArray(
                        rule.steps.map {
                            JSONObject()
                                .put("kind", it.kind.name)
                                .put("text", it.text)
                                .put("method", it.method)
                                .put("url", it.url)
                                .put("headers", it.headers)
                                .put("body", it.body)
                                .put("replyPath", it.replyPath)
                                .put("minutes", it.minutes)
                        },
                    ),
                )
        },
    ).toString()

    /** A rule or step this version does not know is dropped rather than guessed at. */
    fun decode(text: String): List<CustomRule> {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val rule = array.optJSONObject(index) ?: return@mapNotNull null
            val on = When.entries.find { it.name == rule.optString("on") } ?: return@mapNotNull null
            val conditions = rule.optJSONArray("if") ?: JSONArray()
            val steps = rule.optJSONArray("do") ?: JSONArray()
            CustomRule(
                id = rule.optInt("id"),
                name = rule.optString("name"),
                on = on,
                value = rule.optString("value"),
                enabled = rule.optBoolean("enabled", true),
                conditions = (0 until conditions.length()).mapNotNull { i -> Condition.entries.find { it.name == conditions.optString(i) } },
                steps = (0 until steps.length()).mapNotNull { i ->
                    val step = steps.optJSONObject(i) ?: return@mapNotNull null
                    val kind = Kind.entries.find { it.name == step.optString("kind") } ?: return@mapNotNull null
                    Step(
                        kind, step.optString("text"), step.optString("method", "GET"), step.optString("url"),
                        step.optString("headers"), step.optString("body"), step.optString("replyPath"), step.optInt("minutes", 1),
                    )
                },
            )
        }
    }
}
