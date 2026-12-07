package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.reminders.EVERY_DAY
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.reminders.WEEKDAYS
import site.shoyabsiddique.wristplanner.reminders.WEEKENDS
import site.shoyabsiddique.wristplanner.reminders.parseReminder
import site.shoyabsiddique.wristplanner.watch.Protocol
import java.time.LocalDate
import java.time.LocalDateTime

private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/** Monday 7 December 2026, 08:00. */
private val now = LocalDateTime.of(2026, 12, 7, 8, 0)

class ProtocolTest {
    @Test fun alarmMatchesThePacketTheWatchAccepted() =
        assertArrayEquals(hex("feea100d110201001613bc0700"), Protocol.alarm(LocalDateTime.of(2026, 12, 7, 22, 19)))

    @Test fun heartRateStartAndStop() {
        assertArrayEquals(hex("feea10066d00"), Protocol.measure(Protocol.CMD_HEART_RATE, true))
        assertArrayEquals(hex("feea10066dff"), Protocol.measure(Protocol.CMD_HEART_RATE, false))
    }

    @Test fun timeIsEncodedAsUtcPlusEight() {
        // 1970-01-01 08:00 wall clock is stamp 0.
        assertArrayEquals(hex("feea100a310000000008"), Protocol.time(LocalDateTime.of(1970, 1, 1, 8, 0)))
    }

    @Test fun messageCarriesTypeAndTextAndSplitsIntoChunks() {
        assertArrayEquals(hex("feea1008410b4869"), Protocol.message("Hi"))
        val long = Protocol.message("x".repeat(500))
        assertEquals(206, long.size)
        assertEquals(206, long[3].toInt() and 0xFF)
        assertEquals(11, Protocol.chunks(long).size)
    }

    @Test fun repliesAndSteps() {
        assertEquals(Protocol.Reply(Protocol.CMD_SPO2, listOf(96)), Protocol.parse(hex("feea20066b60")))
        assertNull(Protocol.parse(hex("0000")))
        assertEquals(5420, Protocol.steps(hex("2c1500000000000000")))
    }
}

class ReminderTest {
    private val water = Reminder(title = "Water", start = 9 * 60, end = 18 * 60, everyMinutes = 120)

    @Test fun intervalStaysInsideItsRange() =
        assertEquals(listOf(9, 11, 13, 15, 17), water.timesOn(now.toLocalDate()).map { it.hour })

    @Test fun nextRollsOverToTomorrow() =
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 0), water.next(LocalDateTime.of(2026, 12, 7, 17, 0)))

    @Test fun weekendReminderWaitsForSaturday() =
        assertEquals(
            LocalDateTime.of(2026, 12, 12, 9, 30),
            Reminder(title = "Stretch", start = 570, days = WEEKENDS).next(now),
        )

    @Test fun passedOneOffNeverRepeats() =
        assertNull(Reminder(title = "x", start = 60, days = 0, date = LocalDate.of(2026, 12, 7)).next(now))
}

class ParserTest {
    private fun parse(text: String) = parseReminder(text, now).reminder!!

    @Test fun intervalWithRange() {
        val result = parse("Drink water every 2 hours from 9 to 6")
        assertEquals("Drink water", result.title)
        assertEquals(Triple(540, 1080, 120), Triple(result.start, result.end, result.everyMinutes))
        assertEquals(EVERY_DAY, result.days)
    }

    @Test fun urgentDaily() {
        val result = parse("Urgent: take medication at 10 every day")
        assertEquals("Take medication", result.title)
        assertEquals(600, result.start)
        assertEquals(true, result.urgent)
        assertEquals(EVERY_DAY, result.days)
    }

    @Test fun clockFormats() {
        assertEquals(21 * 60 + 30, parse("Read at 9:30 pm").start)
        assertEquals(17 * 60, parse("Call mum at 5").start)
        assertEquals(6 * 60 + 45, parse("Wake up 06:45 weekdays").start)
        assertEquals(WEEKDAYS, parse("Wake up 06:45 weekdays").days)
    }

    @Test fun namedDays() = assertEquals(0b0010101, parse("Gym at 7am on mon, wed and fri").days)

    @Test fun oneOffsPickTheRightDate() {
        assertEquals(now.toLocalDate(), parse("Pay bill at 5pm").date)
        assertEquals(now.toLocalDate().plusDays(1), parse("Pay bill at 7am").date)
        assertEquals(now.toLocalDate().plusDays(1), parse("Pay bill tomorrow at 5pm").date)
        assertEquals(8 * 60 + 10, parse("Tea in 10 minutes").start)
    }

    @Test fun noTimeMeansNoReminderYet() {
        val result = parseReminder("Buy milk", now)
        assertNull(result.reminder)
        assertEquals("Buy milk", result.title)
    }
}

class HeartHistoryTest {
    // Made-up readings in the watch's packet layout: 4 parts of 72 five-minute slots each.
    private val values = mapOf(1 to 61, 9 to 70, 100 to 25, 285 to 99)
    private val packets = (0..3).map { part ->
        "feea204e35%02x".format(part) + (0 until 72).joinToString("") { "%02x".format(values[part * 72 + it] ?: 0) }
    }
    private val parts = packets.associate {
        val reply = Protocol.parse(hex(it))!!
        reply.payload[0] to reply.payload.drop(1)
    }
    private val readings = Protocol.heartReadings(parts, LocalDateTime.of(2026, 12, 8, 0, 27)).toMap()

    // Empty slots and impossible values (the 25) are left out.
    @Test fun onlyRealValuesAreRead() = assertEquals(3, readings.size)

    @Test fun slotsBeforeNowAreTodayAndLaterOnesYesterday() {
        assertEquals(61, readings[LocalDateTime.of(2026, 12, 8, 0, 5)])
        assertEquals(70, readings[LocalDateTime.of(2026, 12, 7, 0, 45)])
        assertEquals(99, readings[LocalDateTime.of(2026, 12, 7, 23, 45)])
    }

    @Test fun aMissingPartImportsNothing() =
        assertEquals(0, Protocol.heartReadings(parts - 2, LocalDateTime.of(2026, 12, 8, 0, 27)).size)
}
