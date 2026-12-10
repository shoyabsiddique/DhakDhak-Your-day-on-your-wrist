package site.shoyabsiddique.wristplanner.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.Sleep
import site.shoyabsiddique.wristplanner.workout.Workout
import java.time.LocalDate

/** Hrv is measured by the phone camera, not the watch; its value is RMSSD in ms. */
enum class Metric { HeartRate, SpO2, Steps, Hrv }

data class Sample(val at: Long, val value: Int)

/** What the user did with one occurrence. [until] is only set for a snooze. */
data class Mark(val reminderId: Long, val at: Long, val status: String, val until: Long)

/** The phone is the source of truth; the watch is restored from here. */
object Store {
    private lateinit var helper: SQLiteOpenHelper
    private lateinit var prefs: SharedPreferences

    /** Changes whenever anything is written, so screens know to read again. */
    val revision = MutableStateFlow(0)

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        helper = object : SQLiteOpenHelper(context, "wrist.db", null, 3) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, " +
                        "start INTEGER, finish INTEGER, every INTEGER, days INTEGER, date INTEGER, " +
                        "urgent INTEGER, enabled INTEGER, kind TEXT)",
                )
                db.execSQL(
                    "CREATE TABLE marks (reminder INTEGER, at INTEGER, status TEXT, until INTEGER, " +
                        "PRIMARY KEY (reminder, at))",
                )
                db.execSQL("CREATE TABLE samples (metric TEXT, at INTEGER, value INTEGER)")
                createWorkouts(db)
                createSleep(db)
            }

            override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
                if (from < 2) createWorkouts(db)
                if (from < 3) createSleep(db)
            }
        }
    }

    private fun createWorkouts(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS workouts (start INTEGER PRIMARY KEY, finish INTEGER, type INTEGER, seconds INTEGER, " +
            "steps INTEGER, distance INTEGER, calories INTEGER, heart INTEGER, readings TEXT)",
    )

    private fun createSleep(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS sleep (day INTEGER PRIMARY KEY, marks TEXT)")

    private fun changed() = revision.update { it + 1 }

    /** Newest first. */
    fun nights(): List<Night> = query("SELECT * FROM sleep ORDER BY day DESC") { row ->
        val marks = Sleep.marks(row.getString(1).split(",").map { it.toInt() })
        marks?.let { Sleep.night(LocalDate.ofEpochDay(row.getLong(0)), it) }
    }.filterNotNull()

    fun hasNight(date: LocalDate): Boolean =
        query("SELECT 1 FROM sleep WHERE day = ?", date.toEpochDay()) { true }.isNotEmpty()

    /**
     * Keeps a night as the watch sent it. The same bytes already stored under another day are
     * not saved again, because the watch moves its day on at an hour that is only assumed here.
     */
    @Synchronized
    fun saveNight(date: LocalDate, bytes: List<Int>) {
        val text = bytes.joinToString(",")
        if (query("SELECT 1 FROM sleep WHERE marks = ?", text) { true }.isNotEmpty()) return
        val values = ContentValues().apply {
            put("day", date.toEpochDay())
            put("marks", text)
        }
        helper.writableDatabase.insertWithOnConflict("sleep", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    private fun <T> query(sql: String, vararg args: Any, row: (Cursor) -> T): List<T> =
        helper.readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { cursor ->
            buildList { while (cursor.moveToNext()) add(row(cursor)) }
        }

    fun reminders(): List<Reminder> = query("SELECT * FROM reminders ORDER BY start, id") {
        Reminder(
            id = it.getLong(0),
            title = it.getString(1),
            start = it.getInt(2),
            end = it.getInt(3),
            everyMinutes = it.getInt(4),
            days = it.getInt(5),
            date = if (it.isNull(6)) null else LocalDate.ofEpochDay(it.getLong(6)),
            urgent = it.getInt(7) == 1,
            enabled = it.getInt(8) == 1,
            kind = Kind.valueOf(it.getString(9)),
        )
    }

    fun save(reminder: Reminder) {
        val values = ContentValues().apply {
            if (reminder.id != 0L) put("id", reminder.id)
            put("title", reminder.title)
            put("start", reminder.start)
            put("finish", reminder.end)
            put("every", reminder.everyMinutes)
            put("days", reminder.days)
            put("date", reminder.date?.toEpochDay())
            put("urgent", if (reminder.urgent) 1 else 0)
            put("enabled", if (reminder.enabled) 1 else 0)
            put("kind", reminder.kind.name)
        }
        helper.writableDatabase.insertWithOnConflict("reminders", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun delete(id: Long) {
        helper.writableDatabase.delete("reminders", "id = ?", arrayOf("$id"))
        helper.writableDatabase.delete("marks", "reminder = ?", arrayOf("$id"))
        changed()
    }

    fun mark(mark: Mark) {
        val values = ContentValues().apply {
            put("reminder", mark.reminderId)
            put("at", mark.at)
            put("status", mark.status)
            put("until", mark.until)
        }
        helper.writableDatabase.insertWithOnConflict("marks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun marks(since: Long): List<Mark> = query("SELECT * FROM marks WHERE at >= ? OR until >= ?", since, since) {
        Mark(it.getLong(0), it.getLong(1), it.getString(2), it.getLong(3))
    }

    fun record(metric: Metric, value: Int, at: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("metric", metric.name)
            put("at", at)
            put("value", value)
        }
        helper.writableDatabase.insert("samples", null, values)
        changed()
    }

    /** Adds the samples whose time is not stored yet, so importing twice changes nothing. */
    @Synchronized
    fun recordMissing(metric: Metric, samples: List<Sample>) {
        val db = helper.writableDatabase
        var added = 0
        db.beginTransaction()
        try {
            samples.forEach { sample ->
                val known = query("SELECT 1 FROM samples WHERE metric = ? AND at = ?", metric.name, sample.at) { true }
                if (known.isEmpty()) {
                    db.insert("samples", null, ContentValues().apply {
                        put("metric", metric.name)
                        put("at", sample.at)
                        put("value", sample.value)
                    })
                    added++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (added > 0) changed()
    }

    /** Newest first. */
    fun workouts(): List<Workout> = query("SELECT * FROM workouts ORDER BY start DESC") {
        Workout(
            startedAt = it.getLong(0), endedAt = it.getLong(1), type = it.getInt(2), seconds = it.getInt(3),
            steps = it.getInt(4), distance = it.getInt(5), calories = it.getInt(6), averageHeart = it.getInt(7),
            heart = it.getString(8).split(",").filter { value -> value.isNotEmpty() }.map { value -> value.toInt() },
        )
    }

    fun hasWorkout(startedAt: Long): Boolean =
        query("SELECT 1 FROM workouts WHERE start = ?", startedAt) { true }.isNotEmpty()

    /** A workout is keyed by its start time, so syncing the same one twice changes nothing. */
    fun saveWorkout(workout: Workout) {
        val values = ContentValues().apply {
            put("start", workout.startedAt)
            put("finish", workout.endedAt)
            put("type", workout.type)
            put("seconds", workout.seconds)
            put("steps", workout.steps)
            put("distance", workout.distance)
            put("calories", workout.calories)
            put("heart", workout.averageHeart)
            put("readings", workout.heart.joinToString(","))
        }
        helper.writableDatabase.insertWithOnConflict("workouts", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun samples(metric: Metric, since: Long): List<Sample> =
        query("SELECT at, value FROM samples WHERE metric = ? AND at >= ? ORDER BY at", metric.name, since) {
            Sample(it.getLong(0), it.getInt(1))
        }

    fun latest(metric: Metric): Sample? =
        query("SELECT at, value FROM samples WHERE metric = ? ORDER BY at DESC LIMIT 1", metric.name) {
            Sample(it.getLong(0), it.getInt(1))
        }.firstOrNull()

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        changed()
    }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = edit { putBoolean("onboarded", value) }
    var address: String?
        get() = prefs.getString("address", null)
        set(value) = edit { putString("address", value) }
    var watchName: String
        get() = prefs.getString("watchName", null) ?: "No watch"
        set(value) = edit { putString("watchName", value) }
    var battery: Int
        get() = prefs.getInt("battery", -1)
        set(value) = edit { putInt("battery", value) }
    var lastSync: Long
        get() = prefs.getLong("lastSync", 0)
        set(value) = edit { putLong("lastSync", value) }
    var stepGoal: Int
        get() = prefs.getInt("stepGoal", 8_000)
        set(value) = edit { putInt("stepGoal", value) }

    var readingGoal: Int
        get() = prefs.getInt("readingGoal", 12)
        set(value) = edit { putInt("readingGoal", value) }

    /** Hours of sleep to aim for. */
    var sleepGoal: Int
        get() = prefs.getInt("sleepGoal", 8)
        set(value) = edit { putInt("sleepGoal", value) }

    var maxHeartRate: Int
        get() = prefs.getInt("maxHeartRate", 190)
        set(value) = edit { putInt("maxHeartRate", value) }

    var restoreTime: Boolean
        get() = prefs.getBoolean("restoreTime", true)
        set(value) = edit { putBoolean("restoreTime", value) }
    var restoreAlarms: Boolean
        get() = prefs.getBoolean("restoreAlarms", true)
        set(value) = edit { putBoolean("restoreAlarms", value) }
    /** Off: the phone only shows a reminder when the watch could not take it. */
    var phoneToo: Boolean
        get() = prefs.getBoolean("phoneToo", false)
        set(value) = edit { putBoolean("phoneToo", value) }
    var quietHours: Boolean
        get() = prefs.getBoolean("quietHours", true)
        set(value) = edit { putBoolean("quietHours", value) }

    /** The user's rules as saved text, or null before any change. */
    var rules: String?
        get() = prefs.getString("rules", null)
        set(value) = edit { putString("rules", value) }

    // What the rules have already done, so they do not repeat themselves.
    var batteryWarned: Boolean
        get() = prefs.getBoolean("batteryWarned", false)
        set(value) = prefs.edit().putBoolean("batteryWarned", value).apply()
    var lastNudge: Long
        get() = prefs.getLong("lastNudge", 0)
        set(value) = prefs.edit().putLong("lastNudge", value).apply()
    var meetingChecked: Long
        get() = prefs.getLong("meetingChecked", 0)
        set(value) = prefs.edit().putLong("meetingChecked", value).apply()
    var alarmDay: Long
        get() = prefs.getLong("alarmDay", 0)
        set(value) = prefs.edit().putLong("alarmDay", value).apply()

    /** Whether the watch's alarm slot currently holds one of ours. */
    var alarmPushed: Boolean
        get() = prefs.getBoolean("alarmPushed", false)
        set(value) = prefs.edit().putBoolean("alarmPushed", value).apply()

    /** Reminder times up to here have been delivered. */
    var handledUntil: Long
        get() = prefs.getLong("handledUntil", 0)
        set(value) = prefs.edit().putLong("handledUntil", value).apply()
}
