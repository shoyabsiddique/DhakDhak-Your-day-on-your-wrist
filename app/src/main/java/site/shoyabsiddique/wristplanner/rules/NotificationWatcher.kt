package site.shoyabsiddique.wristplanner.rules

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate
import java.time.LocalTime

private val ANSWER = Regex("answer|accept", RegexOption.IGNORE_CASE)

/**
 * Looks at incoming notifications for the rules that need them. Their text goes to the
 * watch only: it is never saved on the phone or written to a log.
 */
class NotificationWatcher : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Apps repost a notification when it changes; each text is passed on once. */
    private val sent = object : LinkedHashMap<Int, Unit>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Unit>?) = size > 50
    }

    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (posted.packageName == packageName) return
        val notification = posted.notification
        if (notification.category == Notification.CATEGORY_ALARM) return alarm()
        // Calls are ongoing notifications, so they are looked at before those are passed over.
        if (notification.category == Notification.CATEGORY_CALL) return call(posted)
        val flags = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY
        if (notification.flags and flags != 0) return
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (text.isEmpty()) return

        val code = Rules.active(Trigger.OneTimeCode)?.let { oneTimeCode("$title $text") }
        val vip = Rules.active(Trigger.VipMessage)?.takeIf { isFrom(title, Rule.names(it.value)) }
        val message = when {
            code != null -> "Code $code $title"
            vip != null -> "$title: $text"
            else -> return
        }.take(100)
        if (sent.put("${posted.key} $text".hashCode(), Unit) != null) return
        scope.launch { Watch.deliver(message, urgent = code == null && vip?.action == Action.RingWatch) }
    }

    /** Calls already announced, by notification, until that notification goes away. */
    private val ringing = mutableSetOf<String>()

    private fun call(posted: StatusBarNotification) {
        val rule = Rules.active(Trigger.IncomingCall) ?: return
        val notification = posted.notification
        // 1 is Android's "incoming"; older apps only show it by offering to answer or taking the screen.
        val type = notification.extras.getInt("android.callType", 0)
        val incoming = type == 1 || type == 0 && (
            notification.fullScreenIntent != null ||
                notification.actions.orEmpty().any { ANSWER.containsMatchIn(it.title ?: "") }
            )
        if (!incoming || !ringing.add(posted.key)) return
        val caller = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        scope.launch { Watch.deliver("Call: ${caller.ifBlank { "Unknown" }}".take(100), urgent = rule.action == Action.RingWatch) }
    }

    override fun onNotificationRemoved(gone: StatusBarNotification) {
        ringing.remove(gone.key)
    }

    private fun alarm() {
        val today = LocalDate.now().toEpochDay()
        if (Rules.active(Trigger.PhoneAlarm) == null || LocalTime.now().hour >= 12 || Store.alarmDay == today) return
        Store.alarmDay = today
        scope.launch { Rules.showNext() }
    }

    companion object {
        fun allowed(context: Context): Boolean {
            val name = ComponentName(context, NotificationWatcher::class.java).flattenToString()
            return Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?.split(':')?.contains(name) == true
        }
    }
}
