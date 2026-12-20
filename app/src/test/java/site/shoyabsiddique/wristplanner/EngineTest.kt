package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.rules.Condition
import site.shoyabsiddique.wristplanner.rules.CustomRule
import site.shoyabsiddique.wristplanner.rules.Engine
import site.shoyabsiddique.wristplanner.rules.Http
import site.shoyabsiddique.wristplanner.rules.Kind
import site.shoyabsiddique.wristplanner.rules.Step
import site.shoyabsiddique.wristplanner.rules.When
import java.net.ServerSocket
import java.time.LocalDateTime
import kotlin.concurrent.thread

class EngineTest {
    private val values = mapOf("steps" to "4200", "reply" to "a \"b\"\nc & d")

    @Test
    fun fillsKnownNamesAndKeepsJsonBraces() {
        assertEquals("{\"n\": 4200, \"x\": \"{other}\"}", Engine.fill("{\"n\": {steps}, \"x\": \"{other}\"}", values))
        assertEquals("q=a%20%22b%22%0Ac%20%26%20d", Engine.fill("q={reply}", values, Engine::forUrl))
        assertEquals("a \\\"b\\\"\\nc & d", Engine.fill("{reply}", values, Engine::forJson))
        assertEquals("a \"b\" c & d", Engine.forHeader(values.getValue("reply")))
    }

    @Test
    fun picksAFieldFromAReply() {
        val json = """{"current": {"temperature_2m": 31.4}, "items": [{"name": "one"}], "none": null}"""
        assertEquals("31.4", Engine.pick(json, "current.temperature_2m"))
        assertEquals("one", Engine.pick(json, "items.0.name"))
        assertNull(Engine.pick(json, "current.missing"))
        assertNull(Engine.pick(json, "none"))
        assertNull(Engine.pick("not json at all {", "a"))
    }

    @Test
    fun plainHttpIsOnlyForTheHomeNetwork() {
        listOf(
            "https://example.com/x", "http://homeassistant.local:8123/api", "http://192.168.1.5/on",
            "http://10.0.2.2:8000", "http://172.20.0.1", "http://localhost:3000",
        ).forEach { assertNull(it, Engine.refused(it)) }
        listOf(
            "http://example.com", "http://172.32.0.1", "http://192.168.1.5.example.com", "ftp://192.168.1.5",
            "example.com", "http://user@example.com@192.168.1.5", "",
        ).forEach { assertNotNull(it, Engine.refused(it)) }
    }

    @Test
    fun conditionsHoldOrNameTheOneThatDoesNot() {
        val saturdayNight = LocalDateTime.of(2026, 12, 19, 22, 0)
        fun check(vararg conditions: Condition) =
            Engine.blocking(conditions.toList(), saturdayNight, connected = true, battery = 15, inMeeting = false, lastRun = 0, nowMillis = 10_000_000)
        assertNull(check(Condition.Connected, Condition.NotInMeeting, Condition.Cooldown))
        assertEquals(Condition.Daytime, check(Condition.Connected, Condition.Daytime))
        assertEquals(Condition.Weekdays, check(Condition.Weekdays))
        assertEquals(Condition.Battery, check(Condition.Battery))
    }

    @Test
    fun timedRulesComeRoundAgain() {
        val now = LocalDateTime.of(2026, 12, 20, 9, 0)
        assertEquals(now.plusDays(1), Engine.nextTime(When.AtTime, "09:00", now))
        assertEquals(now.withHour(18), Engine.nextTime(When.AtTime, "18:00", now))
        assertEquals(now.plusMinutes(30), Engine.nextTime(When.Every, "30", now))
        assertNull(Engine.nextTime(When.Charger, "", now))
    }

    @Test
    fun rulesSurviveBeingStored() {
        val rule = CustomRule(
            3, "Lights\n\"x\"", When.HeartAbove, "110", listOf(Condition.Daytime),
            listOf(Step(Kind.CallApi, method = "POST", url = "https://a.b/c", headers = "A: 1\nB: 2", body = "{}", replyPath = "x.y"), Step(Kind.Wait, minutes = 5)),
            enabled = false,
        )
        assertEquals(listOf(rule), Engine.decode(Engine.encode(listOf(rule))))
        assertEquals(emptyList<CustomRule>(), Engine.decode("junk"))
    }

    @Test
    fun sendsARequestAndDoesNotFollowRedirects() {
        ServerSocket(0).use { server ->
            val seen = StringBuilder()
            val answers = listOf(
                "HTTP/1.1 200 OK\r\nContent-Length: 8\r\nConnection: close\r\n\r\n{\"a\": 1}",
                "HTTP/1.1 302 Found\r\nLocation: http://example.com/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            )
            val serving = thread {
                answers.forEach { answer ->
                    server.accept().use { socket ->
                        val input = socket.getInputStream()
                        val text = StringBuilder()
                        while (!text.endsWith("\r\n\r\n")) text.append(input.read().toChar())
                        val length = Regex("(?i)content-length: (\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: 0
                        repeat(length) { text.append(input.read().toChar()) }
                        seen.append(text)
                        socket.getOutputStream().write(answer.toByteArray())
                    }
                }
            }
            val address = "http://127.0.0.1:${server.localPort}/on"
            assertEquals(Http.Reply(200, "{\"a\": 1}"), Http.send("POST", address, listOf("Authorization" to "Bearer k"), "{\"b\":2}"))
            assertEquals(302, Http.send("GET", address, emptyList(), "").code)
            serving.join()
            assert(seen.contains("POST /on HTTP/1.1") && seen.contains("Authorization: Bearer k") && seen.contains("{\"b\":2}"))
            assert(seen.contains("Content-Type: application/json"))
        }
    }
}
