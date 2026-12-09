package site.shoyabsiddique.wristplanner

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.ui.Nav
import site.shoyabsiddique.wristplanner.ui.WristPlannerApp
import site.shoyabsiddique.wristplanner.ui.theme.WristPlannerTheme
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.watch.WatchService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the system bar icons stay light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        openRequested(intent)
        setContent {
            WristPlannerTheme { WristPlannerApp() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openRequested(intent)
    }

    private fun openRequested(intent: android.content.Intent?) {
        intent?.getStringExtra(Nav.EXTRA)?.let { Nav.target.value = it }
    }

    override fun onStart() {
        super.onStart()
        WatchService.start(this)
        Scheduler.schedule(this)
        Watch.syncNow()
    }
}
