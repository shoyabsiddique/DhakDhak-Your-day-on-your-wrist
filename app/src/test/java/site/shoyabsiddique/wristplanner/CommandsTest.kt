package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Test
import site.shoyabsiddique.wristplanner.assistant.Command
import site.shoyabsiddique.wristplanner.assistant.command

class CommandsTest {
    @Test
    fun understandsTheQuestionsOnTheScreen() {
        assertEquals(Command.NextMeeting, command("What's my next meeting?"))
        assertEquals(Command.Agenda, command("what meetings do I have today"))
        assertEquals(Command.Agenda, command("Is there any scheduled for me"))
        assertEquals(Command.Agenda, command("what's on my calendar"))
        assertEquals(Command.Sleep, command("How did I sleep?"))
        assertEquals(Command.HeartRate, command("what's my heart rate"))
        assertEquals(Command.Steps, command("how many steps today"))
        assertEquals(Command.Battery, command("watch battery"))
        assertEquals(Command.Time, command("what time is it"))
        assertEquals(Command.Unknown, command("tell me a joke"))
        assertEquals(Command.Continue, command("Continue."))
        assertEquals(Command.Unknown, command("how long do whales go on for"))
    }

    @Test
    fun aReminderIsNotTakenForAQuestion() {
        assertEquals(Command.Remind("Remind me to sleep at 11"), command("Remind me to sleep at 11"))
        assertEquals(Command.Remind("remind me to stretch at 5"), command("set a reminder to stretch at 5"))
    }

    @Test
    fun rulesAreAskedForByTheirWholeName() {
        val rules = listOf(1 to "Lights", 2 to "Room lights", 3 to "")
        assertEquals(Command.Rule(2), command("turn on the room lights", rules))
        assertEquals(Command.Rule(1), command("Lights!", rules))
        assertEquals(Command.Unknown, command("highlights", rules))
    }
}
