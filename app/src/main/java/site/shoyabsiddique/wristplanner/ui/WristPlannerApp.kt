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
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.ui.screens.ActivityDetailScreen
import site.shoyabsiddique.wristplanner.ui.screens.AddReminderSheet
import site.shoyabsiddique.wristplanner.ui.screens.MetricDetailScreen
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import site.shoyabsiddique.wristplanner.ui.screens.CardioEditScreen
import site.shoyabsiddique.wristplanner.ui.screens.CardioRunScreen
import site.shoyabsiddique.wristplanner.ui.screens.PlanScreen
import site.shoyabsiddique.wristplanner.ui.screens.RecordPage
import site.shoyabsiddique.wristplanner.ui.screens.RecordsScreen
import site.shoyabsiddique.wristplanner.ui.screens.DailyPage
import site.shoyabsiddique.wristplanner.ui.screens.DailyScreen
import site.shoyabsiddique.wristplanner.ui.screens.ExerciseScreen
import site.shoyabsiddique.wristplanner.ui.screens.RoutineScreen
import site.shoyabsiddique.wristplanner.ui.screens.SessionScreen
import site.shoyabsiddique.wristplanner.ui.screens.ScorePage
import site.shoyabsiddique.wristplanner.ui.screens.ScoreScreen
import site.shoyabsiddique.wristplanner.ui.screens.FirstLaunchScreen
import site.shoyabsiddique.wristplanner.ui.screens.GoalsScreen
import site.shoyabsiddique.wristplanner.ui.screens.HealthScreen
import site.shoyabsiddique.wristplanner.ui.screens.HrvScreen
import site.shoyabsiddique.wristplanner.ui.screens.RulesScreen
import site.shoyabsiddique.wristplanner.ui.screens.ScheduleScreen
import site.shoyabsiddique.wristplanner.ui.screens.SleepScreen
import site.shoyabsiddique.wristplanner.ui.screens.TodayScreen
import site.shoyabsiddique.wristplanner.ui.screens.WatchSettingsScreen
import site.shoyabsiddique.wristplanner.ui.screens.WeeklyReportScreen
import site.shoyabsiddique.wristplanner.ui.screens.WorkoutDetailScreen
import site.shoyabsiddique.wristplanner.ui.screens.WorkoutScreen

private enum class Tab(val label: String) {
    Today("Summary"),
    Workouts("Workouts"),
    Schedule("Schedule"),
    Health("Health"),
    Rules("Rules"),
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
    var openWorkout by rememberSaveable { mutableStateOf<Long?>(null) }
    var openMetric by rememberSaveable { mutableStateOf<String?>(null) }
    var showActivity by rememberSaveable { mutableStateOf(false) }
    var showGoals by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    var openScore by rememberSaveable { mutableStateOf<ScorePage?>(null) }
    val watch = rememberWatch()
    // Held here so Health is where you left it after opening one of its pages.
    val healthScroll = rememberScrollState()
    var openRecords by rememberSaveable { mutableStateOf<RecordPage?>(null) }
    val workoutList = rememberLazyListState()
    var openPlan by rememberSaveable { mutableStateOf(false) }
    var runCardio by rememberSaveable { mutableStateOf<Long?>(null) }
    var editCardio by rememberSaveable { mutableStateOf<Long?>(null) }
    var openDaily by rememberSaveable { mutableStateOf<DailyPage?>(null) }
    var runRoutine by rememberSaveable { mutableStateOf<Long?>(null) }
    var editRoutine by rememberSaveable { mutableStateOf<Long?>(null) }
    var openExercise by rememberSaveable { mutableStateOf<String?>(null) }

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

    val request by Nav.target.collectAsState()
    LaunchedEffect(request) {
        val target = request ?: return@LaunchedEffect
        Nav.target.value = null
        when {
            target == "activity" -> showActivity = true
            target == "goals" -> showGoals = true
            target == "sleep" -> showSleep = true
            target == "schedule" -> tab = Tab.Schedule
            target == "workouts" -> tab = Tab.Workouts
            target == "add" -> editing = 0
            target.startsWith("metric:") -> openMetric = target.removePrefix("metric:")
            target.startsWith("workout:") -> openWorkout = target.removePrefix("workout:").toLongOrNull()
        }
    }

    if (showGoals) {
        BackHandler { showGoals = false }
        GoalsScreen(onBack = { showGoals = false })
        return
    }

    if (showSleep) {
        BackHandler { showSleep = false }
        SleepScreen(onBack = { showSleep = false })
        return
    }

