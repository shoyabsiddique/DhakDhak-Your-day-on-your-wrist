package site.shoyabsiddique.wristplanner.watch

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.LocalTime
import java.util.UUID

private fun uuid(short: String) = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

val BATTERY = uuid("2a19")
val HEART_RATE = uuid("2a37")
val STEPS = uuid("fee1")
private val WRITE = uuid("fee2")
private val REPLY = uuid("fee3")
private val DATA = uuid("fee6")
private val CCCD = uuid("2902")
private const val TAG = "WristBLE"
private const val LOG_LIMIT = 200_000L

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/**
 * One GATT link to the watch. Android allows one operation at a time, so every
 * read and write goes through [lock] and waits for its callback.
 * Callers must hold BLUETOOTH_CONNECT before calling [connect].
 */
@SuppressLint("MissingPermission")
class WatchClient(private val context: Context, private val scope: CoroutineScope) {
    val connected = MutableStateFlow(false)
    val replies = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    var onReady: suspend () -> Unit = {}

    /** The latest value the watch streamed while measuring heart rate, 0 if none. */
    val liveHeartRate = MutableStateFlow(0)

    private var gatt: BluetoothGatt? = null
    private var address: String? = null
    private val lock = Mutex()
    private val packets = Mutex()

    // Kept in a file because some phones overwrite their system log within seconds.
    private val logFile = File(context.filesDir, "ble.log")

    @Synchronized
    private fun log(line: String) {
        Log.i(TAG, line)
        if (logFile.length() > LOG_LIMIT) logFile.delete()
        logFile.appendText("${LocalTime.now()} $line\n")
    }
    @Volatile private var pending: CompletableDeferred<ByteArray?>? = null

    private val adapter get() = context.getSystemService(BluetoothManager::class.java).adapter

    @Synchronized
    fun connect(target: String) {
        if (target == address && gatt != null) return
        disconnect()
        address = target
        open(autoConnect = false)
    }

    @Synchronized
    fun disconnect() {
        address = null
        drop()
    }

    @Synchronized
    private fun drop() {
        gatt?.close()
        gatt = null
        connected.value = false
        pending?.complete(null)
    }

    @Synchronized
    private fun open(autoConnect: Boolean) {
        val target = address ?: return
        if (adapter?.isEnabled != true) return
        val device = adapter.getRemoteDevice(target)
        gatt = device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
    }

    /** Called when Bluetooth is switched off or on. */
    @Synchronized
    fun bluetoothChanged(on: Boolean) {
        drop()
        if (on) open(autoConnect = true)
    }

    /** Holds [packets] so the chunks of two messages never interleave. */
    suspend fun send(packet: ByteArray): Boolean = packets.withLock { write(packet) }

    /**
     * Sends a face background. Returns null on success, otherwise why it failed. Other messages
     * wait until it is over, so nothing lands in the middle of the transfer.
     */
    suspend fun sendBackground(data: ByteArray, progress: (Int) -> Unit = {}): String? = packets.withLock<String?> {
        // A block does not fit the default packet size; the vendor app also asks for more first.
        val mtu = operation { it.requestMtu(512) }?.let { size(it) } ?: 0
        log("packet size $mtu")
        if (mtu < FaceUpload.BLOCK + 3) return@withLock "The phone and watch did not agree a large enough packet size."
        coroutineScope<String?> {
            val events = Channel<FaceUpload.Event>(Channel.UNLIMITED)
            // Listening starts before the announcement so the first request is not missed.
            val listener = launch(start = CoroutineStart.UNDISPATCHED) {
                replies.mapNotNull(Protocol::parse)
                    .mapNotNull { FaceUpload.event(it.command, it.payload) }
                    .collect { events.send(it) }
            }
            try {
                if (!write(FaceUpload.start(data.size))) return@coroutineScope "Could not reach the watch."
                var sent = 0
                while (true) {
                    val event = withTimeoutOrNull(20_000) { events.receive() }
                    if (event == null) {
                        write(FaceUpload.cancel())
                        return@coroutineScope "The watch stopped asking after $sent blocks."
                    }
                    if (event is FaceUpload.Event.Done) {
                        val ours = FaceUpload.crc(data)
                        if (event.crc != ours) {
                            write(FaceUpload.cancel())
                            return@coroutineScope "Checksum differs: watch %04x, phone %04x, after %d blocks.".format(event.crc, ours, sent)
                        }
                        write(FaceUpload.accept())
                        log("background accepted, $sent blocks")
                        return@coroutineScope null
                    }
                    val number = (event as FaceUpload.Event.Wants).block
                    val block = FaceUpload.block(data, number)
                    if (block == null || !writeData(block)) {
                        write(FaceUpload.cancel())
                        return@coroutineScope "Could not send block $number."
                    }
                    sent++
                    progress(minOf(100, sent * 100 * FaceUpload.BLOCK / data.size))
                }
                error("the loop only ends by returning")
            } finally {
                listener.cancel()
            }
        }
    }

