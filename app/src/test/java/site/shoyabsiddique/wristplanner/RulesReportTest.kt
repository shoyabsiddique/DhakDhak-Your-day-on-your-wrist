package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.report.report
import site.shoyabsiddique.wristplanner.rules.Action
import site.shoyabsiddique.wristplanner.rules.Rule
import site.shoyabsiddique.wristplanner.rules.Trigger
import site.shoyabsiddique.wristplanner.rules.isFrom
import site.shoyabsiddique.wristplanner.rules.oneTimeCode
import site.shoyabsiddique.wristplanner.rules.satSince
import java.time.LocalDate
import java.time.ZoneOffset

class RulesReportTest {
    @Test fun rulesSurviveSaving() {
        val rules = listOf(
            Rule(Trigger.BatteryLow, Action.NotifyPhone, "20", enabled = false),
            Rule(Trigger.VipMessage, Action.ShowOnWatch, "Mum, Asha Rao"),
            Rule(Trigger.Reconnected),
        )
        assertEquals(rules, Rule.decode(Rule.encode(rules)))
        assertEquals(emptyList<Rule>(), Rule.decode(""))
        assertEquals("When Mum or Asha Rao messages me, show it on the watch.", rules[1].sentence())
    }

    @Test fun findsOneTimeCodes() {
        assertEquals("123456", oneTimeCode("123456 is your OTP for a payment of Rs 2500.00"))
        assertEquals("482913", oneTimeCode("Your OTP for Rs. 5000 on card XX1234 is 482913. Do not share."))
        assertEquals("7788", oneTimeCode("Use 7788 as your login code"))
        assertEquals("90210", oneTimeCode("Your verification code is 90210."))
    }

    @Test fun leavesOtherNumbersAlone() {
        assertNull(oneTimeCode("Order 55231 has shipped"))
        assertNull(oneTimeCode("Deliver to pin code 400001"))
        assertNull(oneTimeCode("Use coupon SAVE50 before 2026"))
        assertNull(oneTimeCode("Your OTP was sent to 9876543210"))
    }

    @Test fun matchesNamesAsWholeWords() {
        assertTrue(isFrom("Asha Rao (2 messages)", listOf("asha")))
        assertTrue(isFrom("Mum", listOf("Dad", "Mum")))
        assertFalse(isFrom("Ashank", listOf("Asha")))
        assertFalse(isFrom("Mum", emptyList()))
    }

    @Test fun knowsWhenStepsStoppedMoving() {
        val steps = listOf(Sample(1000, 500), Sample(2000, 3000), Sample(6000, 3040))
        assertTrue(satSince(steps, 3000))
        assertFalse(satSince(steps, 1500))
        // Nothing known from before the stretch: no judgement.
        assertFalse(satSince(steps, 500))
    }

    @Test fun summarisesDays() {
        val monday = LocalDate.of(2026, 12, 7)
        fun at(day: Long, hour: Long) = monday.plusDays(day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() + hour * 3_600_000
        val result = report(
            monday, monday.plusDays(1),
            heart = listOf(Sample(at(0, 1), 60), Sample(at(0, 2), 80), Sample(at(1, 1), 100), Sample(at(2, 1), 200)),
            oxygen = emptyList(),
            steps = listOf(Sample(at(0, 9), 100), Sample(at(0, 20), 4000), Sample(at(1, 9), 6000)),
            hrv = emptyList(),
            zone = ZoneOffset.UTC,
        )
        assertEquals(80, result.heart!!.average)
        assertEquals(3, result.heart!!.count)
        assertEquals(70, result.days[0].heart!!.average)
        assertEquals(5000, result.steps)
        assertEquals(monday.plusDays(1), result.bestSteps!!.date)
        assertNull(result.oxygen)
    }
}