    openScore?.let { page ->
        BackHandler { openScore = null }
        ScoreScreen(page, onBack = { openScore = null }, onMeasureHrv = { showHrv = true })
        return
    }

    openExercise?.let { name ->
        BackHandler { openExercise = null }
        ExerciseScreen(name, onBack = { openExercise = null })
        return
    }

    runRoutine?.let { id ->
        BackHandler { runRoutine = null }
        SessionScreen(id, onBack = { runRoutine = null }, onProgress = { openExercise = it })
        return
    }

    runCardio?.let { id ->
        BackHandler { runCardio = null }
        CardioRunScreen(id, onBack = { runCardio = null })
        return
    }

    editCardio?.let { id ->
        BackHandler { editCardio = null }
        CardioEditScreen(id, onBack = { editCardio = null })
        return
    }

    if (openPlan) {
        BackHandler { openPlan = false }
        PlanScreen(onBack = { openPlan = false })
        return
    }

    editRoutine?.let { id ->
        BackHandler { editRoutine = null }
        RoutineScreen(id, onBack = { editRoutine = null })
        return
    }

    openRecords?.let { page ->
        BackHandler { openRecords = null }
        RecordsScreen(page, onBack = { openRecords = null })
        return
    }

    openDaily?.let { page ->
        BackHandler { openDaily = null }
        DailyScreen(page, onBack = { openDaily = null })
        return
    }

    openMetric?.let { name ->
        BackHandler { openMetric = null }
        MetricDetailScreen(name, onBack = { openMetric = null })
        return
    }

    if (showActivity && openWorkout == null) {
        BackHandler { showActivity = false }
        ActivityDetailScreen(onBack = { showActivity = false }, onOpenWorkout = { openWorkout = it }, onGoals = { showGoals = true })
        return
    }

    openWorkout?.let { started ->
        BackHandler { openWorkout = null }
        WorkoutDetailScreen(started, onBack = { openWorkout = null })
        return
    }

    BackHandler(enabled = tab != Tab.Today) { tab = Tab.Today }

    val tabs = listOf(
        TabItem("Summary") { RingsIcon(it) },
        TabItem("Workouts") { Icon(Icons.Rounded.FitnessCenter, contentDescription = null, tint = it, modifier = Modifier.size(26.dp)) },
        TabItem("Schedule") { Icon(Icons.Rounded.EventRepeat, contentDescription = null, tint = it, modifier = Modifier.size(26.dp)) },
        TabItem("Health") { Icon(Icons.Rounded.Favorite, contentDescription = null, tint = it, modifier = Modifier.size(26.dp)) },
        TabItem("Rules") { Icon(Icons.Rounded.Bolt, contentDescription = null, tint = it, modifier = Modifier.size(26.dp)) },
    )

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Column(Modifier.fillMaxSize()) {
                ScreenTitle(
                    title = tab.label,
                    subtitle = if (tab == Tab.Today) LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d")) else null,
                ) { WatchBubble(watch.connected, Icons.Rounded.Watch) { showSettings = true } }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.Today -> TodayScreen(
                            watch,
                            onSettings = { showSettings = true },
                            onActivity = { showActivity = true },
                            onMetric = { openMetric = it.name },
                            onSchedule = { tab = Tab.Schedule },
                            onSleep = { showSleep = true },
                            onScore = { openScore = it },
                        )
                        Tab.Workouts -> WorkoutScreen(watch.connected, onOpen = { openWorkout = it }, onStart = { runRoutine = it }, onEdit = { editRoutine = it }, onPlan = { openPlan = true }, onCardio = { runCardio = it }, onEditCardio = { editCardio = it }, list = workoutList)
                        Tab.Schedule -> ScheduleScreen(onAdd = { editing = 0 }, onEdit = { editing = it })
                        Tab.Health -> HealthScreen(
                            watch.connected,
                            onMeasureHrv = { showHrv = true },
                            onWeeklyReport = { showReport = true },
                            onGoals = { showGoals = true },
                            onSleep = { showSleep = true },
                            onDaily = { openDaily = it },
                            scroll = healthScroll,
                            onRecords = { openRecords = it },
                        )
                        Tab.Rules -> RulesScreen()
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.End) {
                if (tab == Tab.Today) {
                    FloatingActionButton(
                        onClick = { editing = 0 },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(end = 20.dp),
                    ) { Icon(Icons.Rounded.Add, contentDescription = "Add reminder") }
                }
                FloatingTabBar(tabs, Tab.entries.indexOf(tab), { tab = Tab.entries[it] })
            }
        }
    }

    editing?.let { id -> AddReminderSheet(id, onDismiss = { editing = null }) }
}
