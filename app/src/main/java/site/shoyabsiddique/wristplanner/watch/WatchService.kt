package site.shoyabsiddique.wristplanner.watch

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import site.shoyabsiddique.wristplanner.CHANNEL_LINK
import site.shoyabsiddique.wristplanner.MainActivity
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.Rules
import site.shoyabsiddique.wristplanner.rules.When

/** Keeps the watch link alive while the app is closed, and delivers due reminders. */
class WatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> Watch.client.bluetoothChanged(true)
                BluetoothAdapter.STATE_OFF -> Watch.client.bluetoothChanged(false)
            }
        }
    }

    /** A meeting added or moved gets its notice without waiting for the next sync. */
    private val calendar = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scope.launch { Rules.plan() }
        }
    }

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            CustomRules.fire(When.Charger)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL_LINK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Keeping your watch connected")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        registerReceiver(bluetooth, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        registerReceiver(power, IntentFilter(Intent.ACTION_POWER_CONNECTED))
        if (Rules.mayReadCalendar(this)) {
            contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendar)
        }
        scope.launch {
            while (true) {
                delay(15 * 60_000L)
                Watch.sync()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val address = Store.address
        if (address == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        Watch.client.connect(address)
        val ids = intent?.getLongArrayExtra(EXTRA_IDS) ?: return START_STICKY
        val due = Store.reminders().filter { it.id in ids }
        val awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wristplanner:deliver")
        awake.acquire(180_000)
        scope.launch {
            val connected = withTimeoutOrNull(30_000) { Watch.client.connected.first { it } } != null
            due.forEachIndexed { index, reminder ->
                if (connected && index > 0) delay(4_000)
                val sent = connected && Watch.deliver(reminder.title, reminder.urgent)
                if (!sent && !Store.phoneToo) Scheduler.notify(this@WatchService, reminder)
            }
            if (awake.isHeld) awake.release()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(bluetooth)
        unregisterReceiver(power)
        contentResolver.unregisterContentObserver(calendar)
        scope.cancel()
        Watch.client.disconnect()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val EXTRA_IDS = "ids"

        fun mayConnect(context: Context) =
            Build.VERSION.SDK_INT < 31 ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /**
         * Does nothing until a watch has been chosen and Bluetooth is allowed.
         * Returns true when the service started and will deliver [due].
         */
        fun start(context: Context, due: List<Reminder> = emptyList()): Boolean {
            if (Store.address == null || !mayConnect(context)) return false
            val intent = Intent(context, WatchService::class.java)
            if (due.isNotEmpty()) intent.putExtra(EXTRA_IDS, due.map { it.id }.toLongArray())
            return try {
                context.startForegroundService(intent)
                true
            } catch (e: IllegalStateException) {
                // Android refused a start from the background.
                Log.w("WristPlanner", "Watch service not started", e)
                false
            }
        }
    }
}
