package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.rules.Meeting
import site.shoyabsiddique.wristplanner.rules.agendaText
import site.shoyabsiddique.wristplanner.rules.handoverText
import site.shoyabsiddique.wristplanner.rules.handovers
import site.shoyabsiddique.wristplanner.rules.dueMeetings
import site.shoyabsiddique.wristplanner.rules.meetingText
import site.shoyabsiddique.wristplanner.rules.nextNotice

class MeetingsTest {
    private val minute = 60_000L
    private val lead = 5 * minute
    private val standup = Meeting(1, 100 * minute, "Standup", "Room 4")
    private val review = Meeting(2, 130 * minute, "Review", "https://meet.example/x")
    private val both = listOf(review, standup)

    @Test
    fun aMeetingIsDueOnceItsNoticeTimeComes() {
        assertEquals(emptyList<Meeting>(), dueMeetings(both, 94 * minute, lead, emptySet()))
        assertEquals(listOf(standup), dueMeetings(both, 95 * minute, lead, emptySet()))
        assertEquals(emptyList<Meeting>(), dueMeetings(both, 96 * minute, lead, setOf(standup.key)))
        assertEquals(emptyList<Meeting>(), dueMeetings(both, 102 * minute, lead, emptySet()))
    }

    @Test
    fun looksAgainAtTheNextNotice() {
        assertEquals(95 * minute, nextNotice(both, 0, lead))
        assertEquals(125 * minute, nextNotice(both, 95 * minute, lead))
        assertNull(nextNotice(both, 125 * minute, lead))
    }

    @Test
    fun saysHowLongAndWhereButNotAWebAddress() {
        assertEquals("In 5 min: Standup, 10:00, Room 4", meetingText(standup, 95 * minute, "10:00"))
        assertEquals("In 4 min: Review, 10:30", meetingText(review, 126 * minute + 1, "10:30"))
        assertEquals("Now: Standup, 10:00, Room 4", meetingText(standup, 100 * minute, "10:00"))
    }

    @Test
    fun warnsOnlyWhenAnotherMeetingFollowsClosely() {
        val first = Meeting(1, 0, "Planning", end = 60 * minute)
        val close = Meeting(2, 70 * minute, "Demo", end = 90 * minute)
        val far = Meeting(3, 200 * minute, "Retro", end = 230 * minute)
        val found = handovers(listOf(far, close, first), lead)
        assertEquals(1, found.size)
        assertEquals(55 * minute, found[0].at)
        assertEquals("5 min left, next: Demo at 11:10", handoverText(found[0], 55 * minute, "11:10"))
    }

    @Test
    fun sumsUpTheDay() {
        assertEquals("No meetings today", agendaText(emptyList(), ""))
        assertEquals("1 meeting today, at 10:00: Standup", agendaText(listOf(standup), "10:00"))
        assertEquals("2 meetings today, first at 10:00: Standup", agendaText(both, "10:00"))
    }
}
