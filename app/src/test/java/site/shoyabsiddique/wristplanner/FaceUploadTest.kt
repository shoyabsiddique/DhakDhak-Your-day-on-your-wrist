package site.shoyabsiddique.wristplanner

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import site.shoyabsiddique.wristplanner.watch.FaceUpload

class FaceUploadTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test fun checksumStartsFromFeea() = assertEquals(0xB798, FaceUpload.crc("123456789".toByteArray()))

    @Test fun framesMatchWhatTheWatchAccepted() {
        assertEquals("feea20096e00025b20", hex(FaceUpload.start(FaceUpload.SIZE)))
        assertEquals("feea20096e00000000", hex(FaceUpload.accept()))
        assertEquals("feea20096effffffff", hex(FaceUpload.cancel()))
    }

    @Test fun blocksCoverTheData() {
        val data = ByteArray(500) { it.toByte() }
        assertEquals(244, FaceUpload.block(data, 0)!!.size)
        assertArrayEquals(data.copyOfRange(488, 500), FaceUpload.block(data, 2))
        assertNull(FaceUpload.block(data, 3))
    }

    @Test fun repliesAreRead() {
        assertEquals(FaceUpload.Event.Wants(259), FaceUpload.event(0x6E, listOf(1, 3)))
        assertEquals(FaceUpload.Event.Done(0x1E19), FaceUpload.event(0x6E, listOf(0xFF, 0xFF, 0x1E, 0x19)))
        assertNull(FaceUpload.event(0x64, emptyList()))
    }
}
