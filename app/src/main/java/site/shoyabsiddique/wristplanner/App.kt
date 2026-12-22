package site.shoyabsiddique.wristplanner

import android.app.Application
import site.shoyabsiddique.wristplanner.assistant.Ai
import android.app.NotificationChannel
import android.app.NotificationManager
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.widget.Widgets

const val CHANNEL_REMINDERS = "reminders"
const val CHANNEL_QUIET = "quiet"
const val CHANNEL_LINK = "link"

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Watch.init(this)
        Widgets.init(this)
        Ai.start(this)
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_QUIET, "Reminders in quiet hours", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_LINK, "Watch connection", NotificationManager.IMPORTANCE_MIN),
            ),
        )
    }
}