    private fun size(value: ByteArray) = if (value.size == 2) ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF) else 0

    private suspend fun writeData(block: ByteArray): Boolean = operation { g -> g.put(DATA, block) } != null

    private fun BluetoothGatt.put(id: UUID, bytes: ByteArray): Boolean {
        val target = find(id) ?: return false
        val type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        return if (Build.VERSION.SDK_INT >= 33) {
            writeCharacteristic(target, bytes, type) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                target.writeType = type
                target.value = bytes
                writeCharacteristic(target)
            }
        }
    }

    private suspend fun write(packet: ByteArray): Boolean {
        // Message text can be a private message or a one-time code, so only its size is logged.
        val private = packet.size > 4 && packet[4] == 0x41.toByte()
        if (private) log("tx message, ${packet.size} bytes")
        return Protocol.chunks(packet).all { chunk -> writeChunk(chunk, private) }
    }

    private suspend fun writeChunk(chunk: ByteArray, private: Boolean): Boolean {
        if (!private) log("tx ${chunk.hex()}")
        val sent = operation { g -> g.put(WRITE, chunk) } != null
        if (!sent) log("tx failed")
        return sent
    }

    suspend fun read(characteristic: UUID): ByteArray? = operation { g ->
        val target = g.find(characteristic) ?: return@operation false
        g.readCharacteristic(target)
    }

    private suspend fun subscribe(characteristic: UUID) = operation { g ->
        val target = g.find(characteristic) ?: return@operation false
        val config = target.getDescriptor(CCCD) ?: return@operation false
        g.setCharacteristicNotification(target, true)
        val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(config, on) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                config.value = on
                g.writeDescriptor(config)
            }
        }
    }

    private suspend fun operation(start: (BluetoothGatt) -> Boolean): ByteArray? = lock.withLock {
        val current = gatt ?: return null
        val result = CompletableDeferred<ByteArray?>()
        pending = result
        if (!start(current)) return null
        withTimeoutOrNull(5_000) { result.await() }.also { pending = null }
    }

    private fun BluetoothGatt.find(id: UUID) = services.firstNotNullOfOrNull { it.getCharacteristic(id) }

    private fun finish(status: Int, value: ByteArray = ByteArray(0)) {
        pending?.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
    }

    private fun received(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        log("rx ${characteristic.uuid.toString().substring(4, 8)} ${value.hex()}")
        if (characteristic.uuid == REPLY) replies.tryEmit(value)
        if (characteristic.uuid == HEART_RATE && value.size > 1) liveHeartRate.value = value[1].toInt() and 0xFF
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g != gatt) return
            log("state $newState status $status")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                drop()
                // autoConnect waits in the background until the watch is back.
                open(autoConnect = true)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g != gatt) return
            scope.launch {
                if (subscribe(REPLY) == null) {
                    // Without replies the link is no use; disconnecting starts it again.
                    g.disconnect()
                    return@launch
                }
                // Optional: gives a heart rate value even if no final reply arrives.
                subscribe(HEART_RATE)
                log("ready")
                connected.value = true
                onReady()
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) =
            finish(status, byteArrayOf((mtu shr 8).toByte(), mtu.toByte()))

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = finish(status)

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = finish(status)

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            finish(status, value)

        @Deprecated("Used before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) finish(status, c.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) =
            received(c, value)

        @Deprecated("Used before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) received(c, c.value ?: return)
        }
    }
}
