package site.shoyabsiddique.wristplanner.assistant

import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

private const val RING_MILLIS = 30_000L
private val FROM: Uri = Uri.fromParts(PhoneAccount.SCHEME_SIP, "answer@dhakdhak", null)

/**
 * A call from the app itself that carries an answer to the watch. The watch ends an assistant
 * session after about 17 seconds, but not a call. Nothing leaves the phone and nothing is dialled.
 */
class AnswerCall private constructor() : Connection() {
    private val answered = CompletableDeferred<Boolean>()

    var over = false
        private set

    init {
        connectionProperties = PROPERTY_SELF_MANAGED
        audioModeIsVoip = true
        setCallerDisplayName("DhakDhak answer", TelecomManager.PRESENTATION_ALLOWED)
        setAddress(FROM, TelecomManager.PRESENTATION_ALLOWED)
        setRinging()
    }

    override fun onAnswer() {
        setActive()
        answered.complete(true)
    }

    override fun onReject() = end(DisconnectCause.REJECTED)

    override fun onDisconnect() = end(DisconnectCause.LOCAL)

    override fun onAbort() = end(DisconnectCause.CANCELED)

    fun end(cause: Int = DisconnectCause.LOCAL) {
        answered.complete(false)
        if (over) return
        over = true
        setDisconnected(DisconnectCause(cause))
        destroy()
    }

    /** Moves the call's sound to the watch. */
    @Suppress("DEPRECATION")
    fun sendTo(watch: BluetoothDevice) = requestBluetoothAudio(watch)

    class Service : ConnectionService() {
        override fun onCreateIncomingConnection(account: PhoneAccountHandle?, request: ConnectionRequest?): Connection {
            val call = AnswerCall()
            if (placing?.complete(call) != true) call.end(DisconnectCause.CANCELED)
            return call
        }

        override fun onCreateIncomingConnectionFailed(account: PhoneAccountHandle?, request: ConnectionRequest?) {
            Log.w("Assistant", "Android refused the call")
            placing?.complete(null)
        }
    }

    companion object {
        private var placing: CompletableDeferred<AnswerCall?>? = null

        private fun account(context: Context, telecom: TelecomManager): PhoneAccountHandle {
            val account = PhoneAccountHandle(ComponentName(context, Service::class.java), "answers")
            telecom.registerPhoneAccount(
                PhoneAccount.builder(account, "DhakDhak")
                    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                    .addSupportedUriScheme(PhoneAccount.SCHEME_SIP)
                    .build(),
            )
            return account
        }

        /** Rings the watch. Returns the call once it is picked up, or null. */
        suspend fun ring(context: Context): AnswerCall? {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val account = account(context, telecom)
            val placed = CompletableDeferred<AnswerCall?>()
            placing = placed
            telecom.addNewIncomingCall(account, Bundle().apply { putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, FROM) })
            val call = withTimeoutOrNull(5_000) { placed.await() } ?: return null
            var picked = false
            try {
                picked = withTimeoutOrNull(RING_MILLIS) { call.answered.await() } == true
            } finally {
                if (!picked) call.end(DisconnectCause.MISSED)
            }
            return call.takeIf { picked }
        }
    }
}
