package site.shoyabsiddique.wristplanner.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.MainActivity
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.Nav
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate

object Widgets {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private const val ACTION_MEASURE = "site.shoyabsiddique.wristplanner.WIDGET_MEASURE"
    private const val ACTION_SYNC = "site.shoyabsiddique.wristplanner.WIDGET_SYNC"
    private const val ACTION_FIND = "site.shoyabsiddique.wristplanner.WIDGET_FIND"
    private const val ACTION_DONE = "site.shoyabsiddique.wristplanner.WIDGET_DONE"

    /** Redraws the widgets a moment after any stored data changes. */
    @OptIn(FlowPreview::class)
    fun init(context: Context) {
        app = context.applicationContext
        scope.launch { Store.revision.debounce(1_500).collect { refreshNow() } }
    }

    fun refresh() {
        if (this::app.isInitialized) scope.launch { refreshNow() }
    }

    fun refreshNow() {
        val manager = AppWidgetManager.getInstance(app)
        val placed = Kind.entries.associateWith { manager.getAppWidgetIds(ComponentName(app, providerOf(it))) }.filterValues { it.isNotEmpty() }
        if (placed.isEmpty()) return
        val data = Snapshot.load()
        placed.forEach { (kind, ids) -> ids.forEach { render(app, manager, kind, it, data) } }
    }

    fun render(context: Context, manager: AppWidgetManager, kind: Kind, id: Int, data: Snapshot) {
        val options = manager.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }?.toFloat() ?: kind.w
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 }?.toFloat() ?: kind.h
        val density = context.resources.displayMetrics.density
        val bitmap = Painter(density).draw(kind, data, width, height)
        val layout = when (kind.hits) {
            Hits.None -> R.layout.widget_plain
            Hits.Columns -> R.layout.widget_columns
            Hits.Rows -> R.layout.widget_rows
        }
        val views = RemoteViews(context.packageName, layout)
        views.setImageViewBitmap(R.id.img, bitmap)
        val hit = intArrayOf(R.id.hit0, R.id.hit1, R.id.hit2, R.id.hit3, R.id.hit4, R.id.hit5)
        views.setOnClickPendingIntent(R.id.root, open(context, id, 0, mainTarget(kind, data)))
        when (kind) {
            Kind.Quick -> {
                views.setOnClickPendingIntent(hit[0], action(context, id, 1, ACTION_MEASURE))
                views.setOnClickPendingIntent(hit[1], action(context, id, 2, ACTION_SYNC))
                views.setOnClickPendingIntent(hit[2], action(context, id, 3, ACTION_FIND))
                views.setOnClickPendingIntent(hit[3], open(context, id, 4, "add"))
            }
            Kind.Checklist -> {
                views.setOnClickPendingIntent(hit[0], open(context, id, 1, "schedule"))
                for (i in 1..5) {
                    val task = data.tasks.getOrNull(i - 1)
                    val pending = if (task == null || task.done) open(context, id, 10 + i, "schedule")
                    else action(context, id, 10 + i, ACTION_DONE) { putExtra("id", task.reminderId); putExtra("at", task.at) }
                    views.setOnClickPendingIntent(hit[i], pending)
                }
            }
            else -> Unit
        }
        manager.updateAppWidget(id, views)
    }

    private fun mainTarget(kind: Kind, data: Snapshot) = when (kind) {
        Kind.Rings, Kind.StepGoal, Kind.Streak -> "activity"
        Kind.StepsHeart, Kind.WeeklySteps -> "metric:${Metric.Steps.name}"
        Kind.RestingZones, Kind.HeartLine -> "metric:${Metric.HeartRate.name}"
        Kind.LastWorkout -> data.workout?.let { "workout:${it.startedAt}" } ?: "workouts"
        Kind.NextGoals, Kind.Checklist, Kind.Quick -> "schedule"
        Kind.Oxygen -> "metric:${Metric.SpO2.name}"
        Kind.Variability -> "metric:${Metric.Hrv.name}"
    }

    private fun open(context: Context, id: Int, slot: Int, target: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(Nav.EXTRA, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, id * 100 + slot, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(context: Context, id: Int, slot: Int, action: String, extras: Intent.() -> Unit = {}): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).setAction(action).apply(extras)
        return PendingIntent.getBroadcast(context, id * 100 + slot, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun providerOf(kind: Kind): Class<*> = when (kind) {
        Kind.Rings -> RingsWidget::class.java
        Kind.StepsHeart -> StepsHeartWidget::class.java
        Kind.RestingZones -> RestingZonesWidget::class.java
        Kind.LastWorkout -> LastWorkoutWidget::class.java
        Kind.NextGoals -> NextGoalsWidget::class.java
        Kind.StepGoal -> StepGoalWidget::class.java
        Kind.Streak -> StreakWidget::class.java
        Kind.WeeklySteps -> WeeklyStepsWidget::class.java
        Kind.HeartLine -> HeartLineWidget::class.java
        Kind.Checklist -> ChecklistWidget::class.java
        Kind.Oxygen -> OxygenWidget::class.java
        Kind.Variability -> VariabilityWidget::class.java
        Kind.Quick -> QuickWidget::class.java
    }

    fun onAction(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_MEASURE -> { Toast.makeText(context, "Measuring heart rate…", Toast.LENGTH_SHORT).show(); Watch.measure(Metric.HeartRate) }
            ACTION_SYNC -> { Toast.makeText(context, "Syncing the watch…", Toast.LENGTH_SHORT).show(); Watch.syncNow() }
            ACTION_FIND -> { Toast.makeText(context, "Ringing the watch…", Toast.LENGTH_SHORT).show(); Watch.find() }
            ACTION_DONE -> {
                val id = intent.getLongExtra("id", -1)
                val at = intent.getLongExtra("at", -1)
                val day = LocalDate.now().atStartOfDay().millis()
                entries(day, day + 86_400_000L).firstOrNull { it.reminder.id == id && it.at == at }
                    ?.let { Scheduler.done(context, it) }
            }
        }
    }
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Widgets.onAction(context, intent)
}

/** Redraws on the system's own update calls too, which cover the first placement and a resize. */
abstract class FitProvider(private val kind: Kind) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = draw(context, manager, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        draw(context, manager, intArrayOf(id))

    private fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val data = Snapshot.load()
                ids.forEach { Widgets.render(context, manager, kind, it, data) }
            } finally {
                pending.finish()
            }
        }.start()
    }
}

class RingsWidget : FitProvider(Kind.Rings)
class StepsHeartWidget : FitProvider(Kind.StepsHeart)
class RestingZonesWidget : FitProvider(Kind.RestingZones)
class LastWorkoutWidget : FitProvider(Kind.LastWorkout)
class NextGoalsWidget : FitProvider(Kind.NextGoals)
class StepGoalWidget : FitProvider(Kind.StepGoal)
class StreakWidget : FitProvider(Kind.Streak)
class WeeklyStepsWidget : FitProvider(Kind.WeeklySteps)
class HeartLineWidget : FitProvider(Kind.HeartLine)
class ChecklistWidget : FitProvider(Kind.Checklist)
class OxygenWidget : FitProvider(Kind.Oxygen)
class VariabilityWidget : FitProvider(Kind.Variability)
class QuickWidget : FitProvider(Kind.Quick)
