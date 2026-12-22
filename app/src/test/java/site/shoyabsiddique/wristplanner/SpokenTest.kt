package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.assistant.sentences
import site.shoyabsiddique.wristplanner.assistant.spoken

class SpokenTest {
    @Test
    fun dropsTheWorkingOutAndTheFormatting() {
        assertEquals("Paris is the capital.", spoken("<think>\nThe user asks.\n</think>\n**Paris** is the capital."))
        assertEquals("", spoken("<think> it was cut off"))
        assertEquals("that light.", spoken("that\u6563\u5c04 light."))
    }

    @Test
    fun onlyWholeSentencesAreHandedOverWhileWriting() {
        assertEquals(listOf("It is 3.5 metres."), sentences("It is 3.5 metres. That is", finished = false))
        assertEquals(listOf<String>(), sentences("It is 3.", finished = false))
        assertEquals(listOf("Yes.", "No"), sentences("Yes. No", finished = true))
    }

    @Test
    fun aLongAnswerStopsAtASentence() {
        val answer = spoken("This sentence is about forty characters. ".repeat(20))
        assertTrue(answer.length <= 400)
        assertTrue(answer.endsWith("characters."))
    }
}
