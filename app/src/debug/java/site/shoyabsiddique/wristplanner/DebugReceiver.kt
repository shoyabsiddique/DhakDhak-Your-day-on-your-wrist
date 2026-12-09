package site.shoyabsiddique.wristplanner

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.widget.Kind
import site.shoyabsiddique.wristplanner.widget.Painter
import site.shoyabsiddique.wristplanner.widget.Snapshot
import java.io.File

/**
 * Debug builds only, driven from a computer:
 *   --es hex feea100561      sends a raw packet to the watch
 *   --es dump all            draws every widget to files/widget_<Kind>.png
 *   --es pin Rings           asks the launcher to pin that widget
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("dump")?.let { dump(context); return }
        intent.getStringExtra("pin")?.let { pin(context, it); return }
        val hex = intent.getStringExtra("hex") ?: return
        val packet = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        CoroutineScope(Dispatchers.Default).launch { Watch.client.send(packet) }
    }

    private fun dump(context: Context) {
        val pending = goAsync()
        Thread {
            try {
                val data = Snapshot.load()
                val density = context.resources.displayMetrics.density
                Kind.entries.forEach { kind ->
                    File(context.filesDir, "widget_${kind.name}.png").outputStream().use {
                        Painter(density).draw(kind, data, kind.w, kind.h).compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun pin(context: Context, name: String) {
        val cls = Class.forName("site.shoyabsiddique.wristplanner.widget.${name}Widget")
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, cls), null, null)
    }
}
