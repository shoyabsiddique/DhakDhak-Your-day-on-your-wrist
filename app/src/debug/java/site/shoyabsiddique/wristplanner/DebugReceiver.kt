package site.shoyabsiddique.wristplanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.watch.Watch

/**
 * Debug builds only: sends a raw packet to the watch, to try out commands from a computer.
 * adb shell am broadcast -n site.shoyabsiddique.wristplanner/.DebugReceiver --es hex feea100561
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hex = intent.getStringExtra("hex") ?: return
        val packet = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        CoroutineScope(Dispatchers.Default).launch { Watch.client.send(packet) }
    }
}
