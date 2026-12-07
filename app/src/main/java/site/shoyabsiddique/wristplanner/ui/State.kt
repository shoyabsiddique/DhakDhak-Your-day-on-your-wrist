package site.shoyabsiddique.wristplanner.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.delay
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.reminders.clock
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate

/** [battery] is null until the watch has been read once. */
data class WatchStatus(val name: String, val connected: Boolean, val battery: Int?, val synced: String) {
    val low get() = battery != null && battery <= 20
}

/** "09:14" for today, otherwise "5/12 09:14". */
fun stamp(millis: Long): String {
    val time = localTime(millis)
    val text = clock(time.hour * 60 + time.minute)
    return if (time.toLocalDate() == LocalDate.now()) text else "${time.dayOfMonth}/${time.monthValue} $text"
}

/** The current time, refreshed every 15 seconds. */
@Composable
fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun rememberWatch(): WatchStatus {
    val revision by Store.revision.collectAsState()
    val connected by Watch.client.connected.collectAsState()
    rememberNow()
    // Reading revision here makes the stored values below refresh when they change.
    revision.let {}
    val synced = if (Store.lastSync == 0L) "Not synced yet" else "Synced ${stamp(Store.lastSync)}"
    return WatchStatus(Store.watchName, connected, Store.battery.takeIf { it >= 0 }, synced)
}

fun Reminder.icon(): ImageVector = when {
    urgent -> Icons.Rounded.NotificationsActive
    kind == Kind.Alarm -> Icons.Rounded.Alarm
    kind == Kind.Routine -> Icons.Rounded.Repeat
    kind == Kind.Habit -> Icons.Rounded.Spa
    else -> Icons.Rounded.Notifications
}
