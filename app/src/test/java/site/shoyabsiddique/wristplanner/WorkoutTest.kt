package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.shoyabsiddique.wristplanner.workout.WorkoutProtocol
import java.time.Instant
import java.time.ZoneId

/** The packets below were read from the user's watch on 2026-12-10, after a 5 minute walk. */
class WorkoutTest {
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16) }

    private val list = bytes("01" + "00".repeat(15) + "6276196b10" + "3389196b00")
    private val info = bytes("03043389196b618a196b2e01680036010000e20000000f000000")
    private val heart = bytes("0504ffff005d636c6c686766677471676969696861656060616a6a696b706d73")
    private val india = ZoneId.of("Asia/Kolkata")

    @Test
    fun listHoldsBothWorkoutsAndSkipsEmptySlots() {
        val entries = WorkoutProtocol.list(list)!!
        assertEquals(listOf(3, 4), entries.map { it.id })
        assertEquals(listOf(16, 0), entries.map { it.type })
    }

    @Test
    fun infoReadsEveryField() {
        val walk = WorkoutProtocol.info(info)!!
        assertEquals(4, walk.id)
        assertEquals(302, walk.seconds)
        assertEquals(104, walk.averageHeart)
        assertEquals(0, walk.type)
        assertEquals(310, walk.steps)
        assertEquals(226, walk.distance)
        assertEquals(15, walk.calories)
        assertEquals(302, walk.rawEnd - walk.rawStart)
    }

    @Test
    fun timesComeOutInThePhonesZone() {
        val walk = WorkoutProtocol.info(info)!!
        val start = Instant.ofEpochMilli(WorkoutProtocol.realMillis(walk.rawStart, india)).atZone(india)
        assertEquals("2026-12-10T01:00:35+05:30[Asia/Kolkata]", start.toString())
    }

    @Test
    fun heartPageIsTheLastOne() {
        val page = WorkoutProtocol.heart(heart)!!
        assertTrue(page.last)
        assertEquals(4, page.id)
        assertEquals(27, page.values.size)
        assertEquals(104.4, page.values.filter { it > 0 }.average(), 0.1)
    }

    @Test
    fun otherPacketsAreIgnored() {
        assertNull(WorkoutProtocol.info(list))
        assertNull(WorkoutProtocol.list(info))
        assertNull(WorkoutProtocol.heart(info))
        assertNull(WorkoutProtocol.info(bytes("03040000000000000000")))
    }

    @Test
    fun workoutCombinesInfoAndHeart() {
        val workout = WorkoutProtocol.workout(WorkoutProtocol.info(info)!!, WorkoutProtocol.heart(heart)!!.values, india)
        assertEquals("Walk", workout.name)
        assertEquals(27, workout.readings.size)
        assertEquals(302_000, workout.endedAt - workout.startedAt)
    }
}
