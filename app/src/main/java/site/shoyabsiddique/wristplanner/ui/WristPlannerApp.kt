package site.shoyabsiddique.wristplanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.ui.screens.AddReminderSheet
import site.shoyabsiddique.wristplanner.ui.screens.FirstLaunchScreen
import site.shoyabsiddique.wristplanner.ui.screens.HealthScreen
import site.shoyabsiddique.wristplanner.ui.screens.HrvScreen
import site.shoyabsiddique.wristplanner.ui.screens.RulesScreen
import site.shoyabsiddique.wristplanner.ui.screens.ScheduleScreen
import site.shoyabsiddique.wristplanner.ui.screens.TodayScreen
import site.shoyabsiddique.wristplanner.ui.screens.WatchSettingsScreen
import site.shoyabsiddique.wristplanner.ui.screens.WeeklyReportScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    Today("Today", Icons.Rounded.Today),
    Schedule("Schedule", Icons.Rounded.EventRepeat),
    Health("Health", Icons.Rounded.Favorite),
    Rules("Rules", Icons.Rounded.Bolt),
}

@Composable
fun WristPlannerApp() {
    val revision by Store.revision.collectAsState()
    val onboarded = remember(revision) { Store.onboarded }
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // The open sheet: null for closed, 0 for a new reminder, otherwise the one being edited.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var showHrv by rememberSaveable { mutableStateOf(false) }
    var showReport by rememberSaveable { mutableStateOf(false) }
    val watch = rememberWatch()

    if (!onboarded) {
        FirstLaunchScreen(onFinish = { Store.onboarded = true })
        return
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        WatchSettingsScreen(
            watch = watch,
            onBack = { showSettings = false },
            onShowSetup = { showSettings = false; Store.onboarded = false },
        )
        return
    }

    if (showHrv) {
        BackHandler { showHrv = false }
        HrvScreen(onBack = { showHrv = false })
        return
    }

    if (showReport) {
        BackHandler { showReport = false }
        WeeklyReportScreen(onBack = { showReport = false })
        return
    }

    BackHandler(enabled = tab != Tab.Today) { tab = Tab.Today }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.Today) {
                FloatingActionButton(
                    onClick = { editing = 0 },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(Icons.Rounded.Add, contentDescription = "Add reminder") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            StatusStrip(watch, onClick = { showSettings = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            Box(Modifier.weight(1f)) {
                when (tab) {
                    Tab.Today -> TodayScreen(watch)
                    Tab.Schedule -> ScheduleScreen(onAdd = { editing = 0 }, onEdit = { editing = it })
                    Tab.Health -> HealthScreen(
                        watch.connected,
                        onMeasureHrv = { showHrv = true },
                        onWeeklyReport = { showReport = true },
                    )
                    Tab.Rules -> RulesScreen()
                }
            }
        }
    }

    editing?.let { id -> AddReminderSheet(id, onDismiss = { editing = null }) }
}
