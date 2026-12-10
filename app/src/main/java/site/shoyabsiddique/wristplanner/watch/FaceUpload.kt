package site.shoyabsiddique.wristplanner.watch

/**
 * Sending the photo face's background, following the vendor SDK.
 *
 * Not working yet: the NF 1_99C1 asks for block 0 and no more. Only the debug build can start it.
 *
 * The phone announces the size, the watch asks for blocks by number, and at the end it names a
 * checksum, which the phone accepts or rejects. The data is the 240x240 picture followed by its
 * 140x140 thumbnail, RGB565 with the high byte first.
 */
object FaceUpload {
    const val SIZE = (240 * 240 + 140 * 140) * 2
    const val BLOCK = 244
    const val CMD_BACKGROUND = 0x6E

    /** CRC-CCITT as the watch computes it, which starts from 0xFEEA. */
    fun crc(data: ByteArray): Int {
        var crc = 0xFEEA
        for (byte in data) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) { crc = (if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1) and 0xFFFF }
        }
        return crc
    }

    // These frames are headed FE EA 20, unlike ordinary commands.
    private fun frame(payload: ByteArray) =
        byteArrayOf(0xFE.toByte(), 0xEA.toByte(), 0x20, (payload.size + 5).toByte(), CMD_BACKGROUND.toByte()) + payload

    fun start(size: Int) = frame(Protocol.int32(size.toLong()))
    fun accept() = frame(ByteArray(4))
    fun cancel() = frame(ByteArray(4) { 0xFF.toByte() })

    /** Block [number] of [data], or null if there is no such block. */
    fun block(data: ByteArray, number: Int): ByteArray? {
        val from = number * BLOCK
        if (number < 0 || from >= data.size) return null
        return data.copyOfRange(from, minOf(from + BLOCK, data.size))
    }

    sealed interface Event {
        data class Wants(val block: Int) : Event
        data class Done(val crc: Int) : Event
    }

    /** What a reply to the transfer means, or null if it is about something else. */
    fun event(command: Int, payload: List<Int>): Event? = when {
        command != CMD_BACKGROUND -> null
        payload.size == 2 -> Event.Wants(payload[0] * 256 + payload[1])
        payload.size == 4 && payload[0] == 0xFF && payload[1] == 0xFF -> Event.Done(payload[2] * 256 + payload[3])
        else -> null
    }
}
